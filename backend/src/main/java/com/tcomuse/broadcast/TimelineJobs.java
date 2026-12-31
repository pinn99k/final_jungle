package com.tcomuse.broadcast;

import com.tcomuse.speech.SpeechSettings;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TimelineJobs {
    // 실험 단가로 입력 8192, 출력 384 토큰의 상한을 먼저 잡는다. 단위는 1/1000원이다.
    static final int RESERVE = 3000;
    static final int BROADCAST_LIMIT = 100000;
    static final int DAILY_LIMIT = 500000;
    static final List<String> TOPICS =
            List.of(
                    "가격·할인",
                    "구성품·수량",
                    "색상",
                    "크기·길이·두께",
                    "무게",
                    "용량·수납",
                    "소재·성분",
                    "모양·구조",
                    "촉감·착용감",
                    "맛·향·식감",
                    "사용법·사용량",
                    "세척·세탁·관리",
                    "보관·접기·휴대",
                    "설치·분리",
                    "배터리·충전·전원",
                    "소리·소음",
                    "밀폐·방수",
                    "보온·가열·온도",
                    "고정·미끄럼·잠금",
                    "튼튼함·하중",
                    "조절·자동 기능",
                    "성능·효과",
                    "주의사항·안전",
                    "배송·교환·환불",
                    "연결·호환",
                    "기타 특징",
                    "사이즈");

    record Settings(UUID revision, long spent, Instant nextRunAt, Instant changedAt) {}

    record Line(UUID lineId, long offsetMs, String maskedText) {
        @Override
        public String toString() {
            return "Line[offsetMs=" + offsetMs + "]";
        }
    }

    record Job(
            long id,
            UUID revision,
            long eventId,
            long speechRevision,
            long since,
            LocalDate day,
            List<Line> lines,
            List<Long> windows,
            List<CurrentProduct> owners,
            TimelineAnalyzer.Input input) {}

    private final JdbcClient jdbc;
    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final TimelineKeys keys;
    private final TimelineProgress progress;
    private final SpeechSettings speech;
    private final TimelineCaptions captions;

    TimelineJobs(
            JdbcClient jdbc,
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            TimelineKeys keys,
            TimelineProgress progress,
            SpeechSettings speech,
            TimelineCaptions captions) {
        this.captions = captions;
        this.speech = speech;
        this.jdbc = jdbc;
        this.broadcasts = broadcasts;
        this.products = products;
        this.keys = keys;
        this.progress = progress;
    }

    List<Long> pending() {
        if (!captions.available()) return List.of();
        // 구간 경계와 다음 실행 시각은 reserve와 같은 백엔드 시계로 판단한다.
        return jdbc.sql(
                        """
                        SELECT DISTINCT l.broadcast_id FROM timeline_lines l
                        JOIN timeline_settings s ON l.broadcast_id=s.broadcast_id AND l.revision=s.revision
                        JOIN broadcasts b ON b.id=l.broadcast_id
                        WHERE s.enabled AND NOT l.processed AND l.expires_at>now()
                          AND EXISTS(SELECT 1 FROM speech_settings WHERE id=1 AND enabled)
                          AND EXISTS(SELECT 1 FROM timeline_keys WHERE active)
                          AND b.replay_deleted_at IS NULL AND b.replay_hidden_at IS NULL
                          AND (b.status='LIVE' OR b.end_reason IN ('HOST','TIME_LIMIT'))
                          AND (b.status='ENDED' OR ((l.offset_ms/15000+1)*15 <= extract(epoch FROM (cast(:at AS timestamptz)-b.started_at))
                             AND s.next_run_at<=:at))
                        """)
                .param("at", Timestamp.from(Instant.now()))
                .query(Long.class)
                .list();
    }

    private Settings settings(long id) {
        return jdbc.sql(
                        "SELECT revision,spent,next_run_at,changed_at FROM timeline_settings WHERE broadcast_id=:id AND enabled FOR UPDATE")
                .param("id", id)
                .query(Settings.class)
                .optional()
                .orElse(null);
    }

    // 직전 분석 뒤 판매자가 상품을 바꿨거나 오래 쉰 경우 앞말은 이어 쓰지 않는다.
    private List<Line> context(
            long id,
            Settings settings,
            TimelineProgress.Snapshot last,
            long eventId,
            long since,
            List<Line> lines) {
        long first = lines.getFirst().offsetMs();
        if (last == null
                || last.eventId() != eventId
                || last.last().offsetMs() >= first
                || first - last.last().offsetMs() > 9000
                || "END".equals(last.last().action())
                || "LATE".equals(last.last().action())) return List.of();
        List<Line> before =
                jdbc.sql(
                                """
                                SELECT line_id,offset_ms,masked_text FROM timeline_lines
                                WHERE broadcast_id=:id AND revision=:rev AND processed AND expires_at>now()
                                  AND offset_ms BETWEEN :start AND :last
                                ORDER BY offset_ms DESC, line_id DESC LIMIT 80
                                """)
                        .param("id", id)
                        .param("rev", settings.revision())
                        .param("start", Math.max(since, first - 60000))
                        .param("last", last.last().offsetMs())
                        .query(Line.class)
                        .list()
                        .reversed();
        if (before.isEmpty() || before.getLast().offsetMs() != last.last().offsetMs())
            return List.of();
        // 긴 침묵, 가려진 구간을 건너뛰지 않는다. 새 발화를 먼저 담고 남은 공간에 앞말을 채운다.
        int length = lines.stream().mapToInt(l -> l.maskedText().length() + 1).sum() - 1;
        int start = before.size();
        long next = first;
        while (start > 0 && lines.size() + before.size() - start < 80) {
            var line = before.get(start - 1);
            length += line.maskedText().length() + 1;
            if (length > 500 || next - line.offsetMs() > 9000 || line.maskedText().isEmpty()) break;
            next = line.offsetMs();
            start--;
        }
        return before.subList(start, before.size());
    }

    @Transactional
    Job reserve(long id) {
        if (!captions.available()) return null;
        Broadcast b = broadcasts.findWithLockById(id).orElseThrow();
        Settings s = settings(id);
        UUID key = keys.active().orElse(null);
        var listening = speech.current();
        if (s == null || key == null || !listening.active() || !b.publicReplayAt(Instant.now()))
            return null;
        var now = Instant.now();
        if (b.getStatus() == BroadcastStatus.LIVE && s.nextRunAt().isAfter(now)) return null;
        long until =
                b.getEndedAt() != null
                        ? b.offsetMsAt(b.getEndedAt()) + 1
                        : b.offsetMsAt(now) / 15000 * 15000;
        List<Line> pending =
                jdbc.sql(
                                """
                                SELECT line_id,offset_ms,masked_text FROM timeline_lines WHERE broadcast_id=:id AND revision=:rev
                                    AND NOT processed AND expires_at>now() AND offset_ms<:until ORDER BY offset_ms,line_id LIMIT 80
                                """)
                        .param("id", id)
                        .param("rev", s.revision())
                        .param("until", until)
                        .query(Line.class)
                        .list();
        if (pending.isEmpty()) return null;
        // 서로 다른 구간이 밀려도 500자를 넘었다는 이유로 모두 처리했다고 표시하지 않는다.
        int length = 0;
        int count = 0;
        for (var line : pending) {
            length += line.maskedText().length() + (count == 0 ? 0 : 1);
            if (length > 500) break;
            count++;
        }
        var batch = pending.subList(0, count);
        // 확정 자막이 늦어지거나 한 번에 여러 번 소개를 바꿔도 발화 당시의 선택을 따른다.
        List<Line> lines = new ArrayList<>();
        List<CurrentProduct> owners = new ArrayList<>();
        var history = products.introductions(id);
        int cursor = 0;
        for (int i = 0; i < batch.size(); i++) {
            var line = batch.get(i);
            while (cursor < history.size()
                    && history.get(cursor).ended()
                    && history.get(cursor).endedMs() <= line.offsetMs()) cursor++;
            if (cursor == history.size()) break;
            var owner = history.get(cursor);
            if (owner.offsetMs() <= line.offsetMs()) {
                // 발화 없이 소개를 끝내고 같은 상품부터 다시 시작하면 번호만으로 경계를 구분할 수 없다.
                if (!owners.isEmpty()
                        && owners.getLast().productId() == owner.productId()
                        && owners.getLast().eventId() != owner.eventId()) {
                    count = i;
                    break;
                }
                lines.add(line);
                owners.add(owner);
            }
        }
        processed(id, batch.subList(0, count));
        if (lines.isEmpty()) return null;
        List<BroadcastProduct> items = products.findAll(id);
        List<Long> ids = items.stream().map(BroadcastProduct::id).toList();
        List<String> names =
                items.stream()
                        .map(p -> {
                            String name = TimelineCaptions.masked(p.name());
                            // 한 상품을 가려도 나머지 상품의 번호는 변하지 않는다.
                            return name == null ? "" : name;
                        })
                        .toList();
        if (items.isEmpty()
                || names.stream().allMatch(String::isBlank)
                || !TimelineCaptions.safeTogether(lines.stream().map(Line::maskedText).toList()))
            return null;
        var assigned = owners.stream().map(owner -> ids.indexOf(owner.productId()) + 1).toList();
        if (assigned.contains(0)) return null;
        var latest = owners.getLast();
        var first = owners.getFirst();
        var before = context(id, s, progress.read(id), first.eventId(), first.offsetMs(), lines);
        if (!before.isEmpty()) {
            var combined =
                    Stream.concat(before.stream(), lines.stream()).map(Line::maskedText).toList();
            if (!TimelineCaptions.safeTogether(combined)) return null;
        }
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Seoul"));
        if (s.spent() + RESERVE > BROADCAST_LIMIT
                || jdbc.sql(
                                        """
                                        INSERT INTO timeline_daily_cost(day,spent) VALUES(:day,:cost)
                                        ON CONFLICT(day) DO UPDATE SET spent=timeline_daily_cost.spent+excluded.spent
                                        WHERE timeline_daily_cost.spent+excluded.spent<=:dailyLimit
                                        """)
                                .param("day", day)
                                .param("cost", RESERVE)
                                .param("dailyLimit", DAILY_LIMIT)
                                .update()
                        == 0) {
            stop(id, s.revision(), "LIMIT");
            return null;
        }
        Instant next = b.getStartedAt().plusMillis(until + 15000);
        jdbc.sql(
                        "UPDATE timeline_settings SET spent=spent+:cost,next_run_at=:next WHERE broadcast_id=:id")
                .param("next", Timestamp.from(next))
                .param("id", id)
                .param("cost", RESERVE)
                .update();
        int split = before.size();
        while (split > 0
                && before.size() - split < 3
                && lines.getFirst().offsetMs() - before.get(split - 1).offsetMs() <= 9000) split--;
        var input =
                new TimelineAnalyzer.Input(
                        key,
                        names,
                        assigned.getLast(),
                        false,
                        TOPICS,
                        lines.stream().map(Line::maskedText).toList(),
                        items.stream().map(TimelineAnalyzer.Detail::from).toList(),
                        before.subList(split, before.size()).stream()
                                .map(Line::maskedText)
                                .toList(),
                        before.subList(0, split).stream().map(Line::maskedText).toList(),
                        assigned);
        var job =
                new Job(
                        id,
                        s.revision(),
                        latest.eventId(),
                        listening.revision(),
                        latest.offsetMs(),
                        day,
                        lines,
                        Stream.concat(before.stream(), lines.stream())
                                .map(line -> line.offsetMs() / 15000)
                                .distinct()
                                .toList(),
                        owners,
                        input);
        progress.started(job);
        return job;
    }

    private void processed(long id, List<Line> lines) {
        if (lines.isEmpty()) return;
        jdbc.sql(
                        "UPDATE timeline_lines SET processed=true WHERE broadcast_id=:id AND line_id IN (:lines)")
                .param("id", id)
                .param("lines", lines.stream().map(Line::lineId).toList())
                .update();
    }

    @Transactional
    void failed(Job job) {
        // 교체 전 키로 보낸 요청이 실패해도 새 키로 진행 중인 방송까지 끄지 않는다.
        broadcasts.findWithLockById(job.id()).orElseThrow();
        progress.discarded(job);
        if (validConnection(job)
                && products.findCurrent(job.id()).map(CurrentProduct::eventId).orElse(0L)
                        == job.eventId()) stop(job.id(), job.revision(), "FAILED");
    }

    private boolean validConnection(Job job) {
        var listening = speech.current();
        return listening.active()
                && listening.revision() == job.speechRevision()
                && keys.active().filter(job.input().keyId()::equals).isPresent();
    }

    private void stop(long id, UUID revision, String reason) {
        jdbc.sql(
                        """
                        UPDATE timeline_settings SET enabled=false,auto_switch=false,stop_reason=:reason,
                            revision=gen_random_uuid(),changed_at=clock_timestamp()
                        WHERE broadcast_id=:id AND revision=:rev AND enabled
                        """)
                .param("id", id)
                .param("rev", revision)
                .param("reason", reason)
                .update();
    }

    @Transactional
    void finish(Job job, TimelineAnalyzer.Result result) {
        result.validate(job.input());
        long id = job.id();
        Broadcast b = broadcasts.findWithLockById(id).orElseThrow();
        Settings s = settings(id);
        int refund =
                RESERVE
                        - (int)
                                Math.ceil(
                                        (result.inputTokens() * 0.14 + result.outputTokens() * 0.4)
                                                * 2.2);
        jdbc.sql("UPDATE timeline_settings SET spent=spent-:amount WHERE broadcast_id=:id")
                .param("amount", refund)
                .param("id", id)
                .update();
        jdbc.sql("UPDATE timeline_daily_cost SET spent=spent-:amount WHERE day=:day")
                .param("day", job.day())
                .param("amount", refund)
                .update();
        progress.discarded(job);
        // 비공개 전 요청한 분석은 보존하되 삭제되거나 만료된 방송은 제외한다.
        if (s == null
                || !s.revision().equals(job.revision())
                || !b.supportsReplayAt(Instant.now())
                || !validConnection(job)) return;
        // 응답을 기다리는 사이 판매자는 자유롭게 전환한다. 판매 이력은 불변이고 목차만 보충한다.
        if (jdbc.sql(
                        "SELECT EXISTS(SELECT 1 FROM timeline_lines WHERE broadcast_id=:id AND offset_ms/15000 IN (:windows) AND masked_text='')")
                .param("id", id)
                .param("windows", job.windows())
                .query(Boolean.class)
                .single()) return;
        for (var mark : result.marks()) {
            int index = mark.line() - 1;
            var owner = job.owners().get(index);
            saveMark(
                    b,
                    owner,
                    job.lines().get(index).offsetMs(),
                    TOPICS.get(mark.topic() - 1),
                    Math.max(owner.offsetMs(), b.offsetMsAt(s.changedAt())));
        }
        var topics =
                result.marks().stream()
                        .filter(mark ->
                                job.owners().get(mark.line() - 1).eventId() == job.eventId())
                        .map(mark -> TOPICS.get(mark.topic() - 1))
                        .distinct()
                        .toList();
        long offset = job.lines().getLast().offsetMs();
        var last = progress.read(id);
        if (last != null && last.last().offsetMs() > offset) return;
        progress.finished(
                job,
                new TimelineProgress.Analysis(
                        offset,
                        topics.isEmpty() ? null : job.owners().getLast().productId(),
                        topics,
                        "NONE"),
                job.eventId(),
                job.since(),
                b.getStartedAt());
    }

    // 앞선 발화가 늦게 와도 같은 소개의 기존 주제를 보존한다. 다음 소개까지 묶지 않는다.
    private void saveMark(Broadcast b, CurrentProduct owner, long at, String topic, long segment) {
        long id = b.getId();
        Instant expires = b.getStartedAt().plusMillis(at).plus(7, ChronoUnit.DAYS);
        jdbc.sql(
                        """
                        INSERT INTO timeline_marks(broadcast_id,product_id,offset_ms,topic,expires_at)
                        SELECT :id,:product,:at,:topic,:expires
                        WHERE NOT EXISTS (
                          SELECT 1 FROM timeline_marks m
                          WHERE m.broadcast_id=:id AND m.product_id=:product AND m.topic=:topic
                            AND m.offset_ms BETWEEN greatest(:at - 15000,:segment) AND :at + 15000
                            AND NOT EXISTS (SELECT 1 FROM broadcast_events e
                              WHERE e.broadcast_id=:id AND e.type='PRODUCT_CHANGED'
                                AND e.id>:event AND e.offset_ms<=m.offset_ms)
                        ) ON CONFLICT DO NOTHING
                        """)
                .param("id", id)
                .param("product", owner.productId())
                .param("event", owner.eventId())
                .param("at", at)
                .param("topic", topic)
                .param("segment", segment)
                .param("expires", Timestamp.from(expires))
                .update();
    }
}
