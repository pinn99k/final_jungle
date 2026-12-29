package com.tcomuse.recruitment;

import java.time.Instant;

/** 기업이 보는 지원자. 다른 기업의 판매액이 드러나는 지난 실적은 담지 않는다(결정 #309). */
record ApplicantResponse(long showhostId, String nickname, String message, Instant appliedAt) {}
