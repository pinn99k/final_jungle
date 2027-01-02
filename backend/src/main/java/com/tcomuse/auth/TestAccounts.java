package com.tcomuse.auth;

import java.util.List;
import org.springframework.stereotype.Component;

/** 미리 만든 시험 계정인지. 누구나 가입할 수 있는 기업과 가려야 할 때 쓴다. */
@Component
public class TestAccounts {

    private final TestAccountProperties properties;

    TestAccounts(TestAccountProperties properties) {
        this.properties = properties;
    }

    /** 시험용 기업의 이메일. 설정에 적은 순서다. */
    public List<String> companyEmails() {
        return properties.members().stream()
                .filter(account -> account.role() == Role.COMPANY)
                .map(account -> Member.normalizeEmail(account.email()))
                .toList();
    }
}
