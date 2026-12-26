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

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String email;

    private String passwordHash;

    private String nickname;

    @Enumerated(EnumType.STRING)
    private Role role;

    private Instant createdAt;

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
