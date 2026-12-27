package com.tcomuse.like;

/** 방송의 좋아요 수. {@code mine}은 읽는 사람이 눌렀는가. 로그인하지 않았으면 늘 거짓이다. */
record LikeResponse(long count, boolean mine) {}
