package com.tcomuse.product;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import com.tcomuse.product.ProductFacts.Fact;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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

    record Answer(List<Fact> facts) {}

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
