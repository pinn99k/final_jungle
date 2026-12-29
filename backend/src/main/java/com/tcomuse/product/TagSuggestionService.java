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
     * 법으로 정한 인증이나 기준을 맞춰야 쓸 수 있는 말. 많이 달았어도 버튼으로 권하지 않는다. 글에 그 말이 그대로 적혀 있을 때만 근거와 함께 권한다.
     *
     * <p>'저칼로리'는 100g에 40kcal(마실 것은 100ml에 20kcal)보다 적어야 한다(식품등의 표시기준의 영양강조표시). '미백', '주름개선'은 심사받은
     * 기능성화장품만, '면역력', '눈건강'은 기능을 인정받은 건강기능식품만 쓸 수 있다. '안전화'는 안전인증을 받은 신발이고, '방충', '모기'는 승인받은 살생물제품이
     * 말할 수 있는 효과다. '국내제작'은 원산지를 말하는 것이다.
     */
    private static final Set<String> REGULATED =
            Set.of(
                    "유기농", "무농약", "친환경", "저칼로리", "무염", "저염", "무가당", "무첨가", "무방부제", "글루텐프리", "락토프리",
                    "무카페인", "디카페인", "비건식품", "고단백", "저지방", "식이섬유", "미백", "주름개선", "탈모케어", "트러블케어",
                    "비건", "무알콜", "무파라벤", "면역력", "피로회복", "장건강", "눈건강", "관절건강", "혈행개선", "체지방감소", "수면",
                    "근육통", "자세교정", "항균", "국내제작", "안전화", "혈액순환", "방충", "모기");

    private final Map<String, List<String>> startersByKind = readStarters();
    private final SearchVocabulary vocabulary;
    private final ProductTextReader reader;

    TagSuggestionService(SearchVocabulary vocabulary, ProductTextReader reader) {
        this.vocabulary = vocabulary;
        this.reader = reader;
    }

    /** 같은 종류의 상품에 많이 단 태그. 그런 상품이 아직 적으면 미리 적어 둔 태그로 채운다. */
    List<String> popular(long kindId) {
        Set<String> tags = new LinkedHashSet<>(vocabulary.popularTags(kindId));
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
                        .filter(found -> !REGULATED.contains(found.tag()) || isWritten(found))
                        .limit(MAX_FROM_TEXT)
                        .toList();
        return new TagSuggestionResponse(
                tags, reader.otherKindIn(product.name(), product.kindId()).orElse(null));
    }

    private static boolean isInName(TagSuggestion found, ProductText product) {
        return product.name() != null && product.name().contains(found.evidence());
    }

    /** "톤업 크림"에 '미백'을 권하지 않는다. 뜻이 비슷한 말이 아니라 그 말이 적혀 있어야 한다. */
    private static boolean isWritten(TagSuggestion found) {
        return found.evidence().replace(" ", "").contains(found.tag());
    }

    static Map<String, List<String>> readStarters() {
        try (InputStream file = new ClassPathResource(STARTERS).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
