package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;

/**
 * 상품을 올릴 때 묻는 것 하나. 뜻은 {@code product/questions.yml}의 맨 위에 적혀 있다.
 *
 * @param key DB에 남는 이름
 * @param none 적을 것이 없을 때 고르는 말. 고를 수 없으면 {@code null}이다
 */
record ProductQuestion(
        String key,
        String label,
        Type type,
        boolean required,
        List<String> options,
        List<String> units,
        String none,
        String hint) {

    enum Type {
        TEXT,
        LONG_TEXT,
        NUMBER,
        CHOICE,
        COLOR
    }

    /** {@link #none}을 고르면 이 말로 저장한다. */
    static final String NOTHING = "해당 없음";

    private static final int LONGEST_TEXT = 500;
    private static final int LONGEST_LONG_TEXT = 2000;
    private static final BigDecimal LARGEST_NUMBER = BigDecimal.valueOf(1_000_000);

    ProductQuestion {
        options = options == null ? List.of() : options;
        units = units == null ? List.of() : units;
    }

    /** 저장할 모양으로 다듬는다. 적지 않았으면 {@code null}이고, 받을 수 없는 답이면 막는다. */
    JsonNode tidy(JsonNode answer) {
        if (answer == null || answer.isNull()) {
            return null;
        }
        return type == Type.NUMBER && answer.isObject() ? number(answer) : text(answer);
    }

    /** {@code {"value": 720, "unit": "g"}}. 단위를 함께 남겨야 나중에 묻는 단위를 바꿔도 전에 적은 값을 읽을 수 있다. */
    private JsonNode number(JsonNode answer) {
        JsonNode value = answer.path("value");
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        String unit = answer.path("unit").asText();
        if (!value.isNumber()
                || value.decimalValue().signum() <= 0
                || value.decimalValue().compareTo(LARGEST_NUMBER) > 0
                || !units.contains(unit)) {
            throw wrong("을(를) 숫자로 다시 적어 주세요.");
        }
        return JsonNodeFactory.instance
                .objectNode()
                .put("value", value.decimalValue())
                .put("unit", unit);
    }

    private JsonNode text(JsonNode answer) {
        String text = answer.asText().strip();
        if (text.isEmpty() && !answer.isContainerNode()) {
            return null;
        }
        boolean allowed =
                (none != null && text.equals(NOTHING))
                        || switch (type) {
                            case TEXT -> text.length() <= LONGEST_TEXT;
                            case LONG_TEXT -> text.length() <= LONGEST_LONG_TEXT;
                            case CHOICE -> options.contains(text);
                            // 색이 목록에 있는지는 SearchVocabulary가 본다.
                            case COLOR -> true;
                            case NUMBER -> false;
                        };
        // PostgreSQL의 글자에는 NUL을 담지 못한다.
        if (!answer.isTextual() || !allowed || text.indexOf('\0') >= 0) {
            throw wrong("을(를) 다시 확인해 주세요.");
        }
        return JsonNodeFactory.instance.textNode(text);
    }

    BusinessException wrong(String problem) {
        return new BusinessException(
                ErrorCode.VALIDATION_ERROR, "'%s'%s".formatted(label, problem));
    }
}
