package com.tcomuse.product;

import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.partitioningBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * 기업이 적은 답을 상품 화면에 보일 말로 바꾼 것. 상품을 올릴 때 물은 순서대로다.
 *
 * @param origin 이름 곁에 보일 원산지. 원산지를 알려야 하는 먹거리가 아니면 {@code null}이다
 * @param features 파는 색과 크기, 소재처럼 손님이 고르기 전에 찾는 것
 * @param notices 그 밖에 법으로 알려야 하는 것
 */
public record ProductFacts(Origin origin, List<Fact> features, List<Fact> notices) {

    /** 이 질문의 답은 원산지만 적은 짧은 글이라 이름 곁에 그대로 보인다. */
    private static final String ORIGIN = "origin";

    /** 법으로 알려야 하는 것 가운데 손님이 고르기 전에 찾는 것. 색과 크기 곁에 함께 보인다. */
    private static final Set<String> SOUGHT =
            Set.of(
                    "ageRange",
                    "bodyLimit",
                    "coverArea",
                    "dimensions",
                    "filling",
                    "fitCar",
                    "material",
                    "pieceSize",
                    "screen",
                    "sizeGuide",
                    "skinType",
                    "spec",
                    "weight");

    private static final String COLORS = "색상";
    private static final String SIZES = "파는 크기";

    public record Fact(String label, String value) {}

    /**
     * 원산지는 상품 이름이나 가격 곁에, 그보다 작지 않고 색이 같은 글자로 보여야 한다. 다른 곳에 적으면 어디에 적었는지를 곁에 알린다(원산지표시법 시행규칙 별표 3).
     *
     * @param label 원산지를 적은 칸의 이름. {@link #notices}에 있다
     * @param value 그대로 보일 원산지. 원재료마다 달라 칸이 어디인지만 알리면 {@code null}이다
     */
    public record Origin(String label, String value) {}

    /**
     * @param everyQuestion 이 종류에 묻지 않는 것까지 모든 질문
     */
    static ProductFacts of(
            ProductForm form,
            List<ProductQuestion> everyQuestion,
            Map<String, JsonNode> answers,
            List<ProductOption> options) {
        Map<String, JsonNode> left = new HashMap<>(answers);
        Map<Boolean, List<ProductQuestion>> asked =
                form.notices().stream()
                        .collect(partitioningBy(question -> SOUGHT.contains(question.key())));
        List<Fact> features = soldBy(options);
        features.addAll(take(form.features(), left));
        features.addAll(take(asked.get(true), left));
        List<Fact> notices = take(asked.get(false), left);
        // 올린 뒤에 질문표가 바뀌어 지금은 묻지 않는 것도 기업이 적은 대로 보인다.
        features.addAll(take(everyQuestion, left));
        return new ProductFacts(originOf(form, everyQuestion, answers), features, notices);
    }

    /** 종류가 바뀌어 지금은 묻지 않아도, 적은 원산지가 있으면 이름 곁에 보인다. */
    private static Origin originOf(
            ProductForm form, List<ProductQuestion> everyQuestion, Map<String, JsonNode> answers) {
        String written = answers.containsKey(ORIGIN) ? ORIGIN : form.originIn();
        return Stream.concat(form.notices().stream(), everyQuestion.stream())
                .filter(question -> question.key().equals(written))
                .filter(question -> answers.containsKey(question.key()))
                .map(question ->
                        new Origin(
                                question.label(),
                                question.key().equals(ORIGIN)
                                        ? question.show(answers.get(ORIGIN))
                                        : null))
                .findFirst()
                .orElse(null);
    }

    /** 답한 것만 꺼내 묻는 순서대로 늘어놓는다. */
    private static List<Fact> take(List<ProductQuestion> asked, Map<String, JsonNode> answers) {
        List<Fact> facts = new ArrayList<>();
        asked.forEach(question -> {
            JsonNode answer = answers.remove(question.key());
            if (answer != null) {
                facts.add(new Fact(question.label(), question.show(answer)));
            }
        });
        return facts;
    }

    private static List<Fact> soldBy(List<ProductOption> options) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact(COLORS, join(options, ProductOption::color)));
        facts.add(new Fact(SIZES, join(options, ProductOption::size)));
        facts.removeIf(fact -> fact.value().isEmpty());
        return facts;
    }

    private static String join(List<ProductOption> options, Function<ProductOption, String> name) {
        return options.stream()
                .map(name)
                .filter(Objects::nonNull)
                .distinct()
                .collect(joining(", "));
    }
}
