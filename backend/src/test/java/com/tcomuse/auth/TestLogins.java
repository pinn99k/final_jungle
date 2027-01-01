package com.tcomuse.auth;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

/** 서버와 DB를 켜지 않는 시험이 로그인한 사람을 만든다. */
public final class TestLogins {

    private TestLogins() {}

    /** 컨트롤러만 띄우는 시험이 {@link CurrentMember}를 받을 수 있게 한다. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import(CurrentMemberConfig.class)
    public static class Resolver {}

    public static Authentication of(long id, Role role) {
        var member = new LoginMember(id, "test@tcomuse.test", "hash", "시험", role);
        return UsernamePasswordAuthenticationToken.authenticated(
                member, null, member.getAuthorities());
    }
}
