package com.tcomuse.ailine;

import com.tcomuse.ailine.LineResult.Outcome;
import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.chat.ProfanityFilter;
import com.tcomuse.product.ProductEvidence;
import com.tcomuse.product.ProductEvidenceQuery;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * AI가 쓴 말을 소리로 내기 전에 거른다(R-1016, docs/adr.md #379). 지금은 1단계(욕설 목록과 상품 정보)만 있다.
 *
 * <p>통과라고 분명히 정한 말만 {@code PASS}다. 오류가 나거나 모르는 값이 오면 {@code UNCHECKED}이고 말하지 않는다.
 *
 * <p>트랜잭션 안에서 부르지 않는다. 부른 쪽이 되돌리면 막은 기록도 사라진다.
 */
@Service
public class AiLineFilter {

    private static final Logger log = LoggerFactory.getLogger(AiLineFilter.class);

    private static final Set<String> SITUATIONS = Set.of("script", "live");
    // blocked_lines.text의 길이. 소리로 1분이 넘는 글이라 한마디가 아니다.
    private static final int LONGEST = 500;

    private final ProfanityFilter profanity;
    private final ProductEvidenceQuery products;
    private final BlockedLineStore blocked;
    private final FactWords words = FactWords.read();

    AiLineFilter(
            ProfanityFilter profanity, ProductEvidenceQuery products, BlockedLineStore blocked) {
        this.profanity = profanity;
        this.products = products;
        this.blocked = blocked;
    }

    public LineResult check(AiLine line) {
        try {
            LineResult result = judge(line);
            if (result.outcome() == Outcome.BLOCK) {
                long id = blocked.add(line, result, Instant.now());
                log.info("AI가 할 말을 막았다: {}번, {}", id, result.reason());
            }
            return result;
        } catch (RuntimeException e) {
            // DB의 오류 글에는 저장하려던 문장이 들어 있을 수 있어 종류만 적는다.
            log.error("AI가 할 말을 확인하지 못했다: {}", e.getClass().getSimpleName());
            return LineResult.UNCHECKED;
        }
    }

    private LineResult judge(AiLine line) {
        String text = line.text();
        if (text == null
                || text.isBlank()
                || text.length() > LONGEST
                || line.situation() == null
                || !SITUATIONS.contains(line.situation())
                || !blocked.canStore(line.broadcastId())) {
            return LineResult.UNCHECKED;
        }
        // 욕설보다 먼저 본다. 이 방송에 담지 않은 상품의 번호를 막은 기록에 남기지 않는다.
        ProductEvidence product = null;
        if (line.productId() != null) {
            Optional<ProductEvidence> found = products.find(line.broadcastId(), line.productId());
            if (found.isEmpty()) {
                return LineResult.UNCHECKED;
            }
            product = found.get();
        }
        if (profanity.matches(text)) {
            return LineResult.blocked(Reason.PROFANITY, null);
        }
        List<String> facts = Objects.requireNonNullElse(line.facts(), List.of());
        Map<String, String> answers = Objects.requireNonNullElse(line.answers(), Map.of());
        FactCheck.Found found = FactCheck.check(words, text, product, answers, facts);
        if (found.reason() != null) {
            return LineResult.blocked(found.reason(), found.fact());
        }
        if (!new ProductFacts(words, product, answers).names().containsAll(facts)) {
            return LineResult.UNCHECKED;
        }
        return found.stated() && facts.isEmpty()
                ? LineResult.blocked(Reason.UNSUPPORTED, null)
                : LineResult.PASSED;
    }
}
