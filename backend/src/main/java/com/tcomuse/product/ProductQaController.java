package com.tcomuse.product;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import com.tcomuse.product.ProductQaService.AnswerFact;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class ProductQaController {
    private final ProductQaService service;

    ProductQaController(ProductQaService service) {
        this.service = service;
    }

    record Question(
            @NotBlank(message = "상품에 대해 궁금한 점을 적어 주세요.")
                    @Size(max = 200, message = "질문은 200자까지 쓸 수 있어요.")
                    String question) {
        @Override
        public String toString() {
            return "Question[비공개]";
        }
    }

    record Answer(List<AnswerFact> facts) {}

    // JSON을 읽지 못한 예외 메시지에 질문 일부가 들어갈 수 있어 원문 없이 응답한다.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiResponse<Void> invalidQuestion() {
        return ApiResponse.error(ErrorCode.VALIDATION_ERROR.name(), "질문을 글로 적어 주세요.");
    }

    @GetMapping("/product-qa")
    ApiResponse<Boolean> available() {
        return ApiResponse.ok(service.enabled());
    }

    @PostMapping("/products/{id}/questions")
    ApiResponse<Answer> ask(
            @PathVariable long id, @Valid @RequestBody Question input, CurrentMember me) {
        return ApiResponse.ok(new Answer(service.ask(me.id(), id, input.question())));
    }
}
