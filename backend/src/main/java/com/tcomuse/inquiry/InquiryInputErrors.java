package com.tcomuse.inquiry;

import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 형식이 틀린 요청의 예외 메시지에는 비공개 글이 섞여 있을 수 있다. */
@RestControllerAdvice(basePackageClasses = InquiryController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class InquiryInputErrors {
    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiResponse<Void> invalid() {
        return ApiResponse.error(ErrorCode.VALIDATION_ERROR.name(), "문의 입력 형식을 확인해 주세요.");
    }
}
