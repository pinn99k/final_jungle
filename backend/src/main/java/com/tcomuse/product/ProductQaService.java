package com.tcomuse.product;

import com.tcomuse.chat.PersonalInfo;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.product.ProductFacts.Fact;
import java.io.IOException;
import java.util.ArrayList;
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

    ProductQaService(ProductCatalogQuery catalog, ProductQaClient client, ProductQaBudget budget) {
        this.catalog = catalog;
        this.client = client;
        this.budget = budget;
    }

    boolean enabled() {
        return client.enabled();
    }

    List<Fact> ask(long memberId, long id, String question) {
        if (!enabled()) throw new BusinessException(ErrorCode.PRODUCT_QA_UNAVAILABLE);
        String text = question.strip();
        if (text.isBlank() || text.codePoints().noneMatch(Character::isLetterOrDigit)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "상품에 대해 궁금한 점을 적어 주세요.");
        }
        if (sensitive(text)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "연락처와 주소를 빼고 질문해 주세요.");
        }
        var product =
                catalog.find(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        var facts = registered(product);
        if (facts.isEmpty()) return List.of();
        try {
            var reservation = budget.reserve(memberId);
            var result = client.select(text, facts);
            budget.settle(reservation, result.inputTokens(), result.outputTokens());
            return result.rows().stream().map(i -> facts.get(i - 1)).toList();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.PRODUCT_QA_UNAVAILABLE);
        } catch (IOException | IllegalArgumentException ex) {
            // 질문과 판매자 원문이 예외 메시지에 들어갈 수 있다. 과금 여부를 모르면 예약을 유지한다.
            log.warn("상품 질문 처리 실패: {}", ex.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.PRODUCT_QA_UNAVAILABLE);
        }
    }

    private static boolean sensitive(String value) {
        return (value.contains("@") && EMAIL.matcher(value).find())
                || !PersonalInfo.mask(value).equals(value);
    }

    /** 공개 상세 중 등록된 항목만 고른다. 회원, 방송, 재고, 사진 주소는 보내지 않는다. */
    static List<Fact> registered(ProductDetailResponse product) {
        List<Fact> rows = new ArrayList<>();
        rows.add(new Fact("상품명", product.name()));
        rows.add(new Fact("판매가", String.format(Locale.KOREA, "%,d원", product.price())));
        rows.addAll(product.features());
        rows.addAll(product.notices());
        if (product.description() != null) {
            // 설명을 통째로 답하지 않도록 문단 단위로 나눈다.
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
