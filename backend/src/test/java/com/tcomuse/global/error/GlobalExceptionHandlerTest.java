package com.tcomuse.global.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.TestController.class)
// 예외 응답만 확인하므로 로그인 필터는 끈다. 로그인 규칙은 AuthIntegrationTest에서 확인한다.
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandlerTest.TestController.class, GlobalExceptionHandler.class})
class GlobalExceptionHandlerTest {

    @Autowired private MockMvc mockMvc;

    @RestController
    static class TestController {

        @GetMapping("/test/ok")
        ApiResponse<SamplePayload> ok() {
            return ApiResponse.ok(new SamplePayload("hello"));
        }

        @PostMapping("/test/validate")
        ApiResponse<SamplePayload> validate(@Valid @RequestBody SampleRequest request) {
            return ApiResponse.ok(new SamplePayload(request.title()));
        }

        @GetMapping("/test/not-found")
        ApiResponse<Void> notFound() {
            throw new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
        }

        @GetMapping("/test/invalid-state")
        ApiResponse<Void> invalidState() {
            throw new BusinessException(ErrorCode.INVALID_STATE, "이미 종료된 방송입니다.");
        }

        @GetMapping("/test/retry-later")
        ApiResponse<Void> retryLater() {
            throw new BusinessException(ErrorCode.RETRY_LATER);
        }

        @GetMapping("/test/page")
        ApiResponse<Integer> page(@RequestParam @Min(1) int size) {
            return ApiResponse.ok(size);
        }

        @GetMapping("/test/boom")
        ApiResponse<Void> boom() {
            throw new IllegalStateException("sensitive internal db detail");
        }
    }

    record SampleRequest(@NotBlank(message = "제목은 필수입니다.") String title) {}

    record SamplePayload(String value) {}

    @Test
    void returnsCommonSuccessEnvelope() throws Exception {
        mockMvc.perform(get("/test/ok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.value").value("hello"))
                .andExpect(jsonPath("$.error").isEmpty());
    }

    @Test
    void returns400ValidationErrorOnInvalidInput() throws Exception {
        mockMvc.perform(
                        post("/test/validate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.message").value("제목은 필수입니다."));
    }

    @Test
    void returns400ValidationErrorOnMalformedJson() throws Exception {
        mockMvc.perform(
                        post("/test/validate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void returns404NotFoundOnBusinessException() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value("방송을 찾을 수 없습니다."));
    }

    @Test
    void returns409InvalidStateOnBusinessException() throws Exception {
        mockMvc.perform(get("/test/invalid-state"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE"))
                .andExpect(jsonPath("$.error.message").value("이미 종료된 방송입니다."));
    }

    @Test
    void returns503RetryLaterOnBusinessException() throws Exception {
        mockMvc.perform(get("/test/retry-later"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("RETRY_LATER"));
    }

    @Test
    void returns404NotFoundOnUnknownPath() throws Exception {
        mockMvc.perform(get("/test/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value(ErrorCode.NOT_FOUND.defaultMessage()));
    }

    @Test
    void returns400ValidationErrorOnInvalidRequestParam() throws Exception {
        mockMvc.perform(get("/test/page").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void returns405OnUnsupportedMethod() throws Exception {
        mockMvc.perform(post("/test/ok"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void returns500InternalErrorWithoutLeakingInternalDetails() throws Exception {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andExpect(
                        jsonPath("$.error.message")
                                .value(ErrorCode.INTERNAL_ERROR.defaultMessage()));
    }
}
