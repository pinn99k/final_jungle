package com.tcomuse.broadcast;

/**
 * 진행자가 손님의 글에 한 답. 채팅에서 물은 글 가까이에 놓는다.
 *
 * @param id 답한 말({@link HostLine})의 번호
 * @param after 답할 때 채팅에 올라와 있던 마지막 글의 번호. 이 글 바로 뒤에 놓는다
 */
record HostReply(String id, long after, String nickname, String body) {}
