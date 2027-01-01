package com.tcomuse.broadcast;

import java.text.Normalizer;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** #241이 중복과 권한을 확인한 확정 발화만 받는다. 인식 원문은 저장하지 않는다. */
@Service
public class TimelineCaptions {
    private static final Logger log = LoggerFactory.getLogger(TimelineCaptions.class);
    // "구매하시면 구성품도"처럼 시·구가 떨어져 나오는 판매 말은 주소가 아니다.
    private static final Pattern REGION =
            Pattern.compile(
                    "(?:서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충북|충남|전북|전남|경북|경남|제주"
                            + "|충청[남북]|전라[남북]|경상[남북])(?:특별자치시|특별자치도|특별시|광역시|시|도)?[가-힣]{1,6}(?:시|군|구|읍|면|동)"
                            + "|[가-힣]{2,5}시[가-힣]{1,4}(?:구|군)[가-힣]{1,5}(?:동|읍|면|로|길)"
                            + "|[0-9]+동[0-9]+호|[가-힣]{2,}(?:로|길|동)[0-9]");
    private static final Pattern PRIVATE =
            Pattern.compile(
                    "@|https?[:：]|www[.]|[.](?:com|kr)\\b|주소|아파트|거주지|우편|계좌|연락|전화|통장|신분증|배송지|수령인|수취인"
                            + "|고객번호|주문번호|운송장|생년|실명|본명|제이름|비밀번호|인스타|카톡|오픈채팅|이메일|주민등록|성함|라고합니다"
                            + "|휴대폰|핸드폰|메일|아이디|닉네임|이름은|주민|인증번호|비번|카드번호|택배지|개인정보|저는[가-힣]{2,4}입니다"
                            + "|[A-Za-z0-9_-]{24}|Bearer|[0공영][1일][0공영]|[0-9]{6,}|[공영일이삼사오육칠팔구0-9]{7,}",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME =
            Pattern.compile(
                    "(?<![가-힣A-Za-z0-9_])[가-힣A-Za-z0-9_]{1,24}\\s*(님|씨)(?=\\s|\\p{P}|$|은|는|이|가|께|도)");

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final boolean configured;
    private final TimelineAnalyzer analyzer;
    private final TimelineProgress progress;

    TimelineCaptions(
            JdbcClient jdbc,
            TransactionTemplate tx,
            TimelineProgress progress,
            TimelineAnalyzer analyzer,
            @Value("${app.timeline.enabled:false}") boolean enabled,
            @Value("${app.speech.enabled}") boolean speech) {
        this.tx = tx;
        this.progress = progress;
        this.configured = enabled && speech;
        this.analyzer = analyzer;
        this.jdbc = jdbc;
    }

    boolean available() {
        return configured && analyzer.ready();
    }

    static String masked(String input) {
        if (input == null || input.length() > 500) return null;
        String text = Normalizer.normalize(input, Normalizer.Form.NFKC).strip();
        String compact = text.replaceAll("[\\p{Z}\\s\\p{P}\\p{Cf}−~]+", "");
        if (text.isBlank()
                || text.length() > 500
                || PRIVATE.matcher(text).find()
                || PRIVATE.matcher(compact).find()
                || REGION.matcher(compact).find()) return null;
        return NAME.matcher(text).replaceAll("[이름]");
    }

    public void accept(long broadcastId, UUID lineId, Instant spokenAt, String text) {
        if (!available()) return;
        try {
            tx.executeWithoutResult(status -> store(broadcastId, lineId, spokenAt, masked(text)));
        } catch (RuntimeException failure) {
            // 목차 저장 실패가 위험 발언 판정을 다시 실행시키면 안 된다.
            log.warn("타임라인 자막 저장 실패: broadcastId={}", broadcastId);
        }
    }

    private void store(long broadcastId, UUID lineId, Instant spokenAt, String safe) {
        if (jdbc.sql(
                        "SELECT revision FROM timeline_settings WHERE broadcast_id=:id AND enabled AND EXISTS(SELECT 1 FROM speech_settings WHERE id=1 AND enabled) AND EXISTS(SELECT 1 FROM timeline_keys WHERE active) FOR UPDATE")
                .param("id", broadcastId)
                .query(UUID.class)
                .optional()
                .isEmpty()) return;
        if (jdbc.sql(
                        """
                        SELECT EXISTS(SELECT 1 FROM speech_warnings WHERE broadcast_id=:id AND spoken_at<=:at
                          AND (released_at IS NULL OR released_at>:at))
                        """)
                .param("id", broadcastId)
                .param("at", java.sql.Timestamp.from(spokenAt))
                .query(Boolean.class)
                .single()) safe = null;
        Long window =
                jdbc.sql(
                                """
                                INSERT INTO timeline_lines(broadcast_id,line_id,offset_ms,masked_text,revision,expires_at)
                                SELECT b.id,:line, floor(extract(epoch FROM (cast(:at AS timestamptz)-b.started_at))*1000),
                                    :text,s.revision,cast(:at AS timestamptz)+interval '7 days'
                                FROM broadcasts b JOIN timeline_settings s ON b.id=s.broadcast_id
                                WHERE b.id=:id AND b.status='LIVE' AND s.enabled AND :at>=b.started_at AND :at>=s.changed_at
                                  AND :at<=now() AND :at>now()-interval '7 days'
                                  AND (SELECT product_id FROM broadcast_events
                                       WHERE broadcast_id=b.id AND type='PRODUCT_CHANGED' AND occurred_at<=:at
                                       ORDER BY id DESC LIMIT 1) IS NOT NULL
                                ON CONFLICT DO NOTHING RETURNING offset_ms/15000
                                """)
                        .param("id", broadcastId)
                        .param("line", lineId)
                        .param("at", java.sql.Timestamp.from(spokenAt))
                        .param("text", safe == null ? "" : safe)
                        .query(Long.class)
                        .optional()
                        .orElse(null);
        if (window == null) return;
        // 늦게 도착한 자막이 앞뒤 구간의 호칭과 이어질 수 있어 발화 시각순으로 확인한다.
        record Part(long window, String text) {}
        var parts =
                jdbc
                        .sql(
                                """
                                SELECT offset_ms/15000,masked_text FROM timeline_lines
                                WHERE broadcast_id=:id AND offset_ms>=:start AND offset_ms<:end
                                ORDER BY offset_ms,line_id
                                """)
                        .param("id", broadcastId)
                        .param("start", (window - 1) * 15000)
                        .param("end", (window + 2) * 15000)
                        .query((rs, row) -> new Part(rs.getLong(1), rs.getString(2)))
                        .list()
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        Part::window,
                                        Collectors.mapping(Part::text, Collectors.toList())));
        var before = parts.getOrDefault(window - 1, List.of());
        var current = parts.get(window);
        var after = parts.getOrDefault(window + 1, List.of());
        boolean left = splitPrivate(before, current);
        boolean right = splitPrivate(current, after);
        if (left || right || !safeTogether(current)) {
            exclude(broadcastId, left ? window - 1 : window, right ? window + 1 : window);
        }
    }

    private static boolean splitPrivate(List<String> left, List<String> right) {
        if (left.isEmpty() || right.isEmpty()) return false;
        // 이미 제외한 구간의 빈 줄을 넘어 새 구간까지 연쇄로 지우지 않는다.
        String before = String.join(" ", left);
        String after = String.join(" ", right);
        if (NAME.matcher(left.getLast() + " " + right.getFirst()).find()) return true;
        if (left.contains("")
                || right.contains("")
                || masked(before) == null
                || masked(after) == null) return false;
        // 500자 제한은 요청 길이 제한이다. 두 구간을 합치기 전에 경계의 양쪽만 확인한다.
        return masked(
                        before.substring(Math.max(0, before.length() - 80))
                                + " "
                                + after.substring(0, Math.min(80, after.length())))
                == null;
    }

    // 합쳤을 때 새로 치환할 부분이 있으면 이미 나눈 줄을 그대로 보관하거나 전송할 수 없다.
    static boolean safeTogether(List<String> texts) {
        if (texts.contains("")) return false;
        String joined = String.join(" ", texts);
        return joined.equals(masked(joined));
    }

    private void exclude(long broadcastId, long first, long last) {
        long start = first * 15000;
        long end = (last + 1) * 15000;
        jdbc.sql(
                        "DELETE FROM timeline_marks WHERE broadcast_id=:id AND offset_ms>=:start AND offset_ms<:end AND NOT manual")
                .param("id", broadcastId)
                .param("start", start)
                .param("end", end)
                .update();
        progress.exclude(broadcastId, start, end);
        // 빈 표시는 같은 구간에 뒤늦게 들어온 줄도 제외하는 데 쓴다.
        jdbc.sql(
                        """
                        UPDATE timeline_lines SET masked_text='',processed=true
                        WHERE broadcast_id=:id AND offset_ms>=:start AND offset_ms<:end
                        """)
                .param("id", broadcastId)
                .param("start", start)
                .param("end", end)
                .update();
    }

    @Scheduled(fixedDelay = 60000, scheduler = "timelineScheduler")
    public void purge() {
        jdbc.sql("DELETE FROM timeline_lines WHERE expires_at<=now()").update();
        jdbc.sql("DELETE FROM timeline_marks WHERE expires_at<=now()").update();
        progress.purge();
    }
}
