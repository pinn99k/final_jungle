package com.tcomuse.auth;

import java.security.Principal;

/** 요청과 웹소켓 연결에 붙여 두는 이름표. */
record MemberPrincipal(CurrentMember member) implements Principal {

    /** 웹소켓이 한 사람에게만 보낼 때 이 이름으로 찾는다. 바뀔 수 있는 이메일 대신 회원 번호를 쓴다. */
    @Override
    public String getName() {
        return Long.toString(member.id());
    }
}
