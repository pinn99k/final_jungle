package com.tcomuse.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = OptionalMemberTest.TestController.class)
// 컨트롤러가 받는 값만 확인하므로 로그인 필터는 끈다.
@AutoConfigureMockMvc(addFilters = false)
@Import({OptionalMemberTest.TestController.class, CurrentMemberConfig.class})
class OptionalMemberTest {

    @Autowired private MockMvc mockMvc;

    @RestController
    static class TestController {

        @GetMapping("/test/who")
        String who(Optional<CurrentMember> member) {
            return member.map(CurrentMember::email).orElse("손님");
        }
    }

    @Test
    @DisplayName("T-02 로그인이 꼭 필요하지 않은 주소는 손님도 받는다")
    void acceptsVisitor() throws Exception {
        var member = new LoginMember(8, "a@b.test", "hash", "지민", Role.BUYER);
        var jimin =
                UsernamePasswordAuthenticationToken.authenticated(
                        member, null, member.getAuthorities());

        mockMvc.perform(get("/test/who")).andExpect(content().string("손님"));
        mockMvc.perform(get("/test/who").principal(jimin)).andExpect(content().string("a@b.test"));
    }
}
