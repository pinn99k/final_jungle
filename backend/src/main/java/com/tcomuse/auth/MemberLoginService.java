package com.tcomuse.auth;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** 로그인할 때 Spring Security가 호출한다. 비밀번호 비교는 Spring Security가 한다. */
@Service
class MemberLoginService implements UserDetailsService {

    private final MemberRepository members;

    MemberLoginService(MemberRepository members) {
        this.members = members;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return members.findByEmail(Member.normalizeEmail(email))
                .map(Member::toLoginMember)
                .orElseThrow(() -> new UsernameNotFoundException("없는 계정"));
    }

    /** 로그인할 때 견준 비밀번호가 아직 그 회원의 것인지. */
    boolean isPasswordCurrent(LoginMember member) {
        return members.findPasswordHash(member.toCurrentMember().id())
                .filter(hash -> hash.equals(member.getCheckedHash()))
                .isPresent();
    }
}
