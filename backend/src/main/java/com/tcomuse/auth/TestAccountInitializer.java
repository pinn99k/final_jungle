package com.tcomuse.auth;

import com.tcomuse.auth.TestAccountProperties.Account;
import java.time.Instant;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(1)
class TestAccountInitializer implements ApplicationRunner {

    private final TestAccountProperties properties;
    private final MemberRepository members;
    private final PasswordEncoder encoder;

    TestAccountInitializer(
            TestAccountProperties properties, MemberRepository members, PasswordEncoder encoder) {
        this.properties = properties;
        this.members = members;
        this.encoder = encoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        properties.members().stream()
                .filter(account -> !account.password().isBlank())
                .forEach(this::createOrUpdate);
    }

    private void createOrUpdate(Account account) {
        String password = account.password();
        members.findByEmail(Member.normalizeEmail(account.email()))
                .ifPresentOrElse(
                        member -> {
                            if (!encoder.matches(password, member.getPasswordHash())) {
                                member.changePasswordHash(encoder.encode(password));
                            }
                        },
                        () ->
                                members.save(
                                        new Member(
                                                account.email(),
                                                encoder.encode(password),
                                                account.nickname(),
                                                account.role(),
                                                Instant.now())));
    }
}
