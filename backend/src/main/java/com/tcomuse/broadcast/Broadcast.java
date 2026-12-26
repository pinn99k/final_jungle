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

    /** 켰으면 참, 이미 켜져 있었으면 거짓. 버튼을 두 번 눌러도 처음 켠 때를 지킨다. */
    boolean start(Instant now) {
        if (status == BroadcastStatus.LIVE) {
            return false;
        }
        if (status == BroadcastStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "끝난 방송은 다시 켤 수 없습니다.");
        }
        status = BroadcastStatus.LIVE;
        startedAt = now;
        return true;
    }

    /** 끝냈으면 참, 이미 끝나 있었으면 거짓. */
    boolean end(Instant now, EndReason reason) {
        if (status == BroadcastStatus.ENDED) {
            return false;
        }
        requireLive();
        status = BroadcastStatus.ENDED;
        endedAt = now;
        endReason = reason;
        return true;
    }

    public void requireLive() {
        if (status != BroadcastStatus.LIVE) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "방송 중이 아닙니다.");
        }
    }

    /** 방송을 시작한 뒤 지난 시간. 화면이 보낸 값을 믿지 않고 서버 시계로 계산한다. */
    public long offsetMsAt(Instant now) {
        if (startedAt == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 시작하지 않은 방송입니다.");
        }
        return Math.max(0, Duration.between(startedAt, now).toMillis());
    }

    public Long getId() {
        return id;
    }

    String getTitle() {
        return title;
    }

    long getHostId() {
        return hostId;
    }

    BroadcastStatus getStatus() {
        return status;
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
