package com.tcomuse.auth;

/**
 * 지금 요청한 사람. 컨트롤러가 이 타입으로 받으면 로그인하지 않은 요청은 401이 되고, {@code Optional<CurrentMember>}로 받으면 로그인하지 않아도
 * 된다.
 *
 * <p>모든 플로우는 누구인지를 여기에서만 얻는다. 화면이 보낸 회원 번호는 누구나 바꿔 보낼 수 있어 믿지 않는다.
 */
public record CurrentMember(long id, String email, String nickname, Role role) {}
