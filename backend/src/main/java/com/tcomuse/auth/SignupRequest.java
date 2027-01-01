package com.tcomuse.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/**
 * 역할은 받지 않는다. 가입한 사람은 모두 소비자다.
 *
 * @param optionalInfo 선택 정보를 모으는 데 동의한 사람만 보낸다. 동의하지 않았으면 비어 있다
 * @param termsVersion 동의한 이용약관의 버전. {@link SignupService#TERMS_VERSION}이어야 한다
 * @param over14 만 14세 이상이라고 확인했는지
 */
record SignupRequest(
        // 영문 밖의 글자는 자바와 DB가 소문자로 바꾸는 방법이 달라 members의 검사에 걸릴 수 있다.
        @NotNull(message = "이메일을 적어 주세요.")
                @Size(max = 254, message = "이메일은 254자까지 적을 수 있습니다.")
                @Pattern(
                        regexp = "[\\x21-\\x7E&&[^@]]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+",
                        message = "이메일 주소를 다시 확인해 주세요.")
                String email,
        @NotNull(message = "비밀번호를 적어 주세요.")
                @Size(min = PasswordRule.MIN_LENGTH, message = PasswordRule.TOO_SHORT)
                String password,
        @Nickname String nickname,
        @Valid @Nullable OptionalInfoRequest optionalInfo,
        @Nullable String termsVersion,
        @Nullable Boolean over14) {}
