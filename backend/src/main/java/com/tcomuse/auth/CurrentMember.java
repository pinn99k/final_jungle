package com.tcomuse.auth;

import org.springframework.lang.Nullable;

/**
 * 지금 요청한 사람. 컨트롤러가 이 타입으로 받으면 로그인하지 않은 요청은 401이 되고, {@code Optional<CurrentMember>}로 받으면 로그인하지 않아도
 * 된다.
 *
 * <p>모든 플로우는 누구인지를 여기에서만 얻는다. 화면이 보낸 회원 번호는 누구나 바꿔 보낼 수 있어 믿지 않는다. 닉네임은 바꿀 수 있어, 로그인할 때의 것을 주지 않고
 * 회원 표에서 읽게 한다.
 */
public record CurrentMember(long id, @Nullable String email, Role role) {}
