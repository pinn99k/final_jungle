package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Finding;
import com.tcomuse.broadcast.AiScript.Question;
import com.tcomuse.product.ProductSheet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 대본을 쓸 때 보는 것. ai-engine에 이 모양 그대로 보낸다.
 *
 * @param company 파는 기업의 이름
 * @param products 소개할 순서대로
 * @param trends 요즘 숫자. 소개할 순서와 물어볼 것을 정할 때만 보고, 방송에서 말하지 않는다
 * @param answers AI가 물은 것과 기업의 답. 아직 묻지 않았으면 기업이 전에 적은 답만 있다
 */
record AiMaterial(
        String title,
        String company,
        List<ProductSheet> products,
        List<Finding> trends,
        List<Question> answers) {

    /** 이번 방송을 위해 새로 물을 것. 상품이 {@code null}이면 모든 상품에 대한 것이다. */
    record Asked(Long productId, String question) {}

    /** 기업이 전에 답한 질문인지. 글자까지 같은 것만 안다. */
    boolean knows(Asked asked) {
        return answers.stream()
                .anyMatch(known ->
                        Objects.equals(known.productId(), asked.productId())
                                && known.question().equals(asked.question()));
    }

    /** 전에 적은 답 뒤에 새로 물을 것을 잇는다. 번호는 대본에서 근거를 적을 때 쓴다. */
    List<Question> asking(List<Asked> asked) {
        List<Question> questions = new ArrayList<>(answers);
        asked.stream()
                .distinct()
                .filter(each -> !knows(each))
                .forEach(each ->
                        questions.add(
                                new Question(
                                        "q" + (questions.size() + 1),
                                        each.productId(),
                                        each.question(),
                                        null,
                                        null)));
        return questions;
    }

    /** 이야기의 근거({@link AiScript.Story#facts})로 적을 수 있는 것. */
    Set<String> sources() {
        Set<String> sources = new HashSet<>();
        for (ProductSheet product : products) {
            sources.add(source(product, "name"));
            sources.add(source(product, "price"));
            if (product.description() != null) {
                sources.add(source(product, "description"));
            }
            Stream.concat(product.features().stream(), product.notices().stream())
                    .forEach(fact -> sources.add(source(product, fact.label())));
        }
        answers.stream()
                .filter(question -> question.answer() != null)
                .forEach(question -> sources.add(question.id()));
        return sources;
    }

    /** 기업이 비워 둔 질문의 번호. */
    List<String> unanswered() {
        return answers.stream()
                .filter(question -> question.answer() == null)
                .map(Question::id)
                .toList();
    }

    static String source(ProductSheet product, String field) {
        return "p%d.%s".formatted(product.id(), field);
    }
}
