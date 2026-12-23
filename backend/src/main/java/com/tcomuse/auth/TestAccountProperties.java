package com.tcomuse.auth;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.test-accounts")
record TestAccountProperties(
        @DefaultValue("") String password, @DefaultValue List<Account> members) {

    record Account(String email, String nickname, Role role) {}
}
