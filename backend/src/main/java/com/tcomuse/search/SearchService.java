package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.Place.Way;
import com.tcomuse.search.ProductSearchQuery.Hit;
import com.tcomuse.search.ProductSearchQuery.Page;
import com.tcomuse.search.SearchResponse.Live;
import com.tcomuse.search.SearchResponse.Match;
import com.tcomuse.search.SearchResponse.Product;
import com.tcomuse.search.Understood.Front;
import com.tcomuse.search.Understood.Opposite;
import com.tcomuse.search.Word.Meaning;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 문장으로 상품과 방송을 찾는다(R-101, R-103, R-104, R-106).
 *
 * <p>찾을 때는 AI를 부르지 않고 사전과 상품의 태그, 이름, 정보만 본다. 방송은 맞다고 볼 때만 준다.
 */
@Service
class SearchService {

    private final SearchVocabulary vocabulary;
    private final AnswerWords answers;
    private final ProductSearchQuery query;
    private final BroadcastSearchQuery broadcasts;
    private final SearchLogStore logs;

    SearchService(
            SearchVocabulary vocabulary,
            AnswerWords answers,
            ProductSearchQuery query,
            BroadcastSearchQuery broadcasts,
            SearchLogStore logs) {
        this.vocabulary = vocabulary;
        this.answers = answers;
        this.query = query;
        this.broadcasts = broadcasts;
        this.logs = logs;
    }

    /**
     * @param wished {@code wanted}에서 푼 것까지 든 말. 푼 것이 없으면 {@code wanted}와 같다
     * @param allRead 손님의 말을 모두 알아듣고 풀지 않은 채 찾았다. 아니면 다 맞아 보여도 비슷한 것이다
     */
    private record Found(
            Understood wanted, Understood wished, Page page, boolean allRead, boolean withLive) {}

    /**
     * @param after 이어서 찾을 자리. 처음 찾으면 {@link Place#START}다
     */
    SearchResponse search(Said said, Chosen chosen, Place after) {
        Understood wanted = read(said);
        if (!after.equals(Place.START)) {
            return answer(null, wanted, chosen, more(wanted, chosen, after), null, false);
        }
        Found found = byTags(wanted, chosen, after);
        if (found == null) {
            found = byKindOnly(wanted, chosen, Place.startOf(Way.KIND));
        }
        if (found == null) {
            found = byNameOnly(wanted, chosen);
        }
        // 이어서 보거나 순서와 가격만 바꾼 것은 새로 찾은 것이 아니라 기록하지 않는다.
        UUID id = chosen.equals(Chosen.NOTHING) ? UUID.randomUUID() : null;
        SearchResponse answer = answer(id, wanted, chosen, found, live(found, chosen), true);
        if (id != null) {
            logs.add(said, wanted, answer);
        }
        return answer;
    }

    /** 말에 맞는 상품을 팔거나, 제목이나 쇼호스트의 이름이 그 말인 방송(R-109). 가격은 상품에만 거는 조건이라 보지 않는다. */
    List<FoundBroadcast> broadcasts(Said said) {
        Understood wanted = read(said).withoutPrice();
        boolean canTrust = wanted.unknown().isEmpty() && canFind(wanted);
        return broadcasts.find(canTrust ? wanted : null, wanted.not().allergens(), said);
    }

    /** 처음에 찾은 방법으로만 이어서 찾는다. 그사이 남은 상품이 품절되거나 사라졌다고 다음 방법으로 넘어가면, 앞에서 본 상품이 비슷한 것으로 또 나온다. */
    private Found more(Understood wanted, Chosen chosen, Place after) {
        return switch (after.way()) {
            case TAGS -> byTags(wanted, chosen, after);
            case KIND -> byKindOnly(wanted, chosen, after);
            case NAME -> byName(wanted, names(wanted), chosen, after);
        };
    }

    /** 종류를 모르면 적은 그대로 먼저 찾고("매트"), 그런 상품이 없을 때만 어느 분야든 그 말의 뜻으로 찾는다("촉촉한"). */
    private Understood read(Said said) {
        Understood read = read(said, false);
        if (!read.kinds().isEmpty() || canFind(read)) {
            return read;
        }
        Understood wide = read(said, true);
        // "아이스팩"을 '아이스'와 마스크팩으로 자른 것은 믿지 않는다.
        return wide.kinds().isEmpty() ? wide : read;
    }

    private Understood parse(Said sentence, boolean anyDomain) {
        Understood read =
                SentenceParser.parse(sentence.first(), this::find, anyDomain).withoutConflicts();
        List<Long> kinds = read.kinds();
        for (String each : sentence.more()) {
            SentenceParser.More said =
                    SentenceParser.parseMore(each, read.kindWords(), this::find, anyDomain);
            Understood more = said.read().withoutConflicts();
            // "의자" 뒤에 "캠핑"이면 의자와 캠핑의자를 모두 찾는 것이 아니라 캠핑의자만 찾는다.
            if (said.withKind() && !more.kinds().isEmpty() && !more.kinds().equals(kinds)) {
                read = read.withKindOf(more);
                kinds = more.kinds();
            }
            read = read.and(more, kinds);
            if (kinds.isEmpty()) {
                kinds = more.kinds();
            }
        }
        return read;
    }

    private Understood read(Said said, boolean anyDomain) {
        Understood read = parse(said, anyDomain);
        String sentence = said.joined();
        Understood sized = withSizes(read);
        Understood split = withNames(sized, sentence).withOpposite(opposite(read));
        Understood named = canFind(split) ? split : byWritten(split, sentence);
        // 종류의 일부("강아지옷")를 대신하는 태그('강아지용')도 뜻이 같은 말로 넓혀 둔다.
        List<String> tags =
                Stream.concat(named.allTags().stream(), answers.tagsOf(named.allNarrow()).stream())
                        .toList();
        return named.withNarrow(sameNarrow(read.narrow()), sameNarrow(read.not().narrow()))
                .withTagWords(answers.with(vocabulary.tagWords(tags, read.kinds())))
                .withColorWords(vocabulary.colorWords(named.colors()))
                .withFronts(
                        read.fronts().stream().map(front -> front(front, read.kinds())).toList());
    }

    /**
     * 모르는 말 가운데 그 종류의 상품에 적혀 있는 것을 찾는 말로 옮긴다. "법랑냄비"는 모르는 '법랑'과 '냄비'로 읽지만, 기업이 "법랑냄비"를 태그로 달았으면 그
     * 상품을 찾는다.
     */
    private Understood withNames(Understood read, String sentence) {
        List<String> asked =
                read.unknown().stream()
                        .filter(word -> !read.not().unknown().contains(word))
                        .toList();
        // 종류를 모를 때 적은 그대로 찾는 것은 byWritten이 한다.
        Map<String, String> whole = read.kinds().isEmpty() ? Map.of() : whole(asked, sentence);
        List<String> used =
                vocabulary.usedByProducts(
                        Stream.concat(asked.stream(), whole.values().stream()).toList(),
                        read.kinds(),
                        read.kindWords());
        Map<String, String> found = new LinkedHashMap<>();
        Set<String> rests = new HashSet<>();
        for (String word : asked) {
            if (used.contains(whole.get(word))) {
                found.put(word, whole.get(word));
                rests.add(whole.get(word).substring(word.length()));
            } else if (used.contains(word)) {
                found.put(word, word);
            }
        }
        // "반투명"을 찾았으면 '투명'은 찾는 색이 아니다.
        Set<String> cut =
                find(rests).stream()
                        .filter(word -> word.meaning() != Meaning.KIND)
                        .map(Word::value)
                        .collect(Collectors.toSet());
        return read.withNames(found, cut);
    }

    /** 모르는 말로 시작하는 낱말 전체. 띄어 썼으면 다음 낱말과 이은 것이다. "법랑 냄비"의 "법랑"도 "법랑냄비"다. */
    private static Map<String, String> whole(List<String> words, String sentence) {
        String[] tokens = SentenceParser.tidy(sentence).split(" ");
        Map<String, String> whole = new HashMap<>();
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            String joined = i + 1 < tokens.length ? token + tokens[i + 1] : token;
            words.stream()
                    .filter(token::startsWith)
                    .forEach(word -> whole.put(word, token.equals(word) ? joined : token));
        }
        return whole;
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
        if (asked.stream().anyMatch(SentenceParser::isNegation)
                || !read.not().allergens().isEmpty()) {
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

    private Found byTags(Understood wanted, Chosen chosen, Place after) {
        boolean allRead = wanted.unknown().isEmpty();
        if (!canFind(wanted)) {
            return null;
        }
        Page page = query.findProducts(wanted, wanted, chosen, after);
        if (page.products().isEmpty()) {
            return null;
        }
        // 두꺼운 니트를 찾는데 니트는 있고 두꺼운 것은 없으면, 맞는 것이 아니라 비슷한 것이다.
        boolean exact = allRead && page.products().stream().anyMatch(hit -> fits(hit, wanted));
        return new Found(wanted, wanted, page, allRead, exact && !wanted.kinds().isEmpty());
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

    /** 색이나 가격까지 맞는 것이 없으면 같은 종류를 비슷한 것으로 보여 준다. 가격과 크기, 그다음 색이 맞는 것이 앞에 온다. 방송은 틀지 않는다. */
    private Found byKindOnly(Understood wanted, Chosen chosen, Place after) {
        if (wanted.kinds().isEmpty()) {
            return null;
        }
        Understood kinds = wanted.onlyKinds();
        Page page = query.findProducts(kinds, wanted, chosen, after);
        return page.products().isEmpty() ? null : new Found(kinds, wanted, page, false, false);
    }

    /** 그 종류의 상품이 하나도 없으면 이름에 그 말이 있는 다른 종류를 비슷한 것으로 보여 준다. "반팔"에 '반팔 셔츠'다. */
    private Found byNameOnly(Understood wanted, Chosen chosen) {
        List<List<String>> names = names(wanted);
        for (int word = 0; word < names.size(); word++) {
            Found found = byName(wanted, names, chosen, Place.startOf(Way.NAME, word));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private Found byName(Understood wanted, List<List<String>> names, Chosen chosen, Place after) {
        if (after.word() >= names.size()) {
            // 그사이 종류의 이름을 고쳤다.
            return null;
        }
        Understood named = wanted.onlyNames(names.get(after.word()));
        Page page = query.findProducts(named, named, chosen, after);
        return page.products().isEmpty() ? null : new Found(named, named, page, false, false);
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

    private static SearchResponse answer(
            UUID id, Understood wanted, Chosen chosen, Found found, Live live, boolean first) {
        // 버튼으로 고른 가격 때문에 없는 것을 재료 때문이라고 하지 않는다.
        boolean byPrice = chosen.minPrice() != null || chosen.maxPrice() != null;
        String caution = first ? Reason.caution(wanted, found != null || byPrice) : null;
        if (found == null) {
            return new SearchResponse(id, Match.NONE, null, null, caution, null, List.of(), null);
        }
        List<Product> products =
                found.page().products().stream().map(hit -> product(hit, found)).toList();
        boolean allSimilar = products.stream().allMatch(Product::similar);
        Place next = found.page().next();
        return new SearchResponse(
                id,
                allSimilar ? Match.SIMILAR : Match.EXACT,
                first ? Reason.ignored(found.wanted()) : null,
                first ? Reason.missing(found.wanted(), found.page().products().getFirst()) : null,
                caution,
                live,
                products,
                next == null ? null : next.toString());
    }

    private Live live(Found found, Chosen chosen) {
        if (found == null || !found.withLive()) {
            return null;
        }
        return query.findLive(found.wanted(), chosen)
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
                Reason.of(hit, found.wanted(), found.wished().colors(), similar),
                hit.broadcastId());
    }
}
