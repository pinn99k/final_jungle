package com.tcomuse.auth;

import com.tcomuse.auth.TestAccountProperties.Account;
import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 시연 자료(DemoDataInitializer)가 먼저 만든 회원은 비밀번호만 채우고 나머지 시연 계정은 여기서 만든다. */
@Component
@Order(2)
class TestAccountInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(TestAccountInitializer.class);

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
        for (int i = 0; i < properties.members().size(); i++) {
            sync(properties.members().get(i), i + 1);
        }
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

    private void sync(Account account, int number) {
        String email = Member.normalizeEmail(account.email());
        String password = account.password();
        var existing = members.findByEmail(email);
        if (existing.isEmpty()) {
            if (!password.isBlank()) {
                create(account, email, number);
            }
            return;
        }

        Member member = existing.get();
        // 시연 목록에 추가하기 전에 같은 이메일로 가입한 회원의 비밀번호는 바꾸거나 잠그지 않는다.
        if (!member.hasProfile(account.nickname(), account.role())) {
            log.warn("시연 계정 {}번을 건너뜁니다. 기존 회원의 닉네임이나 역할이 다릅니다.", number);
            return;
        }

        if (password.isBlank()) {
            if (member.isPasswordLocked()) {
                return;
            }
            member.lockPassword();
        } else {
            if (!member.isPasswordLocked() && encoder.matches(password, member.getPasswordHash())) {
                return;
            }
            member.changePasswordHash(encoder.encode(password));
        }
        members.save(member);
        revokeSessions(member);
    }

    private void create(Account account, String email, int number) {
        int saved =
                members.insertIfNew(
                        email,
                        encoder.encode(account.password()),
                        account.nickname(),
                        account.role().name(),
                        null,
                        Instant.now());
        if (saved == 0) {
            log.warn("시연 계정 {}번 생성을 건너뜁니다. 이미 쓰는 이메일이나 닉네임입니다.", number);
        }
    }

    private void revokeSessions(Member member) {
        sessions.findByPrincipalName(String.valueOf(member.getId()))
                .keySet()
                .forEach(sessions::deleteById);
    }
}
