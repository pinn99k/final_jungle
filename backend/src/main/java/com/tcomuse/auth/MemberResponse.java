package com.tcomuse.auth;

record MemberResponse(long id, String email, String nickname, Role role) {

    static MemberResponse from(LoginMember member) {
        return new MemberResponse(
                member.getId(), member.getEmail(), member.getNickname(), member.getRole());
    }
}
