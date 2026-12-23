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
}
