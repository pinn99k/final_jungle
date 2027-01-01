package com.tcomuse.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.lang.Nullable;
import org.springframework.transaction.annotation.Transactional;

interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByEmail(String email);

    /**
     * 이메일이나 닉네임이 겹치면 넣지 않고 0을 준다. 먼저 찾아보고 넣으면 동시에 가입할 때 둘 다 없다고 본다. 미리 만드는 계정은 동의한 약관이 없어 {@code
     * termsVersion}이 비어 있다.
     */
    @Transactional
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    INSERT INTO members
                        (email, password_hash, nickname, role, created_at, terms_version, terms_agreed_at)
                    VALUES (:email, :passwordHash, :nickname, :role, :now, :termsVersion,
                        CASE WHEN CAST(:termsVersion AS VARCHAR) IS NOT NULL
                            THEN CAST(:now AS TIMESTAMPTZ) END)
                    ON CONFLICT DO NOTHING
                    """)
    int insertIfNew(
            String email,
            String passwordHash,
            String nickname,
            String role,
            @Nullable String termsVersion,
            Instant now);

    @Query(nativeQuery = true, value = "SELECT nickname FROM members WHERE id = :id")
    Optional<String> findNickname(long id);

    /** 탈퇴하는 중이면 끝날 때까지 기다렸다가 본다. 주문이나 비밀번호 바꾸기는 기다리지 않는 가장 약한 잠금이다. */
    @Query(
            nativeQuery = true,
            value = "SELECT password_hash FROM members WHERE id = :id FOR KEY SHARE")
    Optional<String> findPasswordHash(long id);

    /** 다른 회원이 쓰는 닉네임이면 DB가 막아 예외가 난다. 탈퇴한 회원이면 고치지 않고 0을 준다. */
    @Transactional
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    "UPDATE members SET nickname = :nickname WHERE id = :id AND withdrawn_at IS NULL")
    int changeNickname(long id, String nickname);

    /** 확인한 비밀번호가 그사이 바뀌었으면 고치지 않고 0을 준다. */
    @Transactional
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    UPDATE members SET password_hash = :newHash
                    WHERE id = :id AND password_hash = :checkedHash
                    """)
    int changePassword(long id, String checkedHash, String newHash);
}
