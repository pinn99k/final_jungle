package com.tcomuse.product;

import com.tcomuse.search.ProductTextReader;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** 글에 적힌 말을 검색 사전에서 찾는다. 기업이 직접 적은 것이라 가장 먼저 권한다. */
@Component
@Order(1)
class DictionaryTagSuggester implements TagSuggester {

    private final ProductTextReader reader;

    DictionaryTagSuggester(ProductTextReader reader) {
        this.reader = reader;
    }

    @Override
    public List<TagSuggestion> suggest(ProductText product) {
        return reader.tagsIn(product.written(), product.kindId()).written().entrySet().stream()
                .map(found -> new TagSuggestion(found.getKey(), found.getValue()))
                .toList();
    }
}
