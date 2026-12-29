package com.tcomuse.recruitment;

import com.tcomuse.notification.NotificationKind;
import com.tcomuse.notification.NotificationService;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** 모집이 마감되면 지원한 쇼호스트에게 알린다(R-902, 결정 #341). 아직 고르는 기능이 없어 마감됐다는 것까지만 알린다. */
@Service
class ClosedRecruitmentNotifier {

    private static final Logger log = LoggerFactory.getLogger(ClosedRecruitmentNotifier.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일");

    private final RecruitmentStore store;
    private final NotificationService notifications;

    ClosedRecruitmentNotifier(RecruitmentStore store, NotificationService notifications) {
        this.store = store;
        this.notifications = notifications;
    }

    void announce(RecruitmentResponse closed) {
        notifications.send(
                NotificationKind.RECRUITMENT_CLOSED,
                closed.id(),
                "지원한 %s의 %s 방송 모집이 마감됐어요"
                        .formatted(closed.companyNickname(), DAY.format(closed.broadcastOn())),
                store.findApplicants(closed.id()).stream()
                        .map(ApplicantResponse::showhostId)
                        .toList());
    }

    /** 시각이 지나 저절로 마감된 글은 마감하는 순간이 따로 없어 여기서 찾는다. 서버가 꺼진 동안 마감된 것도 켜진 뒤 첫 차례에 알린다. */
    void announceOverdue() {
        for (RecruitmentResponse closed : store.findClosedUnannounced()) {
            try {
                announce(closed);
            } catch (RuntimeException e) {
                // 하나가 실패해도 나머지는 알린다. 실패한 것은 다음 차례에 다시 한다.
                log.error("모집 마감을 알리지 못함: recruitmentId={}", closed.id(), e);
            }
        }
    }
}
