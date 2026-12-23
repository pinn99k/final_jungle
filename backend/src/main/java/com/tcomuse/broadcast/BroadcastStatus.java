package com.tcomuse.broadcast;

/** {@code SCHEDULED → LIVE → ENDED} 순서로만 바뀐다. */
public enum BroadcastStatus {
    SCHEDULED,
    LIVE,
    ENDED
}
