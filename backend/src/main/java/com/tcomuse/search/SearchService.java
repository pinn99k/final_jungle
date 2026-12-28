package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.Place.Way;
import com.tcomuse.search.ProductSearchQuery.Hit;
import com.tcomuse.search.ProductSearchQuery.Page;
import com.tcomuse.search.SearchResponse.Live;
import com.tcomuse.search.SearchResponse.Match;
import com.tcomuse.search.SearchResponse.Product;
import com.tcomuse.search.SimilarKinds.Similar;
import com.tcomuse.search.Understood.Front;
import com.tcomuse.search.Understood.Opposite;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
        if (!after.equals(Place.START)) {
            // 이어서 보는 것은 새로 찾은 것이 아니라 기록하지 않는다.
            return answer(null, more(wanted, after), null);
        }
        Optional<Similar> similar = Optional.empty();
        Found found = byTags(wanted, after);
        if (found == null && wanted.kinds().isEmpty() && !wanted.unknown().isEmpty()) {
            similar = similarKinds.find(wanted.phrase());
            found = similar.map(each -> bySimilarKinds(wanted, each)).orElse(null);
        }
        if (found == null) {
            found = byKindOnly(wanted, Place.startOf(Way.KIND));
        }
        if (found == null) {
            found = byNameOnly(wanted);
        }
        SearchResponse answer = answer(UUID.randomUUID(), found, live(found));
        logs.add(written, wanted, similar.map(Similar::similarity).orElse(null), answer);
        return answer;
    }

    /** 처음에 찾은 방법으로만 이어서 찾는다. 그사이 남은 상품이 품절되거나 사라졌다고 다음 방법으로 넘어가면, 앞에서 본 상품이 비슷한 것으로 또 나온다. */
    private Found more(Understood wanted, Place after) {
        return switch (after.way()) {
            case TAGS -> byTags(wanted, after);
            case SIMILAR, SIMILAR_KIND -> {
                // 이번에 답을 못 받았다고 빈 목록을 주면 남은 상품이 없는 것처럼 보인다.
                Similar similar =
                        similarKinds
                                .find(wanted.phrase())
                                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_ERROR));
                yield after.way() == Way.SIMILAR
                        ? bySimilarKinds(wanted, similar, after)
                        : byKindOnly(withKinds(wanted, similar), after);
            }
            case KIND -> byKindOnly(wanted, after);
            case NAME -> byName(wanted, names(wanted), after);
        };
    }

    private Understood read(String sentence) {
        Understood read = SentenceParser.parse(sentence, this::find).withoutConflicts();
        Understood sized = withSizes(read);
        Understood split =
                sized.withNames(
                                vocabulary.usedByProducts(
                                        sized.unknown().stream()
                                                .filter(word ->
                                                        !read.not().unknown().contains(word))
                                                .toList(),
                                        read.kinds(),
                                        read.kindWords()))
                        .withOpposite(opposite(read));
        Understood named = canFind(split) ? split : byWritten(split, sentence);
        // 종류의 일부("강아지옷")를 대신하는 태그('강아지용')도 뜻이 같은 말로 넓혀 둔다.
        List<String> tags =
                Stream.concat(named.allTags().stream(), answers.tagsOf(named.allNarrow()).stream())
                        .toList();
        return named.withNarrow(sameNarrow(read.narrow()), sameNarrow(read.not().narrow()))
                .withTagWords(answers.with(vocabulary.tagWords(tags, read.kinds())))
                .withColorWords(vocabulary.colorWords(read.colors()))
                .withFronts(
                        read.fronts().stream().map(front -> front(front, read.kinds())).toList());
    }

    /** 종류를 모르고 모르는 말도 남았으면 찾지 않는다. "커피 담아 다닐 컵"에서 컵을 모르면 태그만으로는 엉뚱한 상품이 나온다. */
    private static boolean canFind(Understood wanted) {
        return !wanted.isEmpty()
                && !(wanted.kinds().isEmpty()
                        && wanted.names().isEmpty()
                        && !wanted.unknown().isEmpty());
    }

    /**
     * 잘라 읽어서는 찾을 것이 없지만, 적은 낱말이 그대로 상품의 이름이나 태그에 있으면 그 낱말로 찾는다. "반투명"은 모르는 '반'과 '투명'이고 "거실"은 찾는 데
     * 쓰지 않는 말이지만, 기업은 태그로 단다.
     */
    private Understood byWritten(Understood read, String sentence) {
        Map<Boolean, List<String>> words =
                Stream.of(SentenceParser.tidy(sentence).split(" "))
                        .distinct()
                        .collect(Collectors.partitioningBy(SentenceParser::isFiller));
        List<String> asked = words.get(false);
        if (asked.stream().anyMatch(SentenceParser::isNegation)) {
            return read;
        }
        List<String> used =
                asked.isEmpty()
                        // "인기", "추천"은 이름에 흔해서 태그로 단 것만 본다.
                        ? vocabulary.usedAsTags(words.get(true))
                        : vocabulary.usedByProducts(asked, List.of(), List.of());
        if (used.isEmpty() || used.size() < asked.size()) {
            return read;
        }
        return read.onlyNames(used).withSizes(List.of(), List.of());
    }

    private Opposite opposite(Understood read) {
        Map<String, String> tags = new HashMap<>();
        for (String tag : read.tags()) {
            answers.oppositeOf(tag)
                    .filter(opposite -> !read.tags().contains(opposite))
                    .ifPresent(opposite -> tags.put(tag, opposite));
        }
        List<String> narrow =
                read.narrow().stream().flatMap(word -> answers.oppositeOf(word).stream()).toList();
        return new Opposite(sameNarrow(narrow), tags);
    }

    private List<Word> find(Set<String> words) {
        return concat(vocabulary.find(words), answers.find(words));
    }

    private static <T> List<T> concat(List<T> some, List<T> others) {
        return Stream.concat(some.stream(), others.stream()).toList();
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
            if (!same.isEmpty()
                    && !read.not().unknown().contains(word)
                    && vocabulary.hasSize(read.kinds(), same)) {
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
        return new Front(same, vocabulary.longerKinds(same, kinds), answers.answersOf(same));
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

    private Found byTags(Understood wanted, Place after) {
        boolean allRead = wanted.unknown().isEmpty();
        if (!canFind(wanted)) {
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
        return hit.narrow()
                && hit.front()
                && hit.opposite() == null
                && (wanted.tags().isEmpty() || wanted.hasAnyTag(hit));
    }

    private Found bySimilarKinds(Understood wanted, Similar similar) {
        Found found = bySimilarKinds(wanted, similar, Place.startOf(Way.SIMILAR));
        return found != null
                ? found
                : byKindOnly(withKinds(wanted, similar), Place.startOf(Way.SIMILAR_KIND));
    }

    private Found bySimilarKinds(Understood wanted, Similar similar, Place after) {
        if (similar.kindIds().isEmpty()) {
            return null;
        }
        Understood kinds = withKinds(wanted, similar);
        Page page = query.findProducts(kinds, after);
        return page.products().isEmpty() ? null : new Found(kinds, page, false, similar.sure());
    }

    private Understood withKinds(Understood wanted, Similar similar) {
        List<String> narrow = similar.narrow() == null ? List.of() : List.of(similar.narrow());
        return wanted.withKinds(similar.kindIds(), sameNarrow(narrow));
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

    /** 그 종류의 상품이 하나도 없으면 이름에 그 말이 있는 다른 종류를 비슷한 것으로 보여 준다. "반팔"에 '반팔 셔츠'다. */
    private Found byNameOnly(Understood wanted) {
        List<List<String>> names = names(wanted);
        for (int word = 0; word < names.size(); word++) {
            Found found = byName(wanted, names, Place.startOf(Way.NAME, word));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private Found byName(Understood wanted, List<List<String>> names, Place after) {
        if (after.word() >= names.size()) {
            // 그사이 종류의 이름을 고쳤다.
            return null;
        }
        Understood named = wanted.onlyNames(names.get(after.word()));
        Page page = query.findProducts(named, after);
        return page.products().isEmpty() ? null : new Found(named, page, false, false);
    }

    /** 띄어 쓴 이름도 찾는다. "고양이 화장실"을 붙여서만 찾으면 '후드형 고양이 화장실'이 안 나온다. */
    private List<List<String>> names(Understood wanted) {
        return Stream.concat(
                        Stream.of(List.of(String.join("", wanted.kindWords())), wanted.kindWords()),
                        Stream.concat(
                                        wanted.narrow().stream(),
                                        vocabulary.kindNames(wanted.kinds()).stream())
                                .map(List::of))
                .filter(words ->
                        !words.isEmpty() && words.stream().noneMatch(SearchService::isBroken))
                .distinct()
                .toList();
    }

    private static boolean isBroken(String word) {
        return word.isEmpty() || word.contains(" ");
    }

    private static SearchResponse answer(UUID id, Found found, Live live) {
        if (found == null) {
            return new SearchResponse(id, Match.NONE, null, null, null, List.of(), null);
        }
        List<Product> products =
                found.page().products().stream().map(hit -> product(hit, found)).toList();
        boolean allSimilar = products.stream().allMatch(Product::similar);
        Place next = found.page().next();
        boolean first = id != null;
        return new SearchResponse(
                id,
                allSimilar ? Match.SIMILAR : Match.EXACT,
                first ? Reason.ignored(found.wanted()) : null,
                first ? Reason.missing(found.wanted(), found.page().products().getFirst()) : null,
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
                hit.opposite() != null,
                Reason.of(hit, found.wanted(), similar),
                hit.broadcastId());
    }
}
