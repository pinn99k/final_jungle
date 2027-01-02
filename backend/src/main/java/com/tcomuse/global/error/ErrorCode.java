package com.tcomuse.global.error;

import org.springframework.http.HttpStatus;

/** 여러 플로우가 함께 쓰는 실패의 종류. 새 종류는 {@code docs/api.md} 2장의 표에도 더한다. */
public enum ErrorCode {
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 자원을 찾을 수 없습니다."),
    INVALID_STATE(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없는 요청입니다."),
    // 화면이 INVALID_STATE(다른 탭에서 로그인함)와 갈라 본다. 새로 고쳐도 같은 계정으로 돌아온다(#485).
    GUEST_EXPIRED(
            HttpStatus.CONFLICT,
            "24시간이 지난 계정을 정리하는 중이니 잠시 뒤 다시 눌러 주세요. 결제나 환불이 남았으면 끝나야 하고, 로그아웃하면 바로 시작할 수 있지만 그 주문은 다시 볼 수 없어요."),
    EMAIL_TAKEN(HttpStatus.CONFLICT, "이미 가입한 이메일입니다."),
    NICKNAME_TAKEN(HttpStatus.CONFLICT, "이미 쓰는 닉네임입니다."),
    TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "너무 여러 번 시도했습니다. 잠시 뒤 다시 시도해 주세요."),
    BROADCAST_EXISTS(HttpStatus.CONFLICT, "같은 제목의 방송이 아직 시작 전입니다. 내 방송에서 확인해 주세요."),
    NOT_INTRODUCED(HttpStatus.CONFLICT, "아직 소개하지 않은 상품입니다."),
    SCENE_NOT_READY(HttpStatus.CONFLICT, "잠시 뒤에 볼 수 있습니다."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "이미 다른 요청에 쓴 번호입니다."),
    ALREADY_REVIEWED(HttpStatus.CONFLICT, "이미 평가를 남긴 방송입니다."),
    RECRUITMENT_CLOSED(HttpStatus.CONFLICT, "모집이 마감된 글입니다."),
    ALREADY_APPLIED(HttpStatus.CONFLICT, "이미 지원한 글입니다."),
    PROFANITY(HttpStatus.BAD_REQUEST, "부적절한 단어가 있어 올릴 수 없습니다."),
    CHAT_TOO_FAST(HttpStatus.TOO_MANY_REQUESTS, "채팅을 너무 빨리 썼습니다. 잠시 뒤 다시 써 주세요."),
    CHAT_REPEATED(HttpStatus.TOO_MANY_REQUESTS, "같은 말을 되풀이했습니다. 잠시 뒤 다시 써 주세요."),
    CHAT_BANNED(HttpStatus.FORBIDDEN, "도배가 이어져 이 방송에서는 채팅을 쓸 수 없습니다."),
    OUT_OF_STOCK(HttpStatus.CONFLICT, "재고가 부족합니다."),
    PRICE_CHANGED(HttpStatus.CONFLICT, "그사이 가격이 바뀌었습니다."),
    ORDER_CANCELED(HttpStatus.CONFLICT, "이미 취소한 주문입니다."),
    CART_CHANGED(HttpStatus.CONFLICT, "장바구니가 바뀌었습니다."),
    CART_FULL(HttpStatus.CONFLICT, "장바구니에는 20가지까지 담을 수 있습니다."),
    ADDRESS_CHANGED(HttpStatus.CONFLICT, "배송지가 바뀌었습니다. 받는 곳을 다시 확인해 주세요."),
    ADDRESS_FULL(HttpStatus.CONFLICT, "배송지는 10개까지 저장할 수 있습니다."),
    WISH_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "최대 500개까지 찜할 수 있어요. 찜한 상품에서 정리해 주세요."),
    PAYMENT_CONFIRMING(HttpStatus.CONFLICT, "결제됐는지 확인하고 있습니다. 잠시 뒤 다시 확인해 주세요."),
    PAYMENT_FAILED(HttpStatus.CONFLICT, "결제하지 않은 주문입니다."),
    PAYMENT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 결제할 수 없습니다. 잠시 뒤 다시 시도해 주세요."),
    VIDEO_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "영상을 준비하지 못했습니다. 잠시 뒤 다시 시도해 주세요."),
    PRODUCT_QA_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 AI 답변을 받을 수 없어요. 잠시 뒤 다시 시도해 주세요."),
    IMAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "사진을 저장하지 못했습니다. 잠시 뒤 다시 시도해 주세요."),
    MODEL_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "3D를 만들지 못했습니다. 다시 시도하거나 사진만으로 등록해 주세요."),
    VOICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "진행자 목소리를 만들지 못했습니다. 잠시 뒤 다시 시도해 주세요."),
    CLICK_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 누름을 남기지 못했습니다."),
    INQUIRY_VOICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "녹음을 정리하지 못했어요. 답변을 직접 입력해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
