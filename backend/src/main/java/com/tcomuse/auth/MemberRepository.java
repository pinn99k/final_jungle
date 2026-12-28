package com.tcomuse.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByEmail(String email);

    /** 이메일이나 닉네임이 겹치면 넣지 않고 0을 준다. 먼저 찾아보고 넣으면 동시에 가입할 때 둘 다 없다고 본다. */
    @Transactional
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    INSERT INTO members (email, password_hash, nickname, role, created_at)
                    VALUES (:email, :passwordHash, :nickname, :role, :now)
                    ON CONFLICT DO NOTHING
                    """)
    int insertIfNew(String email, String passwordHash, String nickname, String role, Instant now);
}
