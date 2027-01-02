package com.tcomuse.auth;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;

@Entity
@Table(name = "members")
class Member {

    // BCrypt 형식이 아니라 어떤 비밀번호와도 맞지 않는 잠금 표시.
    static final String LOCKED_PASSWORD = "!";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String email;

    private String passwordHash;

    private String nickname;

    @Enumerated(EnumType.STRING)
    private Role role;

    private Instant createdAt;

    /** 임시 계정(#485)이 사라지는 때. 보통 회원은 비어 있다. */
    private Instant expiresAt;

    protected Member() {}

    Member(String email, String passwordHash, String nickname, Role role, Instant now) {
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.nickname = nickname;
        this.role = role;
        this.createdAt = now;
    }

    static String normalizeEmail(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    Long getId() {
        return id;
    }

    boolean hasProfile(String nickname, Role role) {
        return this.role == role && this.nickname.equals(nickname);
    }

    boolean isGuest() {
        return expiresAt != null;
    }

    boolean isPasswordLocked() {
        return LOCKED_PASSWORD.equals(passwordHash);
    }

    void lockPassword() {
        this.passwordHash = LOCKED_PASSWORD;
    }

    void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    LoginMember toLoginMember() {
        return new LoginMember(id, email, passwordHash, nickname, role);
    }

    String getPasswordHash() {
        return passwordHash;
    }
}
