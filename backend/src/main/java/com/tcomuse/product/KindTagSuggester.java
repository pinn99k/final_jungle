package com.tcomuse.product;

import com.tcomuse.search.ProductTextReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/** 종류마다 미리 적어 둔 쓰임새를 짐작으로 권한다. 같은 종류에는 늘 같은 것을 권한다. */
@Component
@Order(2)
class KindTagSuggester implements TagSuggester {

    private static final String LIST = "product/uses-by-kind.yml";

    private final Map<String, List<String>> usesByKind = read();
    private final ProductTextReader reader;

    KindTagSuggester(ProductTextReader reader) {
        this.reader = reader;
    }

    @Override
    public List<TagSuggestion> suggest(ProductText product) {
        // 패딩이라도 "겨울용 아님"이라고 적었으면 권하지 않는다.
        Set<String> denied = reader.tagsIn(product.written(), product.kindId()).denied();
        return reader.nameOf(product.kindId()).stream()
                .flatMap(kind -> usesByKind.getOrDefault(kind, List.of()).stream())
                .filter(use -> !denied.contains(use))
                .map(use -> new TagSuggestion(use, null))
                .toList();
    }

    static Map<String, List<String>> read() {
        try (InputStream file = new ClassPathResource(LIST).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
