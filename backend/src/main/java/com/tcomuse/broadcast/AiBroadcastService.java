package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Question;
import com.tcomuse.broadcast.AiScript.Story;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.product.ProductFaqStore;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 기업이 AI에게 방송을 맡기고(R-1001), 빈칸을 채우고, 대본을 고치고 승인한다(R-1004). 켜는 것은 {@link AiBroadcastStarter}다. */
@Service
@Transactional
class AiBroadcastService {

    /** 채운 답 하나. 비워 두면 {@code null}이고, 방송에서 모른다고 말한다. 전에 적은 답을 비우면 지운다. */
    record Answer(String id, String answer) {}

    /** 고칠 것만 채운다. */
    record StoryChange(List<String> examples, Boolean removed) {}

    /** 임시. 화면의 적는 칸도 같은 길이다. */
    private static final int MAX_ANSWER = 200;

    private static final Duration FARTHEST = Duration.ofDays(365);

    private static final DateTimeFormatter KOREAN_TIME =
            DateTimeFormatter.ofPattern("M월 d일 a h:mm", Locale.KOREAN)
                    .withZone(ZoneId.of("Asia/Seoul"));

    private final BroadcastRepository broadcasts;
    private final BookingStore booking;
    private final BroadcastProductStore products;
    private final BroadcastVideoStore videos;
    private final AiBroadcastStore store;
    private final Duration leadTime;
    private final ProductFaqStore faqs;

    AiBroadcastService(
            BroadcastRepository broadcasts,
            BookingStore booking,
            BroadcastProductStore products,
            BroadcastVideoStore videos,
            AiBroadcastStore store,
            @Value("${app.ai-broadcast.lead-time}") Duration leadTime,
            ProductFaqStore faqs) {
        this.broadcasts = broadcasts;
        this.booking = booking;
        this.products = products;
        this.videos = videos;
        this.store = store;
        // 빈 값이면 null로 들어와 맡길 때마다 500이 난다. 켤 때 멈춘다.
        this.leadTime = Objects.requireNonNull(leadTime, "AI_BROADCAST_LEAD_TIME");
        this.faqs = faqs;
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
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        checkTime(startsAt, now, now);
        if (new HashSet<>(productIds).size() != productIds.size()) {
            throw invalid("같은 상품을 두 번 담을 수 없습니다.");
        }
        if (!booking.lockProducts(companyId, productIds)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        if (booking.hasWaiting(companyId, companyId, title)) {
            throw new BusinessException(ErrorCode.BROADCAST_EXISTS);
        }
        Broadcast broadcast =
                broadcasts.saveAndFlush(new Broadcast(title, companyId, companyId, now, true));
        booking.addProducts(broadcast.getId(), productIds);
        store.add(broadcast.getId(), companyId, requestId, startsAt, now);
        return respond(broadcast);
    }

    @Transactional(readOnly = true)
    AiBroadcastResponse get(long companyId, long id) {
        return respond(
                broadcasts
                        .findByIdAndHostId(id, companyId)
                        .filter(broadcast -> !broadcast.isTrial())
                        .orElseThrow(AiBroadcastService::missing));
    }

    /** 답을 보내면 AI가 대본을 쓰기 시작한다. 적은 답은 상품마다 모아 다음 방송에도 쓴다(R-408). */
    AiBroadcastResponse answer(long companyId, long id, List<Answer> answers) {
        Broadcast broadcast = lockWaiting(companyId, id);
        AiBroadcast ai = store.find(id).orElseThrow(AiBroadcastService::missing);
        if (ai.questions() == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "AI가 아직 상품을 읽고 있습니다.");
        }
        List<Question> filled = fill(ai.questions(), answers);
        if (ai.answeredAt() == null) {
            Instant now = Instant.now();
            remember(companyId, ai.questions(), filled, now);
            store.answer(id, filled, now);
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
        store.rewrite(id, ai.script().withStories(changed));
        return respond(broadcast);
    }

    /** 백엔드가 채운 기본 대본을 버리고 AI에게 다시 쓰게 한다. 고친 말도 함께 사라진다. */
    AiBroadcastResponse retry(long companyId, long id) {
        Broadcast broadcast = lockWaiting(companyId, id);
        AiBroadcast ai = store.find(id).orElseThrow(AiBroadcastService::missing);
        // 두 번 눌렀으면 이미 다시 쓰고 있다.
        if (ai.step() != AiBroadcast.Step.WRITING) {
            if (ai.step() != AiBroadcast.Step.REVIEWING || !ai.script().basic()) {
                throw new BusinessException(ErrorCode.INVALID_STATE, "지금은 대본을 다시 쓸 수 없습니다.");
            }
            store.discardScript(id, Instant.now());
        }
        return respond(broadcast);
    }

    /** 이미 승인한 방송을 다시 승인하면 시작 시각이 바뀐다. */
    AiBroadcastResponse approve(long companyId, long id, Instant startsAt) {
        Broadcast broadcast = lockWaiting(companyId, id);
        AiBroadcast ai = store.find(id).orElseThrow(AiBroadcastService::missing);
        if (ai.script() == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 대본이 없습니다.");
        }
        checkTime(startsAt, ai.createdAt(), Instant.now());
        store.approve(id, startsAt.truncatedTo(ChronoUnit.MILLIS), Instant.now());
        return respond(broadcast);
    }

    /** 켜지기 전까지 취소한다. 대본까지 지워서 되돌릴 수 없다. */
    void cancel(long companyId, long id) {
        lockWaiting(companyId, id);
        // 사람이 하는 방송은 여기서 지우지 않는다.
        store.find(id).orElseThrow(AiBroadcastService::missing);
        // 방송을 지우면 영상 통로를 닫을 곳을 잃는다.
        if (videos.find(id).isPresent()) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "방송을 켜는 중이라 취소할 수 없습니다.");
        }
        store.remove(id);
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
        return AiBroadcastResponse.of(broadcast, ai, startsFrom(ai.createdAt()), shown);
    }

    /** 남의 방송과 사람이 하는 방송은 없는 방송과 똑같이 답한다. */
    private Broadcast lockWaiting(long companyId, long id) {
        Broadcast broadcast =
                broadcasts
                        .findWithLockByIdAndHostId(id, companyId)
                        .filter(found -> !found.isTrial())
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
                // 전에 적은 답은 지우겠다고 보낼 때만 지운다. 보내지 않은 것은 그대로 쓴다.
                .map(q ->
                        q.savedAt() != null && !written.containsKey(q.id())
                                ? q
                                : q.withAnswer(written.get(q.id())))
                .toList();
    }

    private void remember(
            long companyId, List<Question> before, List<Question> after, Instant now) {
        for (int i = 0; i < after.size(); i++) {
            Question question = after.get(i);
            if (question.equals(before.get(i))) {
                continue;
            }
            if (question.answer() == null) {
                faqs.remove(
                        companyId, question.productId(), question.question(), question.savedAt());
            } else {
                faqs.write(
                        companyId,
                        question.productId(),
                        question.question(),
                        question.answer(),
                        now);
            }
        }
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
        story.problemWith(written)
                .ifPresent(problem -> {
                    throw invalid(problem);
                });
        return written;
    }

    private static String tidy(String text) {
        return text.replaceAll("\\p{Cntrl}", " ").strip();
    }

    /** 맡긴 때부터 {@code leadTime}이 지난 뒤로만 고른다. 바꿀 때도 맡긴 때부터 재어, 밤 방송을 한 시간 미룰 수 있다. */
    private void checkTime(Instant startsAt, Instant entrustedAt, Instant now) {
        Instant earliest = startsFrom(entrustedAt);
        if (startsAt.isBefore(earliest)) {
            throw invalid(
                    "시작 시각은 맡긴 때부터 %s 뒤인 %s부터 고를 수 있습니다."
                            .formatted(lead(), KOREAN_TIME.format(earliest)));
        }
        if (!startsAt.isAfter(now)) {
            throw invalid("지난 시각입니다. 시작 시각을 다시 골라 주세요.");
        }
        if (startsAt.isAfter(now.plus(FARTHEST))) {
            throw invalid("시작 시각은 지금부터 1년 안에서 고를 수 있습니다.");
        }
    }

    // 화면은 분까지만 고른다. 보여 준 가장 이른 시각을 그대로 고르면 받는다.
    private Instant startsFrom(Instant entrustedAt) {
        return entrustedAt.plus(leadTime).truncatedTo(ChronoUnit.MINUTES);
    }

    private String lead() {
        long minutes = leadTime.toMinutes();
        return minutes % 60 == 0 ? minutes / 60 + "시간" : minutes + "분";
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }

    private static BusinessException missing() {
        return new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
    }
}
