package com.tcomuse.auth;

import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

/**
 * 로그인한 회원. Redis 세션에 직렬화되어 저장된다.
 *
 * <p>Spring Security의 사용자 이름({@code getUsername()}, {@code Principal.getName()})은 이메일이 아니라 회원 ID다.
 * 개인 알림을 이 이름으로 배달하고(#99), 회원의 세션을 찾아 지울 때도 이 이름을 쓴다.
 */
public class LoginMember extends User {

    private static final long serialVersionUID = 1L;

    private final long id;
    private final String email;
    private final String nickname;
    private final Role role;

    public LoginMember(long id, String email, String passwordHash, String nickname, Role role) {
        super(
                String.valueOf(id),
                passwordHash,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        this.id = id;
        this.email = email;
        this.nickname = nickname;
        this.role = role;
    }

    public long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getNickname() {
        return nickname;
    }

    public Role getRole() {
        return role;
    }
}
