package com.tcomuse.auth;

import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

/**
 * 로그인한 회원. Redis 세션에 직렬화되어 저장된다.
 *
 * <p>Spring Security의 사용자 이름({@code getUsername()}, {@code Principal.getName()})은 이메일이 아니라 회원 ID다.
 * 이메일이 바뀌어도 그대로다. 웹소켓이 한 사람에게만 보낼 때와, 회원의 세션을 찾아 지울 때 이 이름을 쓴다.
 */
class LoginMember extends User {

    private static final long serialVersionUID = 1L;

    private final long id;
    private final String email;
    private final String nickname;
    private final Role role;

    LoginMember(long id, String email, String passwordHash, String nickname, Role role) {
        super(
                String.valueOf(id),
                passwordHash,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        this.id = id;
        this.email = email;
        this.nickname = nickname;
        this.role = role;
    }

    CurrentMember toCurrentMember() {
        return new CurrentMember(id, email, role);
    }

    /** 로그인한 때의 닉네임. 그 뒤에 바꿨을 수 있다. */
    String getNickname() {
        return nickname;
    }
}
