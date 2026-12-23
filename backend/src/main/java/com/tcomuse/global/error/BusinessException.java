package com.tcomuse.global.error;

/**
 * 업무 규칙 위반 시 던지는 런타임 예외.
 *
 * <p>ADR-0016 구현 규칙에 따라 Spring {@code @Transactional} 기본 롤백 대상이 되도록 {@link RuntimeException}을 상속한다.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.defaultMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
