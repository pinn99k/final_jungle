package com.tcomuse.broadcast;

import java.text.Normalizer;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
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
    private final boolean enabled;

    TimelineCaptions(
            JdbcClient jdbc,
            TransactionTemplate tx,
            @Value("${app.timeline.enabled:false}") boolean enabled) {
        this.tx = tx;
        this.enabled = enabled;
        this.jdbc = jdbc;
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
        if (!enabled) return;
        try {
            tx.executeWithoutResult(status -> store(broadcastId, lineId, spokenAt, masked(text)));
        } catch (RuntimeException failure) {
            // 목차 저장 실패가 위험 발언 판정을 다시 실행시키면 안 된다.
            log.warn("타임라인 자막 저장 실패: broadcastId={}", broadcastId);
        }
    }

    private void store(long broadcastId, UUID lineId, Instant spokenAt, String safe) {
        if (jdbc.sql(
                        "SELECT revision FROM timeline_settings WHERE broadcast_id=:id AND enabled FOR UPDATE")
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
        // 한 줄이 의심스럽거나 여러 줄을 이었을 때 개인정보가 되면 구간 전체를 비운다.
        // 빈 표시는 같은 구간의 늦은 줄도 제외하는 데 쓴다.
        var texts =
                jdbc.sql(
                                "SELECT masked_text FROM timeline_lines WHERE broadcast_id=:id AND offset_ms>=:window * 15000 AND offset_ms<(:window + 1) * 15000 ORDER BY offset_ms,line_id")
                        .param("id", broadcastId)
                        .param("window", window)
                        .query(String.class)
                        .list();
        if (texts.contains("") || masked(String.join(" ", texts)) == null) {
            jdbc.sql(
                            "DELETE FROM timeline_marks WHERE broadcast_id=:id AND offset_ms/15000=:window")
                    .param("id", broadcastId)
                    .param("window", window)
                    .update();
            jdbc.sql(
                            "UPDATE timeline_lines SET masked_text='',processed=true WHERE broadcast_id=:id AND offset_ms/15000=:window")
                    .param("id", broadcastId)
                    .param("window", window)
                    .update();
        }
    }

    @Scheduled(fixedDelay = 60000, scheduler = "timelineScheduler")
    public void purge() {
        jdbc.sql("DELETE FROM timeline_lines WHERE expires_at<=now()").update();
        jdbc.sql("DELETE FROM timeline_marks WHERE expires_at<=now()").update();
    }
}
