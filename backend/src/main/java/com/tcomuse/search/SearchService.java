package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.ProductSearchQuery.Hit;
import com.tcomuse.search.ProductSearchQuery.Page;
import com.tcomuse.search.SearchResponse.Live;
import com.tcomuse.search.SearchResponse.Match;
import com.tcomuse.search.SearchResponse.Product;
import com.tcomuse.search.SimilarKinds.Similar;
import com.tcomuse.search.Understood.Front;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
    private final AnswerWords answers;
    private final ProductSearchQuery query;
    private final SimilarKinds similarKinds;
    private final SearchLogStore logs;

    SearchService(
            SearchVocabulary vocabulary,
            AnswerWords answers,
            ProductSearchQuery query,
            SimilarKinds similarKinds,
            SearchLogStore logs) {
        this.vocabulary = vocabulary;
        this.answers = answers;
        this.query = query;
        this.similarKinds = similarKinds;
        this.logs = logs;
    }

    /**
     * @param allRead 손님의 말을 모두 알아듣고 풀지 않은 채 찾았다. 아니면 다 맞아 보여도 비슷한 것이다
     */
    private record Found(Understood wanted, Page page, boolean allRead, boolean withLive) {}

    /**
     * @param after 이어서 찾을 자리. 처음 찾으면 {@link Place#START}다
     */
    SearchResponse search(String sentence, Place after) {
        // 보이지 않는 제어 문자는 DB가 받지 않는다.
        String written = sentence.replaceAll("\\p{Cntrl}", " ").strip();
        if (written.isEmpty() || written.length() > LONGEST_SENTENCE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "찾는 말을 100자까지 적어 주세요.");
        }
        Understood wanted = read(written);
        Optional<Similar> similar = Optional.empty();
        Found found = byTags(wanted, after);
        if (found == null && wanted.kinds().isEmpty() && !wanted.unknown().isEmpty()) {
            similar = similarKinds.find(wanted.phrase());
            found = similar.map(each -> bySimilarKinds(wanted, each, after)).orElse(null);
        }
        if (found == null) {
            found = byKindOnly(wanted, after);
        }
        if (!after.equals(Place.START)) {
            // 이어서 보는 것은 새로 찾은 것이 아니라 기록하지 않는다.
            return answer(null, found, null);
        }
        SearchResponse answer = answer(UUID.randomUUID(), found, live(found));
        logs.add(written, wanted, similar.map(Similar::similarity).orElse(null), answer);
        return answer;
    }

    private Understood read(String sentence) {
        Understood read = SentenceParser.parse(sentence, this::find).withoutConflicts();
        Understood sized = withSizes(read);
        return sized.withNames(vocabulary.usedByProducts(sized.unknown()))
                .withNarrow(sameNarrow(read.narrow()), sameNarrow(read.not().narrow()))
                .withTagWords(answers.with(vocabulary.tagWords(read.allTags(), read.kinds())))
                .withColorWords(vocabulary.colorWords(read.colors()))
                .withFronts(
                        read.fronts().stream().map(front -> front(front, read.kinds())).toList());
    }

    private List<Word> find(Set<String> words) {
        return Stream.concat(vocabulary.find(words).stream(), answers.find(words).stream())
                .toList();
    }

    /** "M 패딩"의 M처럼 모르는 말이 그 종류를 나눠 파는 크기이면 옮긴다. */
    private Understood withSizes(Understood read) {
        if (read.kinds().isEmpty()) {
            return read;
        }
        Set<String> sizes = new LinkedHashSet<>();
        List<String> left = new ArrayList<>();
        for (String word : read.unknown()) {
            Set<String> same = Sizes.of(word);
            if (!same.isEmpty() && vocabulary.hasSize(read.kinds(), same)) {
                sizes.addAll(same);
            } else {
                left.add(word);
            }
        }
        return read.withSizes(List.copyOf(sizes), left);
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
        return new Front(same, longer, answers.answersOf(same));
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
    private Found byTags(Understood wanted, Place after) {
        boolean allRead = wanted.unknown().isEmpty();
        if (wanted.isEmpty()
                || (wanted.kinds().isEmpty() && wanted.names().isEmpty() && !allRead)) {
            return null;
        }
        Page page = query.findProducts(wanted, after);
        if (page.products().isEmpty()) {
            return null;
        }
        // 두꺼운 니트를 찾는데 니트는 있고 두꺼운 것은 없으면, 맞는 것이 아니라 비슷한 것이다.
        boolean exact = allRead && page.products().stream().anyMatch(hit -> fits(hit, wanted));
        return new Found(wanted, page, allRead, exact && !wanted.kinds().isEmpty());
    }

    /**
     * 찾는 것이 맞는지. 노트북 가방을 찾는데 노트북용이 아닌 가방은 비슷한 것이다.
     *
     * <p>한 상품이 모두 맞아야 한다. "방수 노트북 가방"에 방수 등산 가방과 그냥 노트북 가방이 있으면 맞는 것은 없다.
     */
    private static boolean fits(Hit hit, Understood wanted) {
        return hit.narrow() && hit.front() && (wanted.tags().isEmpty() || wanted.hasAnyTag(hit));
    }

    private Found bySimilarKinds(Understood wanted, Similar similar, Place after) {
        if (similar.kindIds().isEmpty()) {
            return null;
        }
        List<String> narrow = similar.narrow() == null ? List.of() : List.of(similar.narrow());
        Understood kinds = wanted.withKinds(similar.kindIds(), sameNarrow(narrow));
        Page page = query.findProducts(kinds, after);
        return page.products().isEmpty()
                ? byKindOnly(kinds, after)
                : new Found(kinds, page, false, similar.sure());
    }

    /** 색이나 가격까지 맞는 것이 없으면 같은 종류를 비슷한 것으로 보여 준다. 방송은 틀지 않는다. */
    private Found byKindOnly(Understood wanted, Place after) {
        if (wanted.kinds().isEmpty()) {
            return null;
        }
        Understood kinds = wanted.onlyKinds();
        Page page = query.findProducts(kinds, after);
        return page.products().isEmpty() ? null : new Found(kinds, page, false, false);
    }

    private static SearchResponse answer(UUID id, Found found, Live live) {
        if (found == null) {
            return new SearchResponse(id, Match.NONE, null, List.of(), null);
        }
        List<Product> products =
                found.page().products().stream().map(hit -> product(hit, found)).toList();
        boolean allSimilar = products.stream().allMatch(Product::similar);
        Place next = found.page().next();
        return new SearchResponse(
                id,
                allSimilar ? Match.SIMILAR : Match.EXACT,
                live,
                products,
                next == null ? null : next.toString());
    }

    private Live live(Found found) {
        if (found == null || !found.withLive()) {
            return null;
        }
        return query.findLive(found.wanted())
                .map(hit ->
                        new Live(
                                hit.product().broadcastId(),
                                hit.title(),
                                hit.hostNickname(),
                                hit.playbackUrl(),
                                product(hit.product(), found)))
                .orElse(null);
    }

    private static Product product(Hit hit, Found found) {
        boolean similar = !found.allRead() || !fits(hit, found.wanted());
        return new Product(
                hit.id(),
                hit.name(),
                hit.imageUrl(),
                hit.price(),
                hit.soldOut(),
                similar,
                Reason.of(hit, found.wanted(), similar),
                hit.broadcastId());
    }
}
