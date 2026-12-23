package com.tcomuse.global.auth;

/** 지금 요청한 회원을 알려 준다. 로그인(#95)이 붙으면 세션에서 읽는 구현으로 바꾼다. */
public interface CurrentMember {

    /** 로그인하지 않았으면 {@code UNAUTHORIZED} 예외를 던진다. */
    long requireId();
}
