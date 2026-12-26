package com.tcomuse.broadcast;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface BroadcastRepository extends JpaRepository<Broadcast, Long> {

    /** 진행하는 사람이 켜고 끌 때 쓴다. 버튼을 두 번 눌러도 차례로 처리되게 그 줄을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Broadcast> findWithLockByIdAndHostId(long id, long hostId);

    Optional<Broadcast> findByIdAndHostId(long id, long hostId);

    Optional<Broadcast> findByIdAndCompanyId(long id, long companyId);

    List<Broadcast> findByHostId(long hostId);

    List<Broadcast> findByCompanyId(long companyId);
}
