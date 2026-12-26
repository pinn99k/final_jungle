package com.tcomuse.global.error;

/** 체크 예외는 {@code @Transactional} 기본 설정에서 롤백되지 않아 {@link RuntimeException}을 상속한다 (ADR-0016). */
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
