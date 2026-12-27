package com.tcomuse.product;

import com.tcomuse.search.ProductTextReader;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** 글에 적힌 말을 검색 사전에서 찾는다. 돈이 들지 않고 서버 안에서 끝나 가장 먼저 묻는다. */
@Component
@Order(1)
class DictionaryTagSuggester implements TagSuggester {

    private final ProductTextReader reader;

    DictionaryTagSuggester(ProductTextReader reader) {
        this.reader = reader;
    }

    @Override
    public List<TagSuggestion> suggest(ProductText product) {
        return reader.tagsIn(product.written(), product.kindId()).entrySet().stream()
                .map(found -> new TagSuggestion(found.getKey(), found.getValue()))
                .toList();
    }
}
