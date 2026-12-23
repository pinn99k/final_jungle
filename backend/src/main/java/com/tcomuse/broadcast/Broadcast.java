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
import java.time.Instant;

@Entity
@Table(name = "broadcasts")
public class Broadcast {

    /** 12/30까지는 화장품 방송만 만든다. */
    static final String DEFAULT_CATEGORY = "COSMETICS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;

    private String categoryCode;

    private long hostId;

    @Enumerated(EnumType.STRING)
    private BroadcastStatus status;

    private Instant createdAt;

    private Instant startedAt;

    private Instant endedAt;

    protected Broadcast() {}

    public Broadcast(String title, long hostId, Instant now) {
        this.title = title;
        this.categoryCode = DEFAULT_CATEGORY;
        this.hostId = hostId;
        this.status = BroadcastStatus.SCHEDULED;
        this.createdAt = now;
    }

    public void start(Instant now) {
        if (status != BroadcastStatus.SCHEDULED) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE,
                    status == BroadcastStatus.LIVE ? "이미 시작한 방송입니다." : "이미 종료된 방송입니다.");
        }
        status = BroadcastStatus.LIVE;
        startedAt = now;
    }

    public void end(Instant now) {
        if (status != BroadcastStatus.LIVE) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE,
                    status == BroadcastStatus.SCHEDULED ? "아직 시작하지 않은 방송입니다." : "이미 종료된 방송입니다.");
        }
        status = BroadcastStatus.ENDED;
        endedAt = now;
    }

    public boolean isHostedBy(long memberId) {
        return hostId == memberId;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getCategoryCode() {
        return categoryCode;
    }

    public long getHostId() {
        return hostId;
    }

    public BroadcastStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }
}
