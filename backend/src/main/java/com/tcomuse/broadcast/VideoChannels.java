package com.tcomuse.broadcast;

/** 쇼호스트의 영상을 받아 시청자에게 나눠 주는 바깥 서비스. 실패하면 {@link RuntimeException}을 던진다. */
interface VideoChannels {

    /**
     * 영상이 지나는 통로 하나.
     *
     * @param arn 통로의 이름표
     * @param streamKeyArn 송출 키의 이름표. 키가 아니라서 저장해도 된다
     * @param ingestEndpoint 쇼호스트가 영상을 보낼 곳
     * @param playbackUrl 시청자가 영상을 받을 주소
     */
    record Channel(String arn, String streamKeyArn, String ingestEndpoint, String playbackUrl) {}

    Channel create(long broadcastId);

    /** 이 값을 아는 사람은 누구나 그 방송에 영상을 보낼 수 있다. 저장하거나 로그에 남기지 않는다. */
    String readStreamKey(String streamKeyArn);

    /**
     * 더 보내지 못하게 막고 통로를 지운다. 이미 지워졌어도 성공이다.
     *
     * @return 영상이 아직 멈추는 중이라 지우지 못했으면 {@code false}. 잠시 뒤 다시 부른다
     */
    boolean close(String arn, String streamKeyArn);
}
