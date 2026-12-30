package com.tcomuse.broadcast;

/** 위험한 말의 종류와 화면에 보일 글. 시청자에게는 {@code corrected}만 간다. */
public enum WarningKind {
    PROFANITY("욕설이나 비하하는 말이에요.", "“죄송합니다. 제가 말실수했어요”처럼 사과해 주세요.", "방금 한 말을 사과했어요");

    final String reason;
    final String advice;

    /** 바로잡았을 때 시청자에게 보이는 한 줄. */
    final String corrected;

    WarningKind(String reason, String advice, String corrected) {
        this.reason = reason;
        this.advice = advice;
        this.corrected = corrected;
    }
}
