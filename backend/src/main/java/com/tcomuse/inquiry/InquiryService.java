package com.tcomuse.inquiry;

import com.tcomuse.chat.ProfanityFilter;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.inquiry.InquiryController.Question;
import com.tcomuse.inquiry.InquiryController.Reply;
import com.tcomuse.inquiry.InquiryStore.Entry;
import com.tcomuse.inquiry.InquiryStore.Page;
import com.tcomuse.notification.NotificationKind;
import com.tcomuse.notification.NotificationService;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class InquiryService {
    private final InquiryStore store;
    private final NotificationService notifications;
    private final RealtimePublisher realtime;
    private final ProfanityFilter profanity;

    record LiveAnswer(long id, long productId, String question, String answer, long afterChatId) {}

    InquiryService(
            InquiryStore store,
            NotificationService notifications,
            RealtimePublisher realtime,
            ProfanityFilter profanity) {
        this.profanity = profanity;
        this.realtime = realtime;
        this.store = store;
        this.notifications = notifications;
    }

    Page product(long productId, Long cursor, long viewer) {
        return store.product(productId, cursor, viewer);
    }

    Page mine(long buyer, Long cursor) {
        return store.mine(buyer, cursor);
    }

    Entry one(long buyer, long id) {
        return store.one(buyer, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    Page inbox(long company, boolean answered, Long cursor, Long broadcastId) {
        return store.inbox(company, answered, cursor, broadcastId);
    }

    @Transactional
    long send(long buyer, long productId, Question request) {
        String text = InquiryText.checked(request.question());
        if (request.broadcastId() != null && !request.isPublic()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        }
        if (!store.lockActive(buyer)) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        var previous = store.previous(buyer, request.requestId());
        if (previous.isPresent()) {
            var saved = previous.get();
            if (saved.productId() != productId
                    || !Objects.equals(request.optionId(), saved.optionId())
                    || request.isPublic() != saved.isPublic()
                    || !Objects.equals(saved.broadcastId(), request.broadcastId())
                    || saved.source().equals("LIVE_CHAT")
                    || !text.equals(saved.question())) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return saved.id();
        }
        if (!store.canAsk(productId, request.optionId()))
            throw new BusinessException(ErrorCode.NOT_FOUND);
        if (request.broadcastId() != null) {
            if (profanity.matches(text)) throw new BusinessException(ErrorCode.PROFANITY);
            store.requireLiveProduct(request.broadcastId(), productId, buyer);
        }
        return store.insert(buyer, productId, request, text);
    }

    @Transactional
    void answer(long company, Reply request) {
        var ids = request.inquiryIds();
        String text = InquiryText.checked(request.answer());
        if (ids.stream().distinct().count() != ids.size())
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        var targets = store.targets(company, ids);
        if (targets.size() != ids.size()) throw new BusinessException(ErrorCode.NOT_FOUND);
        var first = targets.getFirst();
        if (ids.size() > 1
                && targets.stream()
                        .anyMatch(t ->
                                !t.isPublic()
                                        || t.productId() != first.productId()
                                        || !Objects.equals(t.optionId(), first.optionId()))) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "같은 상품과 옵션의 공개 문의만 함께 답할 수 있어요.");
        }
        if (targets.stream().anyMatch(t -> t.broadcastId() != null) && profanity.matches(text)) {
            throw new BusinessException(ErrorCode.PROFANITY);
        }
        if (store.answer(ids, text) != ids.size()) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "이미 답한 문의가 있어요. 목록을 다시 확인해 주세요.");
        }
        var live = new HashMap<Long, Optional<Long>>();
        for (var target : targets) {
            notifications.send(
                    NotificationKind.PRODUCT_INQUIRY_ANSWERED,
                    target.id(),
                    "판매자가 상품 문의에 답했어요.",
                    List.of(target.memberId()));
            Long broadcast = target.broadcastId();
            if (!target.isPublic() || broadcast == null) continue;
            var position = live.computeIfAbsent(broadcast, store::liveChatPosition);
            if (position.isPresent()) {
                realtime.toBroadcast(
                        new RealtimeMessage(
                                "LIVE_QUESTION_ANSWERED",
                                broadcast,
                                new LiveAnswer(
                                        target.id(),
                                        target.productId(),
                                        target.question(),
                                        text,
                                        position.get())));
            }
        }
    }
}
