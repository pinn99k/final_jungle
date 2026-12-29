package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Question;
import com.tcomuse.broadcast.AiScript.Story;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 기업이 AI에게 방송을 맡기고(R-1001), 빈칸을 채우고, 대본을 고치고 승인한다(R-1004). 켜는 것은 {@link AiBroadcastStarter}다. */
@Service
@Transactional
class AiBroadcastService {

    /** 채운 답 하나. 비워 두면 {@code null}이고, 방송에서 모른다고 말한다. */
    record Answer(String id, String answer) {}

    /** 고칠 것만 채운다. */
    record StoryChange(List<String> examples, Boolean removed) {}

    /** 임시. 화면의 적는 칸도 같은 길이다. */
    private static final int MAX_ANSWER = 200;

    /** 임시. 이야기 하나의 예시를 모두 더한 길이다. */
    private static final int MAX_EXAMPLES = 400;

    private static final Duration FARTHEST = Duration.ofDays(365);

    private static final String PRICE = "{가격}";

    /** "239,000원", "23만 9천 원". */
    private static final Pattern MONEY = Pattern.compile("\\d[\\d,만천백십 ]*원");

    private final BroadcastRepository broadcasts;
    private final BookingStore booking;
    private final BroadcastProductStore products;
    private final AiBroadcastStore store;

    AiBroadcastService(
            BroadcastRepository broadcasts,
            BookingStore booking,
            BroadcastProductStore products,
            AiBroadcastStore store) {
        this.broadcasts = broadcasts;
        this.booking = booking;
        this.products = products;
        this.store = store;
    }

    AiBroadcastResponse entrust(long companyId, UUID requestId, AiBroadcastRequest request) {
        String title = request.title().strip();
        List<Long> productIds = request.productIds();
        // DB는 마이크로초까지만 적는다. 다시 온 요청과 견줄 수 있게 자른다.
        Instant startsAt = request.startsAt().truncatedTo(ChronoUnit.MILLIS);
        // 켜고 끄고 멈추는 사람은 그 기업이다. 같은 요청이 한꺼번에 와도 여기서 차례를 기다린다.
        if (!booking.lockHost(companyId, companyId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "기업을 찾을 수 없습니다.");
        }
        Optional<AiBroadcast> earlier = store.findRequested(companyId, requestId);
        if (earlier.isPresent()) {
            return sameAnswer(companyId, earlier.get(), title, productIds, startsAt);
        }
        checkTime(startsAt);
        if (new HashSet<>(productIds).size() != productIds.size()) {
            throw invalid("같은 상품을 두 번 담을 수 없습니다.");
        }
        if (!booking.ownsAll(companyId, productIds)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        if (booking.hasWaiting(companyId, companyId, title)) {
            throw new BusinessException(ErrorCode.BROADCAST_EXISTS);
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Broadcast broadcast =
                broadcasts.saveAndFlush(new Broadcast(title, companyId, companyId, now));
        booking.addProducts(broadcast.getId(), productIds);
        store.add(broadcast.getId(), companyId, requestId, startsAt, now);
        return respond(broadcast);
    }

    @Transactional(readOnly = true)
    AiBroadcastResponse get(long companyId, long id) {
        return respond(
                broadcasts
                        .findByIdAndHostId(id, companyId)
                        .orElseThrow(AiBroadcastService::missing));
    }

    /** 답을 보내면 AI가 대본을 쓰기 시작한다. */
    AiBroadcastResponse answer(long companyId, long id, List<Answer> answers) {
        Broadcast broadcast = lockWaiting(companyId, id);
        AiBroadcast ai = store.find(id).orElseThrow(AiBroadcastService::missing);
        if (ai.questions() == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "AI가 아직 상품을 읽고 있습니다.");
        }
        List<Question> filled = fill(ai.questions(), answers);
        if (ai.answeredAt() == null) {
            store.answer(id, filled, Instant.now());
        } else if (!filled.equals(ai.questions())) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "이미 답을 보낸 방송입니다.");
        }
        return respond(broadcast);
    }

    AiBroadcastResponse change(long companyId, long id, String storyId, StoryChange change) {
        Broadcast broadcast = lockWaiting(companyId, id);
        AiBroadcast ai = store.find(id).orElseThrow(AiBroadcastService::missing);
        if (ai.step() != AiBroadcast.Step.REVIEWING) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "지금은 대본을 고칠 수 없습니다.");
        }
        List<Story> stories = ai.script().stories();
        if (stories.stream().noneMatch(story -> story.id().equals(storyId))) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "없는 이야기입니다.");
        }
        List<Story> changed =
                stories.stream()
                        .map(story -> story.id().equals(storyId) ? apply(story, change) : story)
                        .toList();
        store.rewrite(id, new AiScript(ai.script().analysis(), changed));
        return respond(broadcast);
    }

    /** 이미 승인한 방송을 다시 승인하면 시작 시각이 바뀐다. */
    AiBroadcastResponse approve(long companyId, long id, Instant startsAt) {
        Broadcast broadcast = lockWaiting(companyId, id);
        AiBroadcast ai = store.find(id).orElseThrow(AiBroadcastService::missing);
        if (ai.script() == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 대본이 없습니다.");
        }
        checkTime(startsAt);
        store.approve(id, startsAt.truncatedTo(ChronoUnit.MILLIS), Instant.now());
        return respond(broadcast);
    }

    private AiBroadcastResponse sameAnswer(
            long companyId,
            AiBroadcast earlier,
            String title,
            List<Long> productIds,
            Instant startsAt) {
        AiBroadcastResponse answer = get(companyId, earlier.broadcastId());
        boolean same =
                answer.title().equals(title)
                        && answer.startsAt().equals(startsAt)
                        && answer.products().stream()
                                .map(AiBroadcastResponse.Product::id)
                                .toList()
                                .equals(productIds);
        if (!same) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return answer;
    }

    private AiBroadcastResponse respond(Broadcast broadcast) {
        AiBroadcast ai = store.find(broadcast.getId()).orElseThrow(AiBroadcastService::missing);
        List<AiBroadcastResponse.Product> shown =
                products.findAll(broadcast.getId()).stream()
                        .map(product ->
                                new AiBroadcastResponse.Product(
                                        product.id(),
                                        product.name(),
                                        product.imageUrl(),
                                        product.price()))
                        .toList();
        return AiBroadcastResponse.of(broadcast, ai, shown);
    }

    /** 남의 방송과 사람이 하는 방송은 없는 방송과 똑같이 답한다. */
    private Broadcast lockWaiting(long companyId, long id) {
        Broadcast broadcast =
                broadcasts
                        .findWithLockByIdAndHostId(id, companyId)
                        .orElseThrow(AiBroadcastService::missing);
        if (broadcast.getStatus() != BroadcastStatus.SCHEDULED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "이미 시작한 방송입니다.");
        }
        return broadcast;
    }

    private static List<Question> fill(List<Question> questions, List<Answer> answers) {
        Set<String> asked = questions.stream().map(Question::id).collect(Collectors.toSet());
        Map<String, String> written = new HashMap<>();
        for (Answer answer : answers) {
            if (!asked.contains(answer.id())) {
                throw invalid("묻지 않은 것에 답했습니다.");
            }
            String text = answer.answer() == null ? "" : tidy(answer.answer());
            if (text.length() > MAX_ANSWER) {
                throw invalid("답은 200자까지 쓸 수 있습니다.");
            }
            written.put(answer.id(), text.isEmpty() ? null : text);
        }
        return questions.stream()
                .map(q -> new Question(q.id(), q.productId(), q.question(), written.get(q.id())))
                .toList();
    }

    private static Story apply(Story story, StoryChange change) {
        Story next = story;
        if (change.examples() != null) {
            next = next.withExamples(checkExamples(story, change.examples()));
        }
        if (change.removed() != null) {
            if (change.removed() && !story.must().isEmpty()) {
                throw invalid("꼭 할 말은 뺄 수 없습니다.");
            }
            next = next.withRemoved(change.removed());
        }
        return next;
    }

    private static List<String> checkExamples(Story story, List<String> examples) {
        List<String> written =
                examples.stream()
                        .filter(Objects::nonNull)
                        .map(AiBroadcastService::tidy)
                        .filter(example -> !example.isEmpty())
                        .toList();
        String all = String.join("\n", written);
        if (written.isEmpty() || all.length() > MAX_EXAMPLES) {
            throw invalid("말투 예시는 1자부터 400자까지 쓸 수 있습니다.");
        }
        // 가격은 상품에만 적는다(R-405). 대본에 적은 숫자는 상품의 가격이 바뀌어도 그대로라 틀린 값을 말하게 된다.
        if (MONEY.matcher(all).find()) {
            throw invalid("가격은 숫자 대신 {가격}이라고 적어 주세요. 방송할 때의 가격이 들어갑니다.");
        }
        if (story.productId() == null && all.contains(PRICE)) {
            throw invalid("상품이 없는 이야기에는 {가격}을 쓸 수 없습니다.");
        }
        return written;
    }

    private static String tidy(String text) {
        return text.replaceAll("\\p{Cntrl}", " ").strip();
    }

    private static void checkTime(Instant startsAt) {
        Instant now = Instant.now();
        if (!startsAt.isAfter(now) || startsAt.isAfter(now.plus(FARTHEST))) {
            throw invalid("시작 시각은 지금부터 1년 안에서 고를 수 있습니다.");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }

    private static BusinessException missing() {
        return new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
    }
}
