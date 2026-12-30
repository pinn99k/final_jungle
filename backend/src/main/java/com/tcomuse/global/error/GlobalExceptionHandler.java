package com.tcomuse.global.error;

import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex) {
        ErrorCode errorCode = ex.errorCode();
        // 누름은 한 번에 수천 개가 거절될 수 있어 BroadcastClickBuffer가 수를 모아 남긴다.
        if (errorCode != ErrorCode.CLICK_UNAVAILABLE) {
            log.warn("Business exception: code={}, message={}", errorCode.name(), ex.getMessage());
        }
        return ResponseEntity.status(errorCode.status())
                .body(ApiResponse.error(errorCode.name(), ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationException(
            MethodArgumentNotValidException ex) {
        String message =
                ex.getBindingResult().getFieldErrors().stream()
                        // 숫자 칸에 글자를 보낸 것. 이때의 글은 스프링이 쓴 영어라 자바 타입 이름이 들어 있다.
                        .filter(error -> !error.isBindingFailure())
                        .findFirst()
                        .map(FieldError::getDefaultMessage)
                        .orElse(ErrorCode.VALIDATION_ERROR.defaultMessage());
        log.warn("Validation exception: {}", message);
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.status())
                .body(ApiResponse.error(ErrorCode.VALIDATION_ERROR.name(), message));
    }

    @ExceptionHandler({
        ConstraintViolationException.class,
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class,
        MissingRequestHeaderException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception ex) {
        log.warn("Bad request: {}", ex.getMessage());
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.status())
                .body(
                        ApiResponse.error(
                                ErrorCode.VALIDATION_ERROR.name(),
                                ErrorCode.VALIDATION_ERROR.defaultMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleTooLarge(MaxUploadSizeExceededException ex) {
        log.warn("Upload too large: {}", ex.getMessage());
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.status())
                .body(ApiResponse.error(ErrorCode.VALIDATION_ERROR.name(), "파일이 너무 큽니다."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoResourceFoundException ex) {
        log.warn("Resource not found: {}", ex.getResourcePath());
        return ResponseEntity.status(ErrorCode.NOT_FOUND.status())
                .body(
                        ApiResponse.error(
                                ErrorCode.NOT_FOUND.name(), ErrorCode.NOT_FOUND.defaultMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(Exception ex) {
        // 405, 415처럼 Spring이 상태 코드를 정해 둔 요청 오류를 500으로 바꾸지 않는다.
        if (ex instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
            log.warn("Request error: {}", ex.getMessage());
            ErrorCode errorCode =
                    response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)
                            ? ErrorCode.NOT_FOUND
                            : ErrorCode.VALIDATION_ERROR;
            return ResponseEntity.status(response.getStatusCode())
                    .headers(response.getHeaders())
                    .body(ApiResponse.error(errorCode.name(), errorCode.defaultMessage()));
        }
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.status())
                .body(
                        ApiResponse.error(
                                ErrorCode.INTERNAL_ERROR.name(),
                                ErrorCode.INTERNAL_ERROR.defaultMessage()));
    }
}
