package com.tcomuse.global.auth;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletRequest;

/** 헤더를 그대로 믿는 임시 사용자가 운영에 켜지지 않는지 확인한다. */
class CurrentMemberProfileTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withBean(HttpServletRequest.class, MockHttpServletRequest::new)
                    .withUserConfiguration(LocalCurrentMember.class, NoLoginCurrentMember.class);

    @Test
    void trustsHeaderOnlyInLocal() {
        runner.withPropertyValues("spring.profiles.active=local")
                .run(context ->
                        assertThat(context.getBean(CurrentMember.class))
                                .isInstanceOf(LocalCurrentMember.class));
        runner.withPropertyValues("spring.profiles.active=prod")
                .run(context ->
                        assertThat(context.getBean(CurrentMember.class))
                                .isInstanceOf(NoLoginCurrentMember.class));
    }
}
