package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Finding;
import com.tcomuse.broadcast.AiScript.Question;
import com.tcomuse.product.ProductSheet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 대본을 쓸 때 보는 것. ai-engine에 이 모양 그대로 보낸다.
 *
 * @param company 파는 기업의 이름
 * @param products 소개할 순서대로
 * @param trends 요즘 숫자. 소개할 순서와 물어볼 것을 정할 때만 보고, 방송에서 말하지 않는다
 * @param answers AI가 물은 것과 기업의 답. 아직 묻지 않았으면 비어 있다
 */
record AiMaterial(
        String title,
        String company,
        List<ProductSheet> products,
        List<Finding> trends,
        List<Question> answers) {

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
