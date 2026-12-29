package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
        /** 답을 조합마다 {@link ProductOption}에 적는다. */
        COLOR
    }

    /** {@link #none}을 고르면 이 말로 저장한다. */
    static final String NOTHING = "해당 없음";

    private static final int LONGEST_TEXT = 500;
    private static final int LONGEST_LONG_TEXT = 2000;
    private static final BigDecimal LARGEST_NUMBER = BigDecimal.valueOf(1_000_000);

    /** 앞의 단위 하나가 뒤의 단위 천 개다. */
    private static final Map<String, String> THOUSANDS = Map.of("kg", "g", "L", "ml");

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

    /**
     * {@code {"value": 0.5, "unit": "kg", "g": 500}}. 화면에는 적은 대로 보이고, 찾을 때는 작은 단위의 값을 본다. 그래야 500g과
     * 0.5kg이 같은 무게로 걸린다. 단위를 이름으로 써서 g과 ml은 섞이지 않는다.
     */
    private JsonNode number(JsonNode answer) {
        JsonNode value = answer.path("value");
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        String unit = answer.path("unit").asText();
        if (!value.isNumber()
                // 1e309처럼 너무 큰 수는 무한대로 읽혀 decimalValue()가 실패한다.
                || !Double.isFinite(value.doubleValue())
                || value.decimalValue().signum() <= 0
                || value.decimalValue().compareTo(LARGEST_NUMBER) > 0
                || !units.contains(unit)) {
            throw wrong("을(를) 숫자로 다시 적어 주세요.");
        }
        BigDecimal written = value.decimalValue();
        String smaller = THOUSANDS.get(unit);
        return JsonNodeFactory.instance
                .objectNode()
                .put("value", written)
                .put("unit", unit)
                .put(
                        smaller == null ? unit : smaller,
                        smaller == null ? written : written.movePointRight(3));
    }

    /** {@link #tidy}가 다듬은 답을 손님에게 보일 글로 바꾼다. 숫자는 적은 단위 그대로 "1,200g"이다. */
    String show(JsonNode answer) {
        if (answer.isObject()) {
            BigDecimal value = answer.path("value").decimalValue().stripTrailingZeros();
            return String.format(
                    Locale.KOREA,
                    "%%,.%df%%s".formatted(Math.max(value.scale(), 0)),
                    value,
                    answer.path("unit").asText());
        }
        String text = answer.asText();
        return text.equals(NOTHING) && none != null ? none : text;
    }

    private JsonNode text(JsonNode answer) {
        String text = answer.asText().strip();
        if (text.isEmpty() && !answer.isContainerNode()) {
            return null;
        }
        // 적을 것이 없다고 고를 수 없는 질문에 손으로 '해당 없음'을 적어도 받지 않는다.
        boolean allowed =
                text.equals(NOTHING)
                        ? none != null
                        : switch (type) {
                            case TEXT -> text.length() <= LONGEST_TEXT;
                            case LONG_TEXT -> text.length() <= LONGEST_LONG_TEXT;
                            case CHOICE -> options.contains(text);
                            case NUMBER, COLOR -> false;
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
