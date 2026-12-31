package com.tcomuse.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/**
 * 역할은 받지 않는다. 가입한 사람은 모두 소비자다.
 *
 * @param optionalInfo 선택 정보를 모으는 데 동의한 사람만 보낸다. 동의하지 않았으면 비어 있다
 */
record SignupRequest(
        // 영문 밖의 글자는 자바와 DB가 소문자로 바꾸는 방법이 달라 members의 검사에 걸릴 수 있다.
        @NotNull(message = "이메일을 적어 주세요.")
                @Size(max = 254, message = "이메일은 254자까지 적을 수 있습니다.")
                @Pattern(
                        regexp = "[\\x21-\\x7E&&[^@]]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+",
                        message = "이메일 주소를 다시 확인해 주세요.")
                String email,
        @NotNull(message = "비밀번호를 적어 주세요.") @Size(min = 8, message = "비밀번호는 8자 이상 적어 주세요.")
                String password,
        @NotBlank(message = "닉네임을 적어 주세요.")
                @Size(max = 30, message = "닉네임은 30자까지 적을 수 있습니다.")
                // 보이지 않는 글자나 겹친 빈칸을 넣어 남과 똑같이 보이는 이름을 만들지 못하게, 쓸 수 있는 글자를 정한다.
                @Pattern(
                        regexp = "(?!.*[^ ] {2,}[^ ])[가-힣A-Za-z0-9 _.-]*",
                        message = "닉네임은 완성된 한글, 영문, 숫자, _ . - 로 적고 빈칸은 한 칸씩만 넣어 주세요.")
                String nickname,
        @Valid @Nullable OptionalInfoRequest optionalInfo) {}
