package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

@Entity
@Table(name = "broadcasts")
public class Broadcast {

    /** 방송이 끝난 뒤에도 사던 사람이 마칠 수 있는 시간(R-504, 결정 #187). */
    public static final Duration ORDERS_AFTER_END = Duration.ofMinutes(5);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;

    private long companyId;

    private long hostId;

    private boolean aiHosted;

    private boolean trial;

    @Enumerated(EnumType.STRING)
    private BroadcastStatus status;

    private Instant scheduledAt;

    private Instant startedAt;

    private Instant endedAt;

    private Instant replayDeletedAt;

    private Instant replayHiddenAt;

    @Enumerated(EnumType.STRING)
    private EndReason endReason;

    private Instant createdAt;

    private String notice;

    private Instant noticeAt;

    protected Broadcast() {}

    /** 새로 만든 방송. 아직 켜지 않았다. 시작할 시각은 정하지 않으므로 비울 수 없는 칸에는 만든 때를 넣는다. */
    Broadcast(String title, long companyId, long hostId, Instant now, boolean aiHosted) {
        this.aiHosted = aiHosted;
        this.title = title;
        this.companyId = companyId;
        this.hostId = hostId;
        this.status = BroadcastStatus.SCHEDULED;
        this.scheduledAt = now;
        this.createdAt = now;
    }

    /** 시험 방송(R-1005). 손님에게 보이지 않고, 여기서는 살 수 없다. */
    static Broadcast trial(String title, long companyId, Instant now) {
        Broadcast broadcast = new Broadcast(title, companyId, companyId, now, true);
        broadcast.trial = true;
        return broadcast;
    }

    boolean isAiHosted() {
        return aiHosted;
    }

    boolean isTrial() {
        return trial;
    }

    /** 방송 시각. 방송 기록, 채팅, 주문이 모두 이 계산을 쓴다. 화면이 보낸 값을 믿지 않고 서버 시계로 계산한다. */
    public long offsetMsAt(Instant now) {
        if (startedAt == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 시작하지 않은 방송입니다.");
        }
        return Math.max(0, Duration.between(startedAt, now).toMillis());
    }

    /** 강제 종료 사유는 시청자에게 구분해 알리지 않는다. */
    boolean publicReplayAt(Instant now) {
        return canReadReplay(now, false);
    }

    boolean canReadReplay(Instant now, boolean admin) {
        return supportsReplayAt(now) && (admin || !replayHidden());
    }

    boolean supportsReplayAt(Instant now) {
        return status == BroadcastStatus.LIVE
                || replayManagement(now) == ReplayManagement.DELETABLE;
    }

    boolean replayHidden() {
        return replayHiddenAt != null;
    }

    void setReplayHidden(boolean hidden, Instant now) {
        if (replayManagement(now) != ReplayManagement.DELETABLE)
            throw new BusinessException(ErrorCode.INVALID_STATE, "공개 상태를 바꿀 수 없는 방송입니다.");
        if (replayHidden() != hidden) replayHiddenAt = hidden ? now : null;
    }

    ReplayManagement replayManagement(Instant now) {
        return ReplayManagement.of(endedAt, endReason, replayDeletedAt, now);
    }

    boolean replayDeleted() {
        return replayDeletedAt != null;
    }

    void deleteReplay(Instant now) {
        if (replayDeleted()) return;
        if (replayManagement(now) != ReplayManagement.DELETABLE) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "삭제할 수 있는 다시보기가 없습니다.");
        }
        replayHiddenAt = null;
        replayDeletedAt = now;
    }

    /** 방송 중일 때만 되는 일 앞에서 부른다. */
    public void requireLive() {
        if (status != BroadcastStatus.LIVE) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "방송 중이 아닙니다.");
        }
    }

    /** 이 방송으로 주문을 받기 전에 부른다. 상품 누름도 같은 때까지 받는다(결정 #278). */
    public void requireOrderable(Instant now) {
        if (trial) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "시험 방송에서는 살 수 없습니다.");
        }
        if (status == BroadcastStatus.SCHEDULED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 시작하지 않은 방송입니다.");
        }
        if (status == BroadcastStatus.ENDED && now.isAfter(endedAt.plus(ORDERS_AFTER_END))) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "방송이 끝난 지 5분이 지나 이 방송에서는 살 수 없습니다.");
        }
    }

    /** 이때나 그 뒤에 끝난 방송이면 아직 주문을 받는다. 방송 여럿을 SQL 하나로 읽을 때 쓴다. */
    public static Instant ordersOpenIfEndedSince(Instant now) {
        return now.minus(ORDERS_AFTER_END);
    }

    /** 이미 켜져 있으면 처음 켠 때를 그대로 두고 {@code false}를 돌려준다. */
    boolean start(Instant now) {
        if (status == BroadcastStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "끝난 방송은 다시 켤 수 없습니다.");
        }
        if (status == BroadcastStatus.LIVE) {
            return false;
        }
        status = BroadcastStatus.LIVE;
        startedAt = now;
        return true;
    }

    /** 이미 끝났으면 처음 끝난 때와 이유를 그대로 두고 {@code false}를 돌려준다. */
    boolean end(EndReason reason, Instant now) {
        if (status == BroadcastStatus.SCHEDULED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 시작하지 않은 방송입니다.");
        }
        if (status == BroadcastStatus.ENDED) {
            return false;
        }
        status = BroadcastStatus.ENDED;
        // 서버 시계가 뒤로 가도 끝이 시작보다 앞서지 않게 한다. DB도 그런 값을 거부한다.
        endedAt = now.isBefore(startedAt) ? startedAt : now;
        endReason = reason;
        return true;
    }

    /** 앞의 공지를 새 공지로 바꾼다. 같은 글이면 처음 올린 때를 그대로 두고 {@code false}를 돌려준다. */
    boolean post(String notice, Instant now) {
        requireLive();
        if (notice.equals(this.notice)) {
            return false;
        }
        // 화면은 더 늦은 공지를 고른다. 같은 밀리초에 또 올리거나 서버 시계가 뒤로 가도 새 공지가 더 늦어야 한다.
        noticeAt = noticeAt == null || now.isAfter(noticeAt) ? now : noticeAt.plusMillis(1);
        this.notice = notice;
        return true;
    }

    public Long getId() {
        return id;
    }

    long getHostId() {
        return hostId;
    }

    String getTitle() {
        return title;
    }

    BroadcastStatus getStatus() {
        return status;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getStartedAt() {
        return startedAt;
    }

    Instant getEndedAt() {
        return endedAt;
    }

    EndReason getEndReason() {
        return endReason;
    }

    /** 올린 공지가 없으면 {@code null}이다. */
    BroadcastNotice getNotice() {
        return notice == null ? null : new BroadcastNotice(notice, noticeAt);
    }
}
