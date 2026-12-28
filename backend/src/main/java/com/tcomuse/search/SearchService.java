package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.ProductSearchQuery.Hit;
import com.tcomuse.search.SearchResponse.Live;
import com.tcomuse.search.SearchResponse.Match;
import com.tcomuse.search.SearchResponse.Product;
import com.tcomuse.search.SimilarKinds.Similar;
import com.tcomuse.search.Understood.Front;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 문장으로 상품과 방송을 찾는다(R-101, R-103, R-104, R-106).
 *
 * <p>태그로 먼저 찾고, 종류를 모르는 말일 때만 뜻이 비슷한 종류로 다시 찾는다. 방송은 맞다고 볼 때만 준다.
 */
@Service
class SearchService {

    static final int LONGEST_SENTENCE = 100;

    private final SearchVocabulary vocabulary;
    private final ProductSearchQuery query;
    private final SimilarKinds similarKinds;
    private final SearchLogStore logs;

    SearchService(
            SearchVocabulary vocabulary,
            ProductSearchQuery query,
            SimilarKinds similarKinds,
            SearchLogStore logs) {
        this.vocabulary = vocabulary;
        this.query = query;
        this.similarKinds = similarKinds;
        this.logs = logs;
    }

    private record Found(Match match, Understood wanted, List<Hit> products, boolean withLive) {}

    SearchResponse search(String sentence) {
        // 보이지 않는 제어 문자는 DB가 받지 않는다.
        String written = sentence.replaceAll("\\p{Cntrl}", " ").strip();
        if (written.isEmpty() || written.length() > LONGEST_SENTENCE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "찾는 말을 100자까지 적어 주세요.");
        }
        Understood read = SentenceParser.parse(written, vocabulary::find).withoutConflicts();
        Understood wanted =
                read.withNames(vocabulary.usedByProducts(read.unknown()))
                        .withNarrow(sameNarrow(read.narrow()), sameNarrow(read.not().narrow()))
                        .withTagWords(vocabulary.tagWords(read.allTags(), read.kinds()))
                        .withFronts(
                                read.fronts().stream()
                                        .map(front -> front(front, read.kinds()))
                                        .toList());

        Optional<Similar> similar = Optional.empty();
        Found found = byTags(wanted);
        if (found == null && wanted.kinds().isEmpty() && !wanted.unknown().isEmpty()) {
            similar = similarKinds.find(wanted.phrase());
            found = similar.map(each -> bySimilarKinds(wanted, each)).orElse(null);
        }
        if (found == null) {
            found = byKindOnly(wanted);
        }
        SearchResponse answer =
                found == null
                        ? new SearchResponse(UUID.randomUUID(), Match.NONE, null, List.of())
                        : answer(found);
        logs.add(written, wanted, similar.map(Similar::similarity).orElse(null), answer);
        return answer;
    }

    private Front front(Front read, List<Long> kinds) {
        List<String> same = vocabulary.sameKind(read.same().getFirst());
        if (same.isEmpty()) {
            // 문장을 읽은 뒤에 그 말을 사전에서 껐다.
            same = read.same();
        }
        // "설탕 쿠키"를 찾는데 '무설탕'을 단 쿠키가 맞지 않게 한다.
        List<String> longer =
                Stream.concat(
                                vocabulary.longerKinds(same, kinds).stream(),
                                same.stream().map(word -> "무" + word))
                        .toList();
        return new Front(same, longer);
    }

    private List<String> sameNarrow(List<String> narrow) {
        return narrow.stream()
                .flatMap(word ->
                        Stream.concat(Stream.of(word), vocabulary.sameNarrow(word).stream()))
                .distinct()
                .toList();
    }

    void choose(UUID id, long broadcastId) {
        if (!logs.choose(id, broadcastId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    /** 종류를 모르고 모르는 말도 남았으면 넘긴다. "커피 담아 다닐 컵"에서 컵을 모르면 태그만으로는 엉뚱한 상품이 나온다. */
    private Found byTags(Understood wanted) {
        boolean allRead = wanted.unknown().isEmpty();
        if (wanted.isEmpty()
                || (wanted.kinds().isEmpty() && wanted.names().isEmpty() && !allRead)) {
            return null;
        }
        List<Hit> products = query.findProducts(wanted);
        if (products.isEmpty()) {
            return null;
        }
        // 딸기를 찾는데 딸기가 있으면 다른 과일은 빼고, 없으면 다른 과일을 비슷한 것으로 준다.
        List<Hit> narrowed = products.stream().filter(Hit::narrow).toList();
        if (!narrowed.isEmpty()) {
            products = narrowed;
        }
        // 두꺼운 니트를 찾는데 니트는 있고 두꺼운 것은 없으면, 맞는 것이 아니라 비슷한 것이다. 노트북 가방을 찾는데 노트북용이 아닌 가방뿐일 때도 그렇다.
        // 한 상품이 둘 다 맞아야 한다. "방수 노트북 가방"에 방수 등산 가방과 그냥 노트북 가방이 있으면 맞는 것은 없다.
        boolean anyMatch =
                products.stream()
                        .filter(Hit::front)
                        .anyMatch(hit -> wanted.tags().isEmpty() || wanted.hasAnyTag(hit));
        boolean exact = allRead && anyMatch && !narrowed.isEmpty();
        return new Found(
                exact ? Match.EXACT : Match.SIMILAR,
                wanted,
                products,
                exact && !wanted.kinds().isEmpty());
    }

    private Found bySimilarKinds(Understood wanted, Similar similar) {
        if (similar.kindIds().isEmpty()) {
            return null;
        }
        List<String> narrow = similar.narrow() == null ? List.of() : List.of(similar.narrow());
        Understood kinds = wanted.withKinds(similar.kindIds(), sameNarrow(narrow));
        List<Hit> products = query.findProducts(kinds);
        return products.isEmpty()
                ? byKindOnly(kinds)
                : new Found(Match.SIMILAR, kinds, products, similar.sure());
    }

    /** 색이나 가격까지 맞는 것이 없으면 같은 종류를 비슷한 것으로 보여 준다. 방송은 틀지 않는다. */
    private Found byKindOnly(Understood wanted) {
        if (wanted.kinds().isEmpty()) {
            return null;
        }
        Understood kinds = wanted.onlyKinds();
        List<Hit> products = query.findProducts(kinds);
        return products.isEmpty() ? null : new Found(Match.SIMILAR, kinds, products, false);
    }

    private SearchResponse answer(Found found) {
        boolean similar = found.match() == Match.SIMILAR;
        Live live =
                found.withLive()
                        ? query.findLive(found.wanted())
                                .map(hit ->
                                        new Live(
                                                hit.product().broadcastId(),
                                                hit.title(),
                                                hit.hostNickname(),
                                                hit.playbackUrl(),
                                                product(hit.product(), found.wanted(), similar)))
                                .orElse(null)
                        : null;
        return new SearchResponse(
                UUID.randomUUID(),
                found.match(),
                live,
                found.products().stream()
                        .map(hit -> product(hit, found.wanted(), similar))
                        .toList());
    }

    private static Product product(Hit hit, Understood wanted, boolean allSimilar) {
        // 노트북 가방이 있어도 나머지 가방은 비슷한 것이다.
        boolean similar = allSimilar || !hit.front();
        return new Product(
                hit.id(),
                hit.name(),
                hit.imageUrl(),
                hit.price(),
                hit.soldOut(),
                similar,
                Reason.of(hit, wanted, similar),
                hit.broadcastId());
    }
}
