package com.tcomuse.inquiry;

import com.tcomuse.chat.ChatQuestionSink;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class LiveChatQuestions implements ChatQuestionSink {
    private final InquiryStore store;

    LiveChatQuestions(InquiryStore store) {
        this.store = store;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void accept(
            long broadcast, long member, long product, long chat, UUID clientId, String masked) {
        if (!store.canAsk(product, null)) throw new BusinessException(ErrorCode.NOT_FOUND);
        store.requireLiveProduct(broadcast, product, member);
        if (!store.insertChat(
                member, product, chat, broadcast, clientId, InquiryText.checked(masked))) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
    }
}
