package com.tcomuse.auth;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.lang.Nullable;

@ConfigurationProperties("app.test-accounts")
record TestAccountProperties(@DefaultValue List<Account> members) {

    record Account(String email, String nickname, Role role, @DefaultValue("") String password) {}

    /** 계정이 아직 만들어지지 않았어도 명단에 있으면 참이다. */
    boolean hasEmail(@Nullable String email) {
        // 임시 계정(#485)은 이메일이 없다.
        if (email == null) {
            return false;
        }
        String normalized = Member.normalizeEmail(email);
        return members.stream()
                .anyMatch(account -> Member.normalizeEmail(account.email()).equals(normalized));
    }

    /** 대소문자만 다른 것도 같은 닉네임으로 본다. */
    boolean hasNickname(String nickname) {
        return members.stream().anyMatch(account -> account.nickname().equalsIgnoreCase(nickname));
    }
}
