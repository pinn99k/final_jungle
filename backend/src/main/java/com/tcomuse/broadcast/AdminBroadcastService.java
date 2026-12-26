package com.tcomuse.broadcast;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영자가 방송에 하는 일(R-505). */
@Service
@Transactional
class AdminBroadcastService {

    private static final int RECENT = 20;

    private final BroadcastIncidentStore incidents;

    AdminBroadcastService(BroadcastIncidentStore incidents) {
        this.incidents = incidents;
    }

    @Transactional(readOnly = true)
    List<EndedBroadcastResponse> recentlyEnded() {
        return incidents.findRecentlyEnded(RECENT);
    }
}
