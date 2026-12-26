package com.tcomuse.auth;

import com.tcomuse.auth.TestAccountProperties.Account;
import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 시연 자료(DemoDataInitializer)가 같은 이메일로 회원을 먼저 만든다. 그 뒤에 비밀번호만 채우도록 나중에 돈다. */
@Component
@Order(2)
class TestAccountInitializer implements ApplicationRunner {

    private final TestAccountProperties properties;
    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final FindByIndexNameSessionRepository<?> sessions;

    TestAccountInitializer(
            TestAccountProperties properties,
            MemberRepository members,
            PasswordEncoder encoder,
            FindByIndexNameSessionRepository<?> sessions) {
        this.properties = properties;
        this.members = members;
        this.encoder = encoder;
        this.sessions = sessions;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        rejectSharedAdminPassword();
        properties.members().forEach(this::sync);
    }

    private void rejectSharedAdminPassword() {
        Set<String> nonAdminPasswords =
                properties.members().stream()
                        .filter(account -> account.role() != Role.ADMIN)
                        .map(Account::password)
                        .filter(password -> !password.isBlank())
                        .collect(Collectors.toSet());
        boolean sharedWithAdmin =
                properties.members().stream()
                        .filter(account -> account.role() == Role.ADMIN)
                        .map(Account::password)
                        .filter(password -> !password.isBlank())
                        .anyMatch(nonAdminPasswords::contains);
        if (sharedWithAdmin) {
            throw new IllegalStateException("운영자 테스트 계정 비밀번호는 다른 테스트 계정과 달라야 합니다.");
        }
    }

    private void sync(Account account) {
        if (account.password().isBlank()) {
            lockIfPresent(account);
            return;
        }
        createOrUpdate(account);
    }

    private void lockIfPresent(Account account) {
        members.findByEmail(Member.normalizeEmail(account.email()))
                .ifPresent(member -> {
                    if (!member.isPasswordLocked()) {
                        member.lockPassword();
                        members.save(member);
                        revokeSessions(member);
                    }
                });
    }

    private void createOrUpdate(Account account) {
        String password = account.password();
        members.findByEmail(Member.normalizeEmail(account.email()))
                .ifPresentOrElse(
                        member -> {
                            if (member.isPasswordLocked()
                                    || !encoder.matches(password, member.getPasswordHash())) {
                                member.changePasswordHash(encoder.encode(password));
                                members.save(member);
                                // 예전 비밀번호를 아는 사람이 이미 해 둔 로그인도 푼다.
                                revokeSessions(member);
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

    private void revokeSessions(Member member) {
        sessions.findByPrincipalName(String.valueOf(member.getId()))
                .keySet()
                .forEach(sessions::deleteById);
    }
}
