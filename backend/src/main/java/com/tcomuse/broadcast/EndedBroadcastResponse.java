package com.tcomuse.broadcast;

import java.time.Instant;

/**
 * 운영 화면의 끝난 방송 하나.
 *
 * @param endNote 운영자가 끝낸 방송이 아니면 {@code null}이다
 * @param matchedWord 방송을 끝나게 한 욕설. 욕설로 끝난 방송이 아니면 {@code null}이다
 * @param spokenAt 그 욕설이 든 줄을 말하기 시작한 때
 */
record EndedBroadcastResponse(
        long id,
        String title,
        Instant endedAt,
        EndReason endReason,
        String endNote,
        String matchedWord,
        Instant spokenAt) {}
