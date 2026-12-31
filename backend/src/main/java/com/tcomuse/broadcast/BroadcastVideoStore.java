package com.tcomuse.broadcast;

import com.tcomuse.broadcast.VideoChannels.Channel;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 방송마다 하나인 영상 통로를 적어 둔다. 송출 키는 적지 않는다. */
@Repository
class BroadcastVideoStore {

    record Opened(long broadcastId, Channel channel) {}

    private final JdbcClient jdbc;

    BroadcastVideoStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Channel> find(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT * FROM broadcast_videos
                        WHERE broadcast_id = :id AND closed_at IS NULL
                        """)
                .param("id", broadcastId)
                .query((row, number) -> read(row))
                .optional();
    }

    /** 채널을 닫은 뒤에도 녹화 경로를 찾는 데 필요한 번호만 읽는다. */
    Optional<String> recordingChannel(long broadcastId) {
        return jdbc.sql("SELECT channel_arn FROM broadcast_videos WHERE broadcast_id = :id")
                .param("id", broadcastId)
                .query(String.class)
                .optional();
    }

    /** 내 방송 목록에서 녹화 중이거나 정리가 끝난 채널을 한 번에 확인한다. */
    Set<Long> endedWithVideo(long memberId) {
        return Set.copyOf(
                jdbc.sql(
                                """
                                SELECT v.broadcast_id FROM broadcast_videos v
                                JOIN broadcasts b ON b.id = v.broadcast_id
                                WHERE (b.host_id = :member OR b.company_id = :member) AND b.status = 'ENDED'
                                """)
                        .param("member", memberId)
                        .query(Long.class)
                        .list());
    }

    Optional<String> findPlaybackUrl(long broadcastId) {
        return find(broadcastId).map(Channel::playbackUrl);
    }

    /** 이미 통로가 있는 방송이면 적지 않고 {@code false}를 돌려준다. */
    boolean add(long broadcastId, Channel channel) {
        return jdbc.sql(
                                """
                                INSERT INTO broadcast_videos
                                    (broadcast_id, channel_arn, stream_key_arn,
                                     ingest_endpoint, playback_url, created_at)
                                VALUES (:id, :arn, :keyArn, :ingest, :playback, now())
                                ON CONFLICT (broadcast_id) DO NOTHING
                                """)
                        .param("id", broadcastId)
                        .param("arn", channel.arn())
                        .param("keyArn", channel.streamKeyArn())
                        .param("ingest", channel.ingestEndpoint())
                        .param("playback", channel.playbackUrl())
                        .update()
                == 1;
    }

    /** 방송은 끝났는데 아직 지우지 않은 통로. */
    List<Opened> findToClose() {
        return jdbc.sql(
                        """
                        SELECT v.* FROM broadcast_videos v
                        JOIN broadcasts b ON b.id = v.broadcast_id
                        WHERE v.closed_at IS NULL AND b.status = 'ENDED'
                        ORDER BY b.ended_at DESC
                        """)
                .query((row, number) -> new Opened(row.getLong("broadcast_id"), read(row)))
                .list();
    }

    void markClosed(long broadcastId) {
        jdbc.sql("UPDATE broadcast_videos SET closed_at = now() WHERE broadcast_id = :id")
                .param("id", broadcastId)
                .update();
    }

    private static Channel read(ResultSet row) throws SQLException {
        return new Channel(
                row.getString("channel_arn"),
                row.getString("stream_key_arn"),
                row.getString("ingest_endpoint"),
                row.getString("playback_url"));
    }
}
