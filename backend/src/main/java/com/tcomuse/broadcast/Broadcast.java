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

    public Long getId() {
        return id;
    }

    String getTitle() {
        return title;
    }

    BroadcastStatus getStatus() {
        return status;
    }

    Instant getStartedAt() {
        return startedAt;
    }
}
