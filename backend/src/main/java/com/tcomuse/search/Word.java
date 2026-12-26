package com.tcomuse.search;

/** 사전 한 줄. 종류를 뜻하면 {@code kindId}가, 색이나 태그를 뜻하면 상품에 적히는 이름 {@code value}가 있다. */
record Word(String word, Meaning meaning, Long kindId, String value, String domain) {

    enum Meaning {
        KIND,
        COLOR,
        TAG,
        /** "두껍지 않은"처럼 그 태그를 빼 달라는 말. */
        NOT_TAG
    }
}
