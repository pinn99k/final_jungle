package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.speech.SpeechSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 시청용 영상이 아직 없어도 진행자는 자기 방송의 목차를 확인하고 고칠 수 있다. */
@Service
class TimelineChapters {
    record Chapter(long productId, @NotBlank String topic, long offsetMs, boolean manual) {}

    record Edit(
            @NotNull Long productId,
            @NotBlank String topic,
            Long eventId,
            @Valid Chapter original,
            UUID revision) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final JdbcClient jdbc;
    private final TimelineCaptions captions;
    private final SpeechSettings speech;

    TimelineChapters(
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            JdbcClient jdbc,
            TimelineCaptions captions,
            SpeechSettings speech) {
        this.captions = captions;
        this.speech = speech;
        this.broadcasts = broadcasts;
        this.products = products;
        this.jdbc = jdbc;
    }

    record History(List<Chapter> marks, List<CurrentProduct> introductions) {}

    History read(long id, long hostId) {
        broadcasts
                .findByIdAndHostId(id, hostId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND))
                .requireLive();
        return new History(list(id), products.introductions(id).reversed());
    }

    private List<Chapter> list(long id) {
        return jdbc.sql(
                        """
                        SELECT product_id,topic,offset_ms,manual FROM timeline_marks
                        WHERE broadcast_id=:id AND expires_at>now() ORDER BY offset_ms DESC,product_id,topic
                        """)
                .param("id", id)
                .query(Chapter.class)
                .list();
    }

    private Broadcast lock(long id, long hostId) {
        var broadcast =
                broadcasts
                        .findWithLockByIdAndHostId(id, hostId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        broadcast.requireLive();
        return broadcast;
    }

    // 설정과 상품 변경은 같은 방송 잠금 아래에서 처리한다. 다시 켜면 이번 시각이 목차의 시작이다.
    void start(Broadcast broadcast, long productId, Instant at) {
        if (!captions.available() || !speech.current().active()) return;
        jdbc.sql(
                        """
                        INSERT INTO timeline_marks(broadcast_id,product_id,offset_ms,topic,expires_at,manual)
                        SELECT :id,:product,:offset,'상품 소개',:expires,true
                        FROM timeline_settings WHERE broadcast_id=:id AND enabled
                        AND EXISTS(SELECT 1 FROM timeline_keys WHERE active)
                        ON CONFLICT DO NOTHING
                        """)
                .param("id", broadcast.getId())
                .param("product", productId)
                .param("offset", broadcast.offsetMsAt(at))
                .param("expires", Timestamp.from(at.plus(7, ChronoUnit.DAYS)))
                .update();
    }

    private static boolean introduction(String topic) {
        return "상품 소개".equals(topic) || "소개 시작".equals(topic);
    }

    @Transactional
    Chapter save(long id, long hostId, Edit edit) {
        var b = lock(id, hostId);
        if (!TimelineJobs.TOPICS.contains(edit.topic())
                && !(edit.original() != null
                        && introduction(edit.original().topic())
                        && edit.topic().equals(edit.original().topic())))
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "목록에서 주제를 골라 주세요.");
        if (!products.contains(id, edit.productId()))
            throw new BusinessException(ErrorCode.NOT_FOUND);
        long offset;
        if (edit.original() == null) {
            var revision =
                    jdbc.sql(
                                    """
                                    SELECT revision FROM timeline_settings WHERE broadcast_id=:id AND enabled
                                    AND EXISTS(SELECT 1 FROM timeline_keys WHERE active) FOR UPDATE
                                    """)
                            .param("id", id)
                            .query(UUID.class)
                            .optional();
            if (revision.isEmpty() || !captions.available() || !speech.current().active())
                throw new BusinessException(
                        ErrorCode.INVALID_STATE, "AI 타임라인을 켜고 상품을 소개할 때 주제를 추가할 수 있어요.");
            if (edit.revision() != null && !edit.revision().equals(revision.get())) throw stale();
            var current = products.findCurrent(id).orElseThrow(TimelineChapters::stale);
            if (current.ended()
                    || current.productId() != edit.productId()
                    || edit.eventId() == null
                    || current.eventId() != edit.eventId()) throw stale();
            offset = b.offsetMsAt(Instant.now());
        } else {
            // 지난 목차를 바로잡을 때는 원래 시각을 쓰며 판매 이력이나 주문은 손대지 않는다.
            remove(id, edit.original());
            offset = edit.original().offsetMs();
        }
        var mark = new Chapter(edit.productId(), edit.topic(), offset, true);
        Instant expires = b.getStartedAt().plusMillis(offset).plus(7, ChronoUnit.DAYS);
        int inserted =
                jdbc.sql(
                                """
                                INSERT INTO timeline_marks(broadcast_id,product_id,offset_ms,topic,expires_at,manual)
                                VALUES(:id,:product,:at,:topic,:expires,true)
                                ON CONFLICT DO NOTHING
                                """)
                        .param("id", id)
                        .param("product", mark.productId())
                        .param("at", offset)
                        .param("topic", mark.topic())
                        .param("expires", Timestamp.from(expires))
                        .update();
        if (inserted == 0)
            throw new BusinessException(ErrorCode.INVALID_STATE, "같은 시각에 이미 등록한 주제예요.");
        return mark;
    }

    @Transactional
    void delete(long id, long hostId, Chapter chapter) {
        lock(id, hostId);
        remove(id, chapter);
    }

    private void remove(long id, Chapter chapter) {
        if (!TimelineJobs.TOPICS.contains(chapter.topic()) && !introduction(chapter.topic()))
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        int deleted =
                jdbc.sql(
                                """
                                DELETE FROM timeline_marks WHERE broadcast_id=:id AND product_id=:product
                                      AND offset_ms=:at AND topic=:topic AND manual=:manual AND expires_at>now()
                                """)
                        .param("id", id)
                        .param("product", chapter.productId())
                        .param("at", chapter.offsetMs())
                        .param("topic", chapter.topic())
                        .param("manual", chapter.manual())
                        .update();
        if (deleted != 1) throw stale();
    }

    private static BusinessException stale() {
        return new BusinessException(ErrorCode.INVALID_STATE, "소개 상품이나 기록이 바뀌었어요. 다시 확인해 주세요.");
    }
}
