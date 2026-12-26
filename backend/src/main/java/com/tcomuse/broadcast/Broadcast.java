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

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;

    private long companyId;

    private long hostId;

    @Enumerated(EnumType.STRING)
    private BroadcastStatus status;

    private Instant scheduledAt;

    private Instant startedAt;

    private Instant endedAt;

    @Enumerated(EnumType.STRING)
    private EndReason endReason;

    private Instant createdAt;

    protected Broadcast() {}

    /** 새로 만든 방송. 아직 켜지 않았다. 시작할 시각은 정하지 않으므로 비울 수 없는 칸에는 만든 때를 넣는다. */
    Broadcast(String title, long companyId, long hostId, Instant now) {
        this.title = title;
        this.companyId = companyId;
        this.hostId = hostId;
        this.status = BroadcastStatus.SCHEDULED;
        this.scheduledAt = now;
        this.createdAt = now;
    }

    /** 방송 시각. 방송 기록, 채팅, 주문이 모두 이 계산을 쓴다. 화면이 보낸 값을 믿지 않고 서버 시계로 계산한다. */
    public long offsetMsAt(Instant now) {
        if (startedAt == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 시작하지 않은 방송입니다.");
        }
        return Math.max(0, Duration.between(startedAt, now).toMillis());
    }

    /** 방송 중일 때만 되는 일 앞에서 부른다. */
    public void requireLive() {
        if (status != BroadcastStatus.LIVE) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "방송 중이 아닙니다.");
        }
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
}
