package com.tcomuse.auth;

import java.util.List;
import org.springframework.lang.Nullable;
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
    // 임시 계정(#485)은 비어 있다.
    private final String email;
    private final String nickname;
    private final Role role;

    // 로그인하는 동안에만 쓴다. 세션에는 저장하지 않는다.
    private final transient String checkedHash;

    LoginMember(long id, @Nullable String email, String passwordHash, String nickname, Role role) {
        super(
                String.valueOf(id),
                passwordHash,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        this.id = id;
        this.email = email;
        this.nickname = nickname;
        this.role = role;
        this.checkedHash = passwordHash;
    }

    CurrentMember toCurrentMember() {
        return new CurrentMember(id, email, role);
    }

    /** 로그인할 때 견준 비밀번호의 해시. 부모의 것은 Spring Security가 견준 뒤에 지운다. 세션에서 꺼낸 회원에게는 없다. */
    String getCheckedHash() {
        return checkedHash;
    }

    /** 로그인한 때의 닉네임. 그 뒤에 바꿨을 수 있다. */
    String getNickname() {
        return nickname;
    }
}
