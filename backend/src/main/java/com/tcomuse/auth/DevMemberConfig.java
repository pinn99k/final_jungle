package com.tcomuse.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.Principal;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

/**
 * 로그인이 만들어질 때까지만 쓰는 임시 선택. 화면에서 고른 회원 번호를 쿠키로 받아 그 사람으로 본다.
 *
 * <p>비밀번호를 묻지 않으므로 내 컴퓨터({@code local})에서만 켠다. 배포 서버에는 이 설정이 없어 누구도 로그인한 사람이 되지 못한다. 로그인을 만들면 이 파일을
 * 지운다.
 */
@Configuration
@Profile("local")
class DevMemberConfig {

    static final String COOKIE = "DEV_MEMBER";

    @Bean
    OncePerRequestFilter devMemberFilter(JdbcClient jdbc) {
        return new DevMemberFilter(jdbc);
    }

    private static class DevMemberFilter extends OncePerRequestFilter {

        private final JdbcClient jdbc;

        DevMemberFilter(JdbcClient jdbc) {
            this.jdbc = jdbc;
        }

        @Override
        protected void doFilterInternal(
                HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            Optional<CurrentMember> member = chosen(request);
            chain.doFilter(
                    member.isEmpty() ? request : new ChosenRequest(request, member.get()),
                    response);
        }

        private Optional<CurrentMember> chosen(HttpServletRequest request) {
            var cookie = WebUtils.getCookie(request, COOKIE);
            if (cookie == null || !cookie.getValue().matches("\\d{1,18}")) {
                return Optional.empty();
            }
            return jdbc.sql("SELECT id, email, nickname, role FROM members WHERE id = :id")
                    .param("id", Long.parseLong(cookie.getValue()))
                    .query(CurrentMember.class)
                    .optional();
        }
    }

    private static class ChosenRequest extends HttpServletRequestWrapper {

        private final MemberPrincipal principal;

        ChosenRequest(HttpServletRequest request, CurrentMember member) {
            super(request);
            this.principal = new MemberPrincipal(member);
        }

        @Override
        public Principal getUserPrincipal() {
            return principal;
        }
    }
}
