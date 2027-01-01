package com.tcomuse.auth;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 닉네임으로 쓸 수 있는 글자(docs/adr.md #264). 가입할 때와 바꿀 때 똑같이 본다. */
@NotBlank(message = "닉네임을 적어 주세요.")
@Size(max = 30, message = "닉네임은 30자까지 적을 수 있습니다.")
// 보이지 않는 글자나 겹친 빈칸을 넣어 남과 똑같이 보이는 이름을 만들지 못하게, 쓸 수 있는 글자를 정한다.
@Pattern(
        regexp = "(?!.*[^ ] {2,}[^ ])[가-힣A-Za-z0-9 _.-]*",
        message = "닉네임은 완성된 한글, 영문, 숫자, _ . - 로 적고 빈칸은 한 칸씩만 넣어 주세요.")
@Constraint(validatedBy = {})
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@interface Nickname {

    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
