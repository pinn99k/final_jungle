package com.tcomuse.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 역할은 받지 않는다. 가입한 사람은 모두 소비자다. */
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
                @Pattern(regexp = "\\P{Cntrl}*", message = "닉네임에 쓸 수 없는 글자가 있습니다.")
                String nickname) {}
