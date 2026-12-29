package com.tcomuse.notification;

import java.util.List;
import org.springframework.stereotype.Service;

/** 그때 보고 있지 않았어도 다음에 들어오면 남아 있는 알림(R-009). */
@Service
public class NotificationService {

    private static final int PAGE_SIZE = 30;

    private final NotificationStore store;

    NotificationService(NotificationStore store) {
        this.store = store;
    }

    /**
     * 받는 사람마다 하나씩 남긴다. 같은 사람에게 같은 종류와 대상은 몇 번을 불러도 하나다. 알릴 일을 저장하는 트랜잭션 안에서 불러, 그 일이 되돌려지면 알림도 남지
     * 않게 한다.
     */
    public void send(NotificationKind kind, long targetId, String message, List<Long> memberIds) {
        store.add(kind, targetId, message, memberIds);
    }

    NotificationPageResponse find(long memberId, long before) {
        return NotificationPageResponse.of(
                store.findBefore(memberId, before, PAGE_SIZE + 1), PAGE_SIZE);
    }

    UnreadCountResponse countUnread(long memberId) {
        return new UnreadCountResponse(store.countUnread(memberId));
    }

    /** 화면이 읽은 뒤에 온 알림은 번호가 더 커서 남는다. */
    UnreadCountResponse readUpTo(long memberId, long upTo) {
        store.readUpTo(memberId, upTo);
        return countUnread(memberId);
    }
}
