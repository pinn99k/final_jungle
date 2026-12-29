package com.tcomuse.recruitment;

import jakarta.validation.constraints.Size;

/**
 * @param message 기업에 전할 한마디. 적지 않아도 된다
 */
record ApplicationRequest(@Size(max = 500, message = "한마디는 500자까지 쓸 수 있습니다.") String message) {}
