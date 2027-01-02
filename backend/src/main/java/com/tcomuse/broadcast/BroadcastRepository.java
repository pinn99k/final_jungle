package com.tcomuse.broadcast;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface BroadcastRepository extends JpaRepository<Broadcast, Long> {

    /** 진행하는 사람이 켜고 끌 때 쓴다. 버튼을 두 번 눌러도 차례로 처리되게 그 줄을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Broadcast> findWithLockByIdAndHostId(long id, long hostId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Broadcast> findWithLockById(long id);

    /** 이때나 그 전에 켜서 아직 방송 중인 것. */
    @Query("SELECT b.id FROM Broadcast b WHERE b.status = LIVE AND b.startedAt <= :at")
    List<Long> findIdsLiveSince(Instant at);

    // 녹화 조회를 기다리는 사이 바뀐 권한은 영속성 컨텍스트에 남은 방송 객체로 판단하지 않는다.
    @Query(
            """
            SELECT COUNT(b) > 0 FROM Broadcast b
            WHERE b.id = :id AND b.status = :status AND b.replayDeletedAt IS NULL
              AND (:admin = true OR b.replayHiddenAt IS NULL)
            """)
    boolean replayStillVisible(long id, BroadcastStatus status, boolean admin);

    /** 시험 방송은 기업의 방송 목록과 리포트에 나오지 않는다. */
    List<Broadcast> findByCompanyIdAndTrialFalse(long companyId);

    Optional<Broadcast> findByIdAndHostId(long id, long hostId);

    Optional<Broadcast> findByIdAndCompanyId(long id, long companyId);

    List<Broadcast> findByHostId(long hostId);
}
