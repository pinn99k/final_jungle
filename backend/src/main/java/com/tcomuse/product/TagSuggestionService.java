package com.tcomuse.product;

import com.tcomuse.search.ProductTextReader;
import com.tcomuse.search.SearchVocabulary;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/** 상품을 올리는 기업에게 태그를 권한다(R-827). 권하기만 하고 상품에는 손대지 않는다. */
@Service
class TagSuggestionService {

    static final int MAX_SUGGESTIONS = 3;

    private final List<TagSuggester> suggesters;
    private final SearchVocabulary vocabulary;
    private final ProductTextReader reader;

    /**
     * @param suggesters 물을 순서대로. 순서는 저마다의 {@code @Order}가 정한다
     */
    TagSuggestionService(
            List<TagSuggester> suggesters, SearchVocabulary vocabulary, ProductTextReader reader) {
        this.suggesters = suggesters;
        this.vocabulary = vocabulary;
        this.reader = reader;
    }

    TagSuggestionResponse help(ProductText product) {
        return new TagSuggestionResponse(
                suggest(product),
                reader.otherKindIn(product.name(), product.kindId()).orElse(null));
    }

    List<TagSuggestion> suggest(ProductText product) {
        Set<String> already = Set.copyOf(vocabulary.canonicalTags(product.tags()));
        Map<String, TagSuggestion> chosen = new LinkedHashMap<>();
        for (TagSuggester suggester : suggesters) {
            // 앞에서 다 찼으면 돈이 드는 다음 것에는 묻지 않는다.
            if (chosen.size() >= MAX_SUGGESTIONS) {
                break;
            }
            // 기업이 쓰임새를 적었으면 그것을 믿는다. '등산용 배낭'에 '출근용'을 짐작하지 않는다.
            boolean useWritten =
                    chosen.values().stream()
                            .anyMatch(tag -> TagEvidence.mayGuess(tag.tag()) && !tag.isGuess());
            suggester.suggest(product).stream()
                    .filter(suggestion -> !already.contains(suggestion.tag()))
                    .flatMap(
                            suggestion -> TagEvidence.check(suggestion, product.written()).stream())
                    .filter(suggestion -> !(useWritten && suggestion.isGuess()))
                    .forEach(suggestion -> chosen.putIfAbsent(suggestion.tag(), suggestion));
        }
        return chosen.values().stream()
                .sorted(Comparator.comparing(TagSuggestion::isGuess))
                .limit(MAX_SUGGESTIONS)
                .toList();
    }
}
