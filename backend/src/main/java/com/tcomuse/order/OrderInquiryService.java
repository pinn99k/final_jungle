package com.tcomuse.order;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OrderInquiryService {
    private static final int PAGE_SIZE = 30;
    private final OrderInquiryStore store;

    OrderInquiryService(OrderInquiryStore store) {
        this.store = store;
    }

    enum Status {
        NEW,
        WAITING,
        ANSWERED,
        CLOSED
    }

    record Message(long id, long inquiryId, String author, String body, Instant createdAt) {}

    record Conversation(Status status, List<Message> messages) {}

    record Entry(long orderId, String productName, Status status, Instant updatedAt) {}

    record Page(List<Entry> entries, Long nextBefore) {}

    // 종료 시각에 배치가 늦게 돌아도 추가 글을 받지 않도록 읽기와 쓰기에 같은 기준을 쓴다.
    static Status status(Instant answeredAt, Instant now) {
        if (answeredAt == null) return Status.WAITING;
        return now.isBefore(answeredAt.plus(Duration.ofDays(7))) ? Status.ANSWERED : Status.CLOSED;
    }

    private void requireAccess(CurrentMember me, long orderId, long companyId, boolean write) {
        boolean buyer = me.role() == Role.BUYER;
        if (!buyer && (me.role() != Role.COMPANY || me.id() != companyId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (!store.allowed(orderId, companyId, buyer ? me.id() : null, write)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    @Transactional(readOnly = true)
    public Page inbox(CurrentMember me, long before) {
        if (me.role() != Role.COMPANY) throw new BusinessException(ErrorCode.FORBIDDEN);
        var rows = store.list(me.id(), before, PAGE_SIZE + 1);
        Instant now = Instant.now();
        return new Page(
                rows.stream()
                        .limit(PAGE_SIZE)
                        .map(row ->
                                new Entry(
                                        row.orderId(),
                                        row.productName(),
                                        status(row.answeredAt(), now),
                                        row.updatedAt()))
                        .toList(),
                rows.size() > PAGE_SIZE ? rows.get(PAGE_SIZE - 1).lastId() : null);
    }

    @Transactional(readOnly = true)
    public Conversation read(CurrentMember me, long orderId, long companyId) {
        requireAccess(me, orderId, companyId, false);
        List<Message> messages = store.messages(orderId, companyId);
        if (messages.isEmpty()) {
            if (me.role() != Role.BUYER) throw new BusinessException(ErrorCode.NOT_FOUND);
            return new Conversation(Status.NEW, List.of());
        }
        Message last = messages.getLast();
        return new Conversation(
                status(last.author().equals("COMPANY") ? last.createdAt() : null, Instant.now()),
                messages);
    }

    @Transactional
    public void write(
            CurrentMember me, long orderId, long companyId, OrderInquiryController.Write request) {
        String body = request.body().strip();
        if (body.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "내용을 적어 주세요.");
        }
        requireAccess(me, orderId, companyId, true);
        // 첫 질문은 잠글 문의가 없다. 주문을 잠근 다음 마지막 글을 다시 읽어 중복 전송도 막는다.
        var last = store.latest(orderId, companyId);
        Instant now = Instant.now();
        var state = last == null ? Status.NEW : status(last.answeredAt(), now);
        boolean start = state == Status.NEW || state == Status.CLOSED;
        if ((last == null ? 0L : last.lastId()) != request.lastMessageId()
                || start != request.startNew()
                || (me.role() == Role.COMPANY && state != Status.WAITING)) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "문의 상태가 바뀌었어요. 최신 글을 확인해 주세요.");
        }
        long id = start ? store.open(orderId, companyId) : last.inquiryId();
        store.append(id, me.role(), body, now);
    }
}
