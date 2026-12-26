package com.tcomuse.broadcast;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface BroadcastRepository extends JpaRepository<Broadcast, Long> {

    /** 켜기, 상품 바꾸기, 끝내기가 한꺼번에 와도 하나씩 처리하도록 줄을 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Broadcast b where b.id = :id and b.hostId = :hostId")
    Optional<Broadcast> findOwnForUpdate(long id, long hostId);
}
