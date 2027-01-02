package com.tcomuse.inquiry;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.inquiry.OfficialQaController.Draft;
import com.tcomuse.inquiry.OfficialQaStore.Qa;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OfficialQaService {
    private final OfficialQaStore store;

    OfficialQaService(OfficialQaStore store) {
        this.store = store;
    }

    List<Qa> list(long productId) {
        return store.list(productId);
    }

    @Transactional
    Qa publish(long company, long inquiry, Draft draft) {
        long product =
                store.answeredProduct(company, inquiry)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return save(product, null, draft);
    }

    @Transactional
    Qa edit(long company, long product, long id, Draft draft) {
        if (draft.revision() == null) throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        checkOwner(company, product, id, draft.revision());
        return save(product, id, draft);
    }

    @Transactional
    void delete(long company, long product, long id, long revision) {
        checkOwner(company, product, id, revision);
        store.delete(id);
    }

    private void checkOwner(long company, long product, long id, long revision) {
        long current =
                store.lockRevision(company, product, id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (revision != current)
            throw new BusinessException(ErrorCode.INVALID_STATE, "다른 창에서 변경했어요. 다시 확인해 주세요.");
    }

    private Qa save(long product, Long id, Draft draft) {
        String question = InquiryText.checked(draft.question());
        String answer = InquiryText.checked(draft.answer());
        if (store.copiesPrivateText(product, question, answer)) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "비공개 문의를 그대로 올릴 수 없어요. 개인 사정을 뺀 문장으로 다시 적어 주세요.");
        }
        try {
            return id == null
                    ? store.add(product, question, answer)
                    : store.edit(id, question, answer);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "이 상품에 이미 등록된 질문이에요.");
        }
    }
}
