package com.tcomuse.broadcast;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface BroadcastRepository extends JpaRepository<Broadcast, Long> {

    List<Broadcast> findTop100ByOrderByIdDesc();

    List<Broadcast> findTop100ByStatusOrderByIdDesc(BroadcastStatus status);

    /** 시작 버튼을 동시에 두 번 눌러도 한 번만 성공하도록 상태를 바꿀 때는 행을 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Broadcast b where b.id = :id")
    Optional<Broadcast> findByIdForUpdate(long id);
}
