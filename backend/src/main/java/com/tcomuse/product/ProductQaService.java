package com.tcomuse.product;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.tcomuse.chat.PersonalInfo;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.inquiry.OfficialQaStore;
import com.tcomuse.inquiry.OfficialQaStore.Qa;
import com.tcomuse.product.ProductFacts.Fact;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class ProductQaService {
    private static final Logger log = LoggerFactory.getLogger(ProductQaService.class);
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    private final ProductCatalogQuery catalog;
    private final ProductQaClient client;
    private final ProductQaBudget budget;
    private final OfficialQaStore official;

    ProductQaService(
            ProductCatalogQuery catalog,
            ProductQaClient client,
            ProductQaBudget budget,
            OfficialQaStore official) {
        this.catalog = catalog;
        this.client = client;
        this.budget = budget;
        this.official = official;
    }

    record AnswerFact(
            String label,
            String value,
            @JsonInclude(JsonInclude.Include.NON_NULL) Instant verifiedAt) {}

    // 엔진에는 공개 문장만 보내고, 출처와 시각은 선택된 번호로 백엔드에서 붙인다.
    record Evidence(String label, String value, @JsonIgnore Qa qa) {
        @JsonProperty("qaQuestion")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public String qaQuestion() {
            return qa == null ? null : qa.question();
        }

        AnswerFact answer() {
            return qa == null
                    ? new AnswerFact(label, value, null)
                    : new AnswerFact(qa.question(), value, qa.updatedAt());
        }
    }

    boolean enabled() {
        return client.enabled();
    }

    List<AnswerFact> ask(long memberId, long id, String question) {
        if (!enabled()) throw new BusinessException(ErrorCode.PRODUCT_QA_UNAVAILABLE);
        String text = question.strip();
        if (text.isBlank()
                || text.indexOf(0) >= 0
                || text.codePoints().noneMatch(Character::isLetterOrDigit)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "상품에 대해 궁금한 점을 적어 주세요.");
        }
        if (sensitive(text)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "연락처와 주소를 빼고 질문해 주세요.");
        }
        var product =
                catalog.find(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        var fields = registered(product);
        if (fields.isEmpty()) return List.of();
        try {
            var reservation = budget.reserve(memberId);
            var facts = evidence(fields, id, text);
            var result = client.select(text, facts);
            budget.settle(reservation, result.inputTokens(), result.outputTokens());
            var chosen = result.rows().stream().map(i -> facts.get(i - 1)).toList();
            var used = chosen.stream().filter(e -> e.qa() != null).map(Evidence::qa).toList();
            // 답을 기다리던 사이에 판매자가 고치거나 내린 문안은 보여 주지 않는다.
            if (!official.stillPublished(id, used)) return List.of();
            return chosen.stream().map(Evidence::answer).toList();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.PRODUCT_QA_UNAVAILABLE);
        } catch (IOException | IllegalArgumentException ex) {
            // 질문과 판매자 원문이 예외 메시지에 들어갈 수 있다. 과금 여부를 모르면 예약을 유지한다.
            log.warn("상품 질문 처리 실패: {}", ex.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.PRODUCT_QA_UNAVAILABLE);
        }
    }

    private List<Evidence> evidence(List<Fact> product, long id, String question) {
        List<Evidence> rows = new ArrayList<>();
        for (var fact : product) rows.add(new Evidence(fact.label(), fact.value(), null));
        if (rows.size() >= 128) return rows;
        var qas = official.candidates(id, question, 128 - rows.size());
        String search = compact(question);
        record Match(Qa qa, int score) {}
        qas.stream()
                .filter(q -> !sensitive(q.question()) && !sensitive(q.answer()))
                .map(q -> new Match(q, overlap(search, compact(q.question()))))
                .sorted(Comparator.comparingInt(Match::score).reversed())
                .forEach(m -> rows.add(new Evidence("공식 Q&A", m.qa().answer(), m.qa())));
        return rows;
    }

    private static String compact(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    // 문답이 입력 상한보다 많을 때 같은 질문, 연속 두 글자가 많이 겹치는 질문, 최신순으로 넣는다.
    private static int overlap(String search, String candidate) {
        if (search.equals(candidate)) return Integer.MAX_VALUE;
        int score = 0;
        for (int i = 1; i < search.length(); i++)
            if (candidate.contains(search.substring(i - 1, i + 1))) score++;
        return score;
    }

    private static boolean sensitive(String value) {
        String joined = value.replace("\r", "").replace("\n", "");
        return (joined.contains("@") && EMAIL.matcher(joined).find())
                || !PersonalInfo.mask(value).equals(value)
                || (!value.equals(joined) && !PersonalInfo.mask(joined).equals(joined));
    }

    /** 공개 상세 중 등록된 항목만 고른다. 회원, 방송, 재고, 사진 주소는 보내지 않는다. */
    static List<Fact> registered(ProductDetailResponse product) {
        List<Fact> rows = new ArrayList<>();
        rows.add(new Fact("상품명", product.name()));
        rows.add(new Fact("판매가", String.format(Locale.KOREA, "%,d원", product.price())));
        rows.addAll(product.features());
        rows.addAll(product.notices());
        // 여러 줄에 나뉜 연락처를 놓치지 않게 설명 전체를 먼저 검사한다.
        if (product.description() != null && !sensitive(product.description())) {
            product.description()
                    .lines()
                    .map(String::strip)
                    .filter(line -> !line.isBlank())
                    .map(line -> new Fact("상품 설명", line))
                    .forEach(rows::add);
        }
        return rows.stream().filter(row -> !sensitive(row.value())).distinct().limit(128).toList();
    }
}
