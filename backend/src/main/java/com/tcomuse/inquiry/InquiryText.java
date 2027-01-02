package com.tcomuse.inquiry;

import com.tcomuse.chat.PersonalInfo;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.text.Normalizer;
import java.util.regex.Pattern;

final class InquiryText {
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    private InquiryText() {}

    static String checked(String value) {
        String text = value.strip();
        if (text.codePoints().noneMatch(Character::isLetterOrDigit) || text.indexOf(0) >= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "내용을 적어 주세요.");
        }
        String plain =
                Normalizer.normalize(text, Normalizer.Form.NFKC).replaceAll("[\\p{Cf}\\r\\n]", "");
        if (!PersonalInfo.mask(plain).equals(plain)
                || EMAIL.matcher(plain.replaceAll("\\s+", "")).find()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "연락처와 주소를 빼고 적어 주세요.");
        }
        return text;
    }
}
