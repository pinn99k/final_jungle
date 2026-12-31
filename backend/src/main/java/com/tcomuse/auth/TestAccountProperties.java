package com.tcomuse.auth;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.test-accounts")
record TestAccountProperties(@DefaultValue List<Account> members) {

    record Account(String email, String nickname, Role role, @DefaultValue("") String password) {}

    /** 계정이 아직 만들어지지 않았어도 명단에 있으면 참이다. */
    boolean hasEmail(String email) {
        String normalized = Member.normalizeEmail(email);
        return members.stream()
                .anyMatch(account -> Member.normalizeEmail(account.email()).equals(normalized));
    }

    /** 대소문자만 다른 것도 같은 닉네임으로 본다. */
    boolean hasNickname(String nickname) {
        return members.stream().anyMatch(account -> account.nickname().equalsIgnoreCase(nickname));
    }
}
