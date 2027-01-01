package com.tcomuse.address;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tcomuse.auth.Role;
import com.tcomuse.auth.SecurityConfig;
import com.tcomuse.auth.TestLogins;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 권한, 받는 값, 로그에 남는 것은 DB 없이 본다. 저장하는 규칙은 AddressTest가 본다. */
@WebMvcTest(AddressController.class)
@Import({SecurityConfig.class, TestLogins.Resolver.class})
@ExtendWith(OutputCaptureExtension.class)
class AddressWebTest {

    private static final String GOOD =
            """
            {"recipient":" 가짜이름 ","phone":"01000000000","zonecode":"00000",
             "address":"시험시 가짜로 1","detail":"","isDefault":true}
            """;

    @Autowired private MockMvc mockMvc;

    @MockitoBean private AddressService service;

    @Test
    @DisplayName("T-459-1 적은 것의 앞뒤 빈칸을 버리고 받으며, 기본 배송지는 isDefault로 답한다")
    void shapes() throws Exception {
        var saved = new AddressResponse(3, "가짜이름", "01000000000", "00000", "주소", "", true, 1);
        when(service.add(anyLong(), any())).thenReturn(saved);
        when(service.findMine(7)).thenReturn(List.of(saved));

        mockMvc.perform(send(post("/api/addresses"), Role.BUYER, GOOD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.isDefault").value(true));
        mockMvc.perform(send(get("/api/addresses"), Role.BUYER, ""))
                .andExpect(jsonPath("$.data[0].isDefault").value(true))
                .andExpect(jsonPath("$.data[0].version").value(1));

        var request = ArgumentCaptor.forClass(AddressRequest.Add.class);
        verify(service).add(anyLong(), request.capture());
        assertThat(request.getValue().recipient()).isEqualTo("가짜이름");
        assertThat(request.getValue().isDefault()).isTrue();
    }

    @Test
    @DisplayName("T-459-8 배송지는 로그인한 소비자만 읽고 바꾼다")
    void onlyBuyers() throws Exception {
        for (Role role : List.of(Role.SHOWHOST, Role.COMPANY, Role.ADMIN)) {
            mockMvc.perform(send(get("/api/addresses"), role, ""))
                    .andExpect(status().isForbidden());
            mockMvc.perform(send(post("/api/addresses"), role, GOOD))
                    .andExpect(status().isForbidden());
            mockMvc.perform(send(put("/api/addresses/1/default"), role, ""))
                    .andExpect(status().isForbidden());
            mockMvc.perform(send(delete("/api/addresses/1?version=1"), role, ""))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/addresses")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
        mockMvc.perform(send(delete("/api/addresses/1?version=1"), Role.BUYER, ""))
                .andExpect(status().isOk());
        verify(service).remove(anyLong(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("T-459-2 모양이 틀린 값과 읽지 못하는 JSON은 400이고, 적은 이름, 전화번호, 주소가 로그에 남지 않는다")
    void neverLogsWhatWasWritten(CapturedOutput output) throws Exception {
        String secret = "비밀이름";
        List<String> bodies =
                List.of(
                        // 따옴표를 빠뜨린 JSON. 읽다가 난 예외의 문구에 글자가 들어간다.
                        "{\"recipient\": " + secret + "}",
                        "{\"recipient\": \"" + secret + "\", \"isDefault\": \"" + secret + "\"}",
                        "[\"" + secret + "\"]",
                        GOOD.replace("가짜이름", secret).replace("01000000000", "010-9999-8888"),
                        GOOD.replace("가짜이름", secret).replace("00000\",", "0000\","),
                        GOOD.replace("가짜이름", secret.repeat(8)),
                        GOOD.replace("가짜이름", secret + "\\u0000"),
                        GOOD.replace("가짜이름", "   "),
                        GOOD.replace("시험시 가짜로 1", secret.repeat(60)));
        for (String body : bodies) {
            mockMvc.perform(send(post("/api/addresses"), Role.BUYER, body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
            mockMvc.perform(send(put("/api/addresses/1"), Role.BUYER, body))
                    .andExpect(status().isBadRequest());
        }

        verifyNoInteractions(service);
        assertThat(output.getAll()).doesNotContain(secret).doesNotContain("9999-8888");
    }

    private static MockHttpServletRequestBuilder send(
            MockHttpServletRequestBuilder request, Role role, String body) {
        var session = new MockHttpSession();
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(TestLogins.of(7, role)));
        return request.session(session)
                .cookie(new Cookie("XSRF-TOKEN", "token"))
                .header("X-XSRF-TOKEN", "token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
