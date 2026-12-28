package com.tcomuse.product;

import com.tcomuse.search.ProductTextReader;
import com.tcomuse.search.SearchVocabulary;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

/** 상품을 올리는 기업에게 태그를 권한다(R-827). 권하기만 하고 상품에는 손대지 않는다. */
@Service
class TagSuggestionService {

    static final int MAX_POPULAR = 10;
    static final int MAX_FROM_TEXT = 3;

    private static final String STARTERS = "product/tags-by-kind.yml";

    /** 틀리면 안전 인증이 없는 물건을 아이나 동물에게 쓴다. "어린이 손에 닿지 않게" 같은 주의 글이 많아서 이름에 적혀 있을 때만 읽는다. */
    private static final Set<String> NAME_ONLY = Set.of("아이용", "강아지용", "고양이용");

    /**
     * 법으로 정한 인증이나 기준을 맞춰야 쓸 수 있는 말. 많이 달았어도 버튼으로 권하지 않는다. 글에 적혀 있으면 근거와 함께 권한다.
     *
     * <p>'저칼로리'는 100g에 40kcal(마실 것은 100ml에 20kcal)보다 적어야 한다(식품등의 표시기준의 영양강조표시).
     */
    private static final Set<String> REGULATED = Set.of("유기농", "무농약", "친환경", "저칼로리");

    private final Map<String, List<String>> startersByKind = readStarters();
    private final SearchVocabulary vocabulary;
    private final ProductTextReader reader;

    TagSuggestionService(SearchVocabulary vocabulary, ProductTextReader reader) {
        this.vocabulary = vocabulary;
        this.reader = reader;
    }

    /** 같은 종류의 상품에 많이 단 태그. 그런 상품이 아직 적으면 미리 적어 둔 태그로 채운다. */
    List<String> popular(long kindId) {
        // 뒤에서 뺄 것이 있어도 열 개를 채우게 넉넉히 센다.
        Set<String> tags =
                new LinkedHashSet<>(vocabulary.popularTags(kindId, MAX_POPULAR + REGULATED.size()));
        reader.nameOf(kindId)
                .ifPresent(kind -> tags.addAll(startersByKind.getOrDefault(kind, List.of())));
        tags.retainAll(vocabulary.tagNames());
        tags.removeAll(REGULATED);
        return tags.stream().limit(MAX_POPULAR).toList();
    }

    /** 상품 글에 적혀 있는데 아직 달지 않은 태그. */
    TagSuggestionResponse readFrom(ProductText product) {
        Set<String> already = Set.copyOf(vocabulary.canonicalTags(product.tags()));
        List<TagSuggestion> tags =
                reader.tagsIn(product.written(), product.kindId()).entrySet().stream()
                        .map(found -> new TagSuggestion(found.getKey(), found.getValue()))
                        .filter(found -> !already.contains(found.tag()))
                        .filter(found ->
                                !NAME_ONLY.contains(found.tag()) || isInName(found, product))
                        .limit(MAX_FROM_TEXT)
                        .toList();
        return new TagSuggestionResponse(
                tags, reader.otherKindIn(product.name(), product.kindId()).orElse(null));
    }

    private static boolean isInName(TagSuggestion found, ProductText product) {
        return product.name() != null && product.name().contains(found.evidence());
    }

    static Map<String, List<String>> readStarters() {
        try (InputStream file = new ClassPathResource(STARTERS).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
