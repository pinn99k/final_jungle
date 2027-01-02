package com.tcomuse.broadcast;

import java.util.List;

/**
 * AI가 손님의 글에 한 답. 채팅에서 물은 글 가까이에 놓는다. 여러 문장으로 답하면 같은 {@code id}로 길어진 글이 다시 온다.
 *
 * @param after 답한 글 가운데 마지막 글의 번호. 이 글 바로 뒤에 놓는다
 * @param by 누가 답했는지. 말로 답한 진행자이거나, 방송을 멈추지 않고 글로만 답한 관리봇이다
 */
record HostReply(String id, long after, List<String> nicknames, String body, By by) {

    enum By {
        HOST,
        MANAGER
    }
}
