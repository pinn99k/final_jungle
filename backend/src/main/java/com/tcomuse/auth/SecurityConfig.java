package com.tcomuse.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/** 세션 쿠키 인증 (docs/adr.md #95). 기본은 모두 거부하고, 새 API는 여기에 허용 규칙을 추가해야 열린다. */
@Configuration
@EnableConfigurationProperties(TestAccountProperties.class)
public class SecurityConfig {

    private static final String INTERNAL_SPEECH = "/internal/speech/*";
    private static final String WRONG_LOGIN = "이메일 또는 비밀번호가 맞지 않습니다.";

    private final ObjectMapper objectMapper;

    SecurityConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // 로그인할 때만 회원을 읽는다. 컨트롤러만 띄우는 시험에는 회원 서비스가 없어 그때 꺼낸다.
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, ObjectProvider<MemberLoginService> logins) throws Exception {
        http.authorizeHttpRequests(requests ->
                requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        // 배포 상태 확인이 로그인 없이 호출한다.
                        .requestMatchers(EndpointRequest.to("health", "info"))
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/health")
                        .permitAll()
                        // 로그인하지 않은 시청자도 연결한다. 들을 수 있는 주소는 StompAccessInterceptor가 가린다.
                        .requestMatchers(HttpMethod.GET, "/ws")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/broadcasts/{id}/entries",
                                "/api/broadcasts/{id}/clicks")
                        .permitAll()
                        // 아래의 {id}가 mine, hosts, choices도 받으므로 먼저 적는다.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/broadcasts/mine",
                                "/api/broadcasts/comparison",
                                "/api/broadcasts/{id}/live-metrics",
                                "/api/broadcasts/{id}/review",
                                "/api/broadcasts/{id}/speech-listening",
                                "/api/broadcasts/{id}/speech-warnings")
                        .hasAnyRole(Role.SHOWHOST.name(), Role.COMPANY.name())
                        .requestMatchers(HttpMethod.GET, "/api/broadcasts/{id}/report")
                        .hasAnyRole(Role.COMPANY.name(), Role.SHOWHOST.name(), Role.ADMIN.name())
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/broadcasts/hosts",
                                "/api/products/mine",
                                "/api/products/mine/submissions",
                                "/api/products/mine/{id}",
                                "/api/products/choices",
                                "/api/products/form",
                                "/api/products/popular-tags")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/broadcasts",
                                "/api/broadcasts/{id}/review",
                                "/api/products",
                                "/api/products/model-preview",
                                "/api/products/mine/holds/{actionId}/appeal",
                                "/api/products/presenter-voice",
                                "/api/products/tag-suggestions")
                        .hasRole(Role.COMPANY.name())
                        // 자기가 올린 상품인지는 서비스가 확인한다.
                        .requestMatchers(HttpMethod.PUT, "/api/products/{id}/model")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.PATCH, "/api/products/mine/{id}")
                        .hasRole(Role.COMPANY.name())
                        // 그 방송을 맡긴 기업인지는 서비스가 확인한다.
                        .requestMatchers(HttpMethod.GET, "/api/ai-broadcasts/{id}")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/ai-broadcasts",
                                "/api/ai-broadcasts/{id}/answers",
                                "/api/ai-broadcasts/{id}/stories/{storyId}",
                                "/api/ai-broadcasts/{id}/retry",
                                "/api/ai-broadcasts/{id}/approval",
                                "/api/ai-broadcasts/{id}/test-events")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.DELETE, "/api/ai-broadcasts/{id}")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.GET, "/api/showhosts/me")
                        .hasRole(Role.SHOWHOST.name())
                        .requestMatchers(HttpMethod.PUT, "/api/showhosts/me")
                        .hasRole(Role.SHOWHOST.name())
                        .requestMatchers(HttpMethod.GET, "/api/showhosts", "/api/showhosts/{id}")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.GET, "/api/recruitments")
                        .hasRole(Role.SHOWHOST.name())
                        // 아래의 {id}가 mine과 applied도 받으므로 먼저 적는다.
                        .requestMatchers(HttpMethod.GET, "/api/recruitments/mine")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.GET, "/api/recruitments/applied")
                        .hasRole(Role.SHOWHOST.name())
                        .requestMatchers(HttpMethod.GET, "/api/recruitments/{id}/applications")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.POST, "/api/recruitments/{id}/applications")
                        .hasRole(Role.SHOWHOST.name())
                        // 그 글을 올린 기업인지는 서비스가 확인한다.
                        .requestMatchers(HttpMethod.GET, "/api/recruitments/{id}")
                        .hasAnyRole(Role.SHOWHOST.name(), Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/recruitments",
                                "/api/recruitments/{id}/close")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.DELETE, "/api/broadcasts/{id}/replay")
                        .hasAnyRole(Role.ADMIN.name(), Role.SHOWHOST.name(), Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/broadcasts/{id}/timeline/settings",
                                "/api/broadcasts/{id}/timeline/marks")
                        .hasAnyRole(Role.SHOWHOST.name(), Role.COMPANY.name())
                        // 기업이 직접 진행하는 방송도 있다. 그 방송을 맡은 사람인지는 서비스가 확인한다.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/broadcasts/{id}/current-product",
                                "/api/broadcasts/{id}/timeline/settings",
                                "/api/broadcasts/{id}/timeline/marks",
                                "/api/broadcasts/{id}/timeline/marks/remove",
                                "/api/broadcasts/{id}/current-product/end",
                                "/api/broadcasts/{id}/notice")
                        .hasAnyRole(Role.SHOWHOST.name(), Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/broadcasts",
                                "/api/profiles/{id}",
                                "/api/broadcasts/replays",
                                "/api/broadcasts/{id}",
                                "/api/broadcasts/{id}/share",
                                "/api/broadcasts/{id}/chats",
                                "/api/broadcasts/{id}/like",
                                "/api/broadcasts/{id}/timeline",
                                "/api/broadcasts/{id}/host-sounds/{key}",
                                "/api/broadcasts/{id}/scenes/{productId}",
                                "/api/broadcasts/{id}/scenes/full/playlist.m3u8",
                                "/api/broadcasts/{id}/scenes/{productId}/playlist.m3u8",
                                "/api/products",
                                "/api/product-qa",
                                "/api/products/kinds",
                                "/api/products/{id}",
                                "/api/products/images/{id}",
                                "/api/search")
                        .permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/broadcasts/{id}/share")
                        .permitAll()
                        // 찾은 결과에서 무엇을 골랐는지 남긴다. 로그인하지 않고 찾은 사람도 보낸다.
                        .requestMatchers(HttpMethod.POST, "/api/search/{id}/choice")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/broadcasts/{id}/ingest",
                                "/api/broadcasts/{id}/start",
                                "/api/broadcasts/{id}/speech-ticket",
                                "/api/broadcasts/{id}/speech-warnings/release",
                                "/api/broadcasts/{id}/end")
                        // 직접 켜는 기업도 있다. 그 방송의 진행자인지는 서비스가 확인한다.
                        .hasAnyRole(Role.SHOWHOST.name(), Role.COMPANY.name())
                        .requestMatchers(HttpMethod.POST, "/api/products/{id}/questions")
                        .authenticated()
                        // 좋아요는 역할을 가리지 않는다. 읽기는 위에서 누구에게나 열었다.
                        .requestMatchers(HttpMethod.PUT, "/api/broadcasts/{id}/like")
                        .authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/broadcasts/{id}/like")
                        .authenticated()
                        .requestMatchers(
                                HttpMethod.GET, "/api/seller/orders", "/api/seller/orders/{id}")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/seller/orders/{id}/prepare",
                                "/api/seller/orders/{id}/shipment")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.GET, "/api/seller/order-inquiries")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.GET, "/api/orders/{id}/inquiries/{companyId}")
                        .hasAnyRole(Role.BUYER.name(), Role.COMPANY.name())
                        .requestMatchers(HttpMethod.POST, "/api/orders/{id}/inquiries/{companyId}")
                        .hasAnyRole(Role.BUYER.name(), Role.COMPANY.name())
                        .requestMatchers(HttpMethod.POST, "/api/orders")
                        .hasRole(Role.BUYER.name())
                        // AI 엔진이 부른다. 로그인 대신 요청에 든 표를 서비스가 확인한다.
                        .requestMatchers(HttpMethod.POST, INTERNAL_SPEECH)
                        .permitAll()
                        // 자기 주문인지는 서비스가 확인한다.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/orders/{id}/cancel",
                                "/api/payments/{id}/confirm",
                                "/api/payments/{id}/abandon")
                        .hasRole(Role.BUYER.name())
                        .requestMatchers(HttpMethod.GET, "/api/orders", "/api/orders/{id}")
                        .hasRole(Role.BUYER.name())
                        .requestMatchers("/api/cart", "/api/cart/{optionId}")
                        .hasRole(Role.BUYER.name())
                        // 자기 배송지인지는 서비스가 확인한다.
                        .requestMatchers(
                                "/api/addresses",
                                "/api/addresses/{id}",
                                "/api/addresses/{id}/default")
                        .hasRole(Role.BUYER.name())
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/products/{id}/inquiries",
                                "/api/products/{id}/qas")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/products/{id}/inquiries")
                        .hasRole(Role.BUYER.name())
                        .requestMatchers(HttpMethod.GET, "/api/inquiries", "/api/inquiries/{id}")
                        .hasRole(Role.BUYER.name())
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/seller/inquiries",
                                "/api/seller/inquiries/voice")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/seller/inquiries/answers",
                                "/api/seller/inquiries/{id}/voice",
                                "/api/seller/inquiries/{id}/qa")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.PUT, "/api/seller/products/{productId}/qas/{id}")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(
                                HttpMethod.DELETE, "/api/seller/products/{productId}/qas/{id}")
                        .hasRole(Role.COMPANY.name())
                        .requestMatchers(HttpMethod.GET, "/api/wishes", "/api/wishes/ids")
                        .hasRole(Role.BUYER.name())
                        .requestMatchers(HttpMethod.PUT, "/api/wishes/{productId}")
                        .hasRole(Role.BUYER.name())
                        .requestMatchers(HttpMethod.DELETE, "/api/wishes/{productId}")
                        .hasRole(Role.BUYER.name())
                        // 알림은 역할을 가리지 않는다. 자기 알림만 읽는지는 서비스가 확인한다.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/notifications",
                                "/api/notifications/unread-count")
                        .authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/notifications/read")
                        .authenticated()
                        // 시연 자료를 읽는 주소. 배포 서버에는 컨트롤러가 없어 404다.
                        .requestMatchers(HttpMethod.GET, "/api/dev/demo")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/signup", "/api/auth/guest")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me")
                        .authenticated()
                        .requestMatchers(
                                HttpMethod.PUT, "/api/auth/me/nickname", "/api/auth/me/password")
                        .hasRole(Role.BUYER.name())
                        // 스스로 가입한 소비자만 탈퇴한다. 미리 만든 계정은 서비스가 거절한다.
                        .requestMatchers(HttpMethod.POST, "/api/auth/me/withdrawal")
                        .hasRole(Role.BUYER.name())
                        // 가입할 때 묻는 정보라 소비자에게만 있다.
                        .requestMatchers("/api/auth/me/optional-info")
                        .hasRole(Role.BUYER.name())
                        // 운영자 API는 이 주소 아래에 만든다.
                        .requestMatchers("/api/admin/**")
                        .hasRole(Role.ADMIN.name())
                        .anyRequest()
                        .denyAll());
        http.csrf(csrf ->
                // 쿠키로 알아보는 주소가 아니라서 남이 대신 보내게 할 수 없다.
                csrf.ignoringRequestMatchers(INTERNAL_SPEECH)
                        .csrfTokenRepository(csrfTokenRepository())
                        .csrfTokenRequestHandler(csrfTokenRequestHandler()));
        // 거부된 비로그인 요청마다 Redis에 세션이 생기지 않게 한다.
        http.requestCache(AbstractHttpConfigurer::disable);
        http.formLogin(login ->
                login.loginProcessingUrl("/api/auth/login")
                        .usernameParameter("email")
                        .successHandler((request, response, auth) ->
                                finishLogin(request, response, auth, logins.getObject()))
                        .failureHandler((request, response, e) -> writeLoginFailure(response, e)));
        http.logout(logout ->
                logout.logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, auth) ->
                                write(response, HttpStatus.OK, ApiResponse.ok())));
        http.exceptionHandling(errors ->
                errors.authenticationEntryPoint((request, response, e) ->
                                writeError(response, ErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, e) ->
                                writeError(response, ErrorCode.FORBIDDEN)));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 비밀번호를 견주지 않고 이 요청의 브라우저를 로그인시킨다(임시 계정, #485). 일반 로그인이 하는 일과 같다. 세션 고정 공격을 막으려고 세션 번호를 바꾸고,
     * CSRF 토큰도 새로 만든다. 화면은 로그인하면 토큰이 바뀌는 것으로 탭 사이의 계정 바뀜을 알아챈다.
     */
    static void logIn(
            LoginMember member, HttpServletRequest request, HttpServletResponse response) {
        member.eraseCredentials();
        var auth =
                UsernamePasswordAuthenticationToken.authenticated(
                        member, null, member.getAuthorities());
        new ChangeSessionIdAuthenticationStrategy().onAuthentication(auth, request, response);
        var csrf = new CsrfAuthenticationStrategy(csrfTokenRepository());
        csrf.setRequestHandler(csrfTokenRequestHandler());
        csrf.onAuthentication(auth, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
    }

    // 프론트가 XSRF-TOKEN 쿠키를 읽어 X-XSRF-TOKEN 헤더로 돌려보낸다.
    private static CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.secure(true).sameSite("Lax"));
        return repository;
    }

    // 이름을 null로 두면 토큰을 미루지 않고 바로 만들어, 첫 조회 응답부터 쿠키가 내려간다.
    private static CsrfTokenRequestAttributeHandler csrfTokenRequestHandler() {
        CsrfTokenRequestAttributeHandler handler = new CsrfTokenRequestAttributeHandler();
        handler.setCsrfRequestAttributeName(null);
        return handler;
    }

    /**
     * 비밀번호를 견준 뒤에 다른 기기에서 바꿨거나 탈퇴했으면 로그인을 받지 않는다. 비밀번호를 바꾸면 그때 있는 세션을 지우는데(AccountService), 그 뒤에 생긴
     * 이 세션은 지우지 못한다. 세션이 Redis에 먼저 있어야 빈틈이 없어, application.yml에서 바로 저장하게 했다.
     */
    private void finishLogin(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication auth,
            MemberLoginService logins)
            throws IOException {
        LoginMember member = (LoginMember) auth.getPrincipal();
        boolean isCurrent = false;
        try {
            isCurrent = logins.isPasswordCurrent(member);
        } finally {
            // 확인하지 못했을 때도 남기지 않는다.
            if (!isCurrent) {
                request.getSession().invalidate();
            }
        }
        if (!isCurrent) {
            writeError(response, ErrorCode.UNAUTHORIZED, WRONG_LOGIN);
            return;
        }
        // 비밀번호로는 임시 계정에 들어올 수 없어 사라지는 때가 없다.
        var me = MeController.MeResponse.of(member.toCurrentMember(), member.getNickname(), null);
        write(response, HttpStatus.OK, ApiResponse.ok(me));
    }

    private void writeLoginFailure(HttpServletResponse response, AuthenticationException e)
            throws IOException {
        // DB 장애를 비밀번호 오류로 안내하지 않는다. 원인 로그는 Spring Security가 남긴다.
        if (e instanceof AuthenticationServiceException) {
            writeError(response, ErrorCode.INTERNAL_ERROR);
            return;
        }
        if (e instanceof LimitedLoginProvider.TooManyLogins) {
            writeError(response, ErrorCode.TOO_MANY_ATTEMPTS, e.getMessage());
            return;
        }
        writeError(response, ErrorCode.UNAUTHORIZED, WRONG_LOGIN);
    }

    private void writeError(HttpServletResponse response, ErrorCode code) throws IOException {
        writeError(response, code, code.defaultMessage());
    }

    private void writeError(HttpServletResponse response, ErrorCode code, String message)
            throws IOException {
        write(response, code.status(), ApiResponse.error(code.name(), message));
    }

    private void write(HttpServletResponse response, HttpStatus status, ApiResponse<?> body)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), body);
    }
}
