package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TimelineJobs {
    // 실험 단가로 입력 8192, 출력 384 토큰의 상한을 먼저 잡는다. 단위는 1/1000원이다.
    static final int RESERVE = 3000;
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

    record Settings(UUID revision, boolean autoSwitch, long spent, Instant nextRunAt) {}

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
            LocalDate day,
            List<Long> ids,
            List<Line> lines,
            TimelineAnalyzer.Input input) {}

    private final JdbcClient jdbc;
    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final BroadcastHostService host;
    private final TimelineKeys keys;

    TimelineJobs(
            JdbcClient jdbc,
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            BroadcastHostService host,
            TimelineKeys keys) {
        this.jdbc = jdbc;
        this.broadcasts = broadcasts;
        this.products = products;
        this.host = host;
        this.keys = keys;
    }

    List<Long> pending() {
        return jdbc.sql(
                        """
                        SELECT DISTINCT l.broadcast_id FROM timeline_lines l
                        JOIN timeline_settings s ON l.broadcast_id=s.broadcast_id AND l.revision=s.revision
                        JOIN broadcasts b ON b.id=l.broadcast_id
                        WHERE s.enabled AND NOT l.processed AND l.expires_at>now()
                          AND b.replay_deleted_at IS NULL AND b.replay_hidden_at IS NULL
                          AND (b.status='LIVE' OR b.end_reason IN ('HOST','TIME_LIMIT'))
                          AND (b.status='ENDED' OR ((l.offset_ms/15000+1)*15 <= extract(epoch FROM (now()-b.started_at))
                             AND s.next_run_at<=now()))
                        """)
                .query(Long.class)
                .list();
    }

    private Settings settings(long id) {
        return jdbc.sql(
                        "SELECT revision,auto_switch,spent,next_run_at FROM timeline_settings WHERE broadcast_id=:id AND enabled FOR UPDATE")
                .param("id", id)
                .query(Settings.class)
                .optional()
                .orElse(null);
    }

    @Transactional
    Job reserve(long id) {
        Broadcast b = broadcasts.findWithLockById(id).orElseThrow();
        Settings s = settings(id);
        UUID key = keys.active().orElse(null);
        if (s == null || key == null || !b.publicReplayAt(Instant.now())) return null;
        if (b.getStatus() == BroadcastStatus.LIVE && s.nextRunAt().isAfter(Instant.now()))
            return null;
        long until =
                b.getEndedAt() != null
                        ? b.offsetMsAt(b.getEndedAt()) + 1
                        : b.offsetMsAt(Instant.now()) / 15000 * 15000;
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
        // 받아쓰기가 다음 경계까지 늦어진 줄도 이때 한 번에 보낸다.
        List<Line> lines = pending;
        jdbc.sql(
                        "UPDATE timeline_lines SET processed=true WHERE broadcast_id=:id AND line_id IN (:lines)")
                .param("id", id)
                .param("lines", lines.stream().map(Line::lineId).toList())
                .update();
        List<BroadcastProduct> items = products.findAll(id);
        List<Long> ids = items.stream().map(BroadcastProduct::id).toList();
        List<String> names = items.stream().map(p -> TimelineCaptions.masked(p.name())).toList();
        if (items.isEmpty()
                || names.stream().anyMatch(java.util.Objects::isNull)
                || !TimelineCaptions.safeTogether(lines.stream().map(Line::maskedText).toList()))
            return null;
        var current = products.findCurrent(id).orElse(null);
        int active = current == null || current.ended() ? 0 : ids.indexOf(current.productId()) + 1;
        if (active == 0 && !s.autoSwitch()) return null;
        // 구간이 닫히기 직전 수동으로 바꿨다면 그 이전 말로 다시 전환하지 않는다.
        if (current != null) {
            long changed = current.ended() ? current.endedMs() : current.offsetMs();
            lines = lines.stream().filter(line -> line.offsetMs() >= changed).toList();
            if (lines.isEmpty()) return null;
        }
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Seoul"));
        if (s.spent() + RESERVE > 100000
                || jdbc.sql(
                                        """
                                        INSERT INTO timeline_daily_cost(day,spent) VALUES(:day,:cost)
                                        ON CONFLICT(day) DO UPDATE SET spent=timeline_daily_cost.spent+excluded.spent
                                        WHERE timeline_daily_cost.spent+excluded.spent<=500000
                                        """)
                                .param("day", day)
                                .param("cost", RESERVE)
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
        var input =
                new TimelineAnalyzer.Input(
                        key,
                        names,
                        active,
                        s.autoSwitch(),
                        TOPICS,
                        lines.stream().map(Line::maskedText).toList());
        return new Job(
                id, s.revision(), current == null ? 0 : current.eventId(), day, ids, lines, input);
    }

    @Transactional
    void failed(Job job) {
        // 교체 전 키로 보낸 요청이 실패해도 새 키로 진행 중인 방송까지 끄지 않는다.
        if (keys.active().filter(job.input().keyId()::equals).isPresent())
            stop(job.id(), job.revision(), "FAILED");
    }

    private void stop(long id, UUID revision, String reason) {
        jdbc.sql(
                        "UPDATE timeline_settings SET enabled=false,auto_switch=false,stop_reason=:reason WHERE broadcast_id=:id AND revision=:rev")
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
        // 예약한 자막은 다시 분석하지 않으므로 비공개로 바뀌어도 이미 요청한 결과는 보관한다.
        if (s == null
                || !s.revision().equals(job.revision())
                || !b.supportsReplayAt(Instant.now())
                || keys.active().filter(job.input().keyId()::equals).isEmpty()) return;
        // 사용자가 AI 응답을 기다리는 사이 직접 바꾼 상품은 덮지 않는다.
        if (products.findCurrent(id).map(CurrentProduct::eventId).orElse(0L) != job.eventId()
                || jdbc.sql(
                                "SELECT EXISTS(SELECT 1 FROM timeline_lines WHERE broadcast_id=:id AND offset_ms/15000 IN (:windows) AND masked_text='')")
                        .param("id", id)
                        .param(
                                "windows",
                                job.lines().stream()
                                        .map(line -> line.offsetMs() / 15000)
                                        .distinct()
                                        .toList())
                        .query(Boolean.class)
                        .single()) return;
        for (var mark : result.marks()) {
            saveMark(
                    b,
                    job.ids().get(mark.product() - 1),
                    job.lines().get(mark.line() - 1).offsetMs(),
                    TOPICS.get(mark.topic() - 1));
        }
        if (result.target() == 0) return;
        long target = job.ids().get(result.target() - 1);
        long spoken = job.lines().get(result.line() - 1).offsetMs();
        // 늦게 바뀐 판매 이력은 그대로 두고 새 상품을 실제로 말한 첫 줄을 따로 연다.
        saveMark(b, target, spoken, "소개 시작");
        if (b.getStatus() == BroadcastStatus.LIVE
                && s.autoSwitch()
                && b.offsetMsAt(Instant.now()) - spoken < 30000) {
            host.introduce(id, b.getHostId(), target);
        }
    }

    private void saveMark(Broadcast b, long product, long at, String topic) {
        long id = b.getId();
        Instant expires = b.getStartedAt().plusMillis(at).plus(7, ChronoUnit.DAYS);
        jdbc.sql(
                        """
                        INSERT INTO timeline_marks(broadcast_id,product_id,offset_ms,topic,expires_at)
                        SELECT :id,:product,:at,:topic,:expires
                        WHERE NOT EXISTS (SELECT 1 FROM timeline_marks WHERE broadcast_id=:id AND product_id=:product AND topic=:topic
                          AND offset_ms BETWEEN :at - 15000 AND :at) ON CONFLICT DO NOTHING
                        """)
                .param("id", id)
                .param("product", product)
                .param("at", at)
                .param("topic", topic)
                .param("expires", Timestamp.from(expires))
                .update();
    }
}
