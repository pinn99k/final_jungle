package com.tcomuse.address;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 적은 배송지. 앞뒤 빈칸은 버리고 본다.
 *
 * <p>DB가 거절하면 그 문구에 적은 값이 그대로 실려 로그에 남는다. 표의 제약보다 여기가 느슨하면 안 된다.
 */
final class AddressRequest {

    /** 줄바꿈이나 NUL 같은 것은 받지 않는다. */
    private static final String PLAIN = "[^\\p{Cntrl}]*";

    private static final String STRANGE = "쓸 수 없는 글자가 있습니다.";

    private AddressRequest() {}

    record Add(
            @NotBlank(message = "받는 사람을 적어 주세요.")
                    @Size(max = 30, message = "받는 사람은 30자까지 적을 수 있습니다.")
                    @Pattern(regexp = PLAIN, message = STRANGE)
                    String recipient,
            @NotNull(message = "전화번호를 적어 주세요.")
                    @Pattern(regexp = "[0-9]{9,11}", message = "전화번호는 숫자 9자리에서 11자리입니다.")
                    String phone,
            @NotNull(message = "우편번호를 적어 주세요.")
                    @Pattern(regexp = "[0-9]{5}", message = "우편번호는 숫자 5자리입니다.")
                    String zonecode,
            @NotBlank(message = "주소를 적어 주세요.")
                    @Size(max = 200, message = "주소는 200자까지 적을 수 있습니다.")
                    @Pattern(regexp = PLAIN, message = STRANGE)
                    String address,
            @Size(max = 100, message = "상세 주소는 100자까지 적을 수 있습니다.")
                    @Pattern(regexp = PLAIN, message = STRANGE)
                    String detail,
            boolean isDefault) {

        Add {
            recipient = trim(recipient);
            phone = trim(phone);
            zonecode = trim(zonecode);
            address = trim(address);
            detail = detail == null ? "" : detail.strip();
        }
    }

    /**
     * @param version 화면에서 보고 고치기 시작한 버전
     */
    record Change(
            @NotBlank(message = "받는 사람을 적어 주세요.")
                    @Size(max = 30, message = "받는 사람은 30자까지 적을 수 있습니다.")
                    @Pattern(regexp = PLAIN, message = STRANGE)
                    String recipient,
            @NotNull(message = "전화번호를 적어 주세요.")
                    @Pattern(regexp = "[0-9]{9,11}", message = "전화번호는 숫자 9자리에서 11자리입니다.")
                    String phone,
            @NotNull(message = "우편번호를 적어 주세요.")
                    @Pattern(regexp = "[0-9]{5}", message = "우편번호는 숫자 5자리입니다.")
                    String zonecode,
            @NotBlank(message = "주소를 적어 주세요.")
                    @Size(max = 200, message = "주소는 200자까지 적을 수 있습니다.")
                    @Pattern(regexp = PLAIN, message = STRANGE)
                    String address,
            @Size(max = 100, message = "상세 주소는 100자까지 적을 수 있습니다.")
                    @Pattern(regexp = PLAIN, message = STRANGE)
                    String detail,
            boolean isDefault,
            @NotNull(message = "본 버전이 필요합니다.") Integer version) {

        Change {
            recipient = trim(recipient);
            phone = trim(phone);
            zonecode = trim(zonecode);
            address = trim(address);
            detail = detail == null ? "" : detail.strip();
        }
    }

    private static String trim(String written) {
        return written == null ? null : written.strip();
    }
}
