package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.broadcast.Recordings.Recording;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScenePlaylistTest {

    private static final Instant START = Instant.parse("2026-12-26T11:00:00Z");
    private static final URI AT =
            URI.create("https://cdn.test/ivs/v1/1/abc/media/hls/720p30/v.m3u8");

    // 2초 조각 다섯 개. 세 번째부터는 두 번째 파일이다. 시작하는 곳을 적지 않은 줄은 앞 조각의 바로 뒤다.
    private static final String FIVE =
            """
            #EXTM3U
            #EXT-X-VERSION:4
            #EXT-X-TARGETDURATION:3
            #EXTINF:2.000,
            #EXT-X-BYTERANGE:100@0
            0.ts
            #EXTINF:2.000,
            #EXT-X-BYTERANGE:150
            0.ts
            #EXTINF:2.000,
            #EXT-X-BYTERANGE:200@0
            1.ts
            #EXTINF:2.000,
            #EXT-X-BYTERANGE:250
            1.ts
            #EXTINF:2.000,
            #EXT-X-BYTERANGE:300
            1.ts
            """;

    @Test
    @DisplayName("T-55 소개를 시작한 때가 든 조각부터 다음 상품으로 넘긴 때까지만 남는다")
    void cutsOneScene() {
        ScenePlaylist scene = cut(FIVE, 3, 7);

        assertThat(scene.length()).isEqualTo(Duration.ofSeconds(6));
        assertThat(scene.text())
                .isEqualTo(
                        """
                        #EXTM3U
                        #EXT-X-VERSION:6
                        #EXT-X-TARGETDURATION:2
                        #EXT-X-MEDIA-SEQUENCE:0
                        #EXT-X-PLAYLIST-TYPE:VOD
                        #EXTINF:2.000,
                        #EXT-X-BYTERANGE:150@100
                        https://cdn.test/ivs/v1/1/abc/media/hls/720p30/0.ts
                        #EXTINF:2.000,
                        #EXT-X-BYTERANGE:200@0
                        https://cdn.test/ivs/v1/1/abc/media/hls/720p30/1.ts
                        #EXTINF:2.000,
                        #EXT-X-BYTERANGE:250@200
                        https://cdn.test/ivs/v1/1/abc/media/hls/720p30/1.ts
                        #EXT-X-ENDLIST
                        """);
    }

    @Test
    @DisplayName("T-55 아직 소개하는 중이면 지금까지 녹화한 끝까지 나온다")
    void cutsUntilNow() {
        ScenePlaylist scene =
                ScenePlaylist.forBroadcast(List.of(new Recording(START, AT, FIVE)), START, null)
                        .cut(START.plusSeconds(6), null);

        assertThat(scene.length()).isEqualTo(Duration.ofSeconds(4));
        assertThat(cut(FIVE, 10, 20).length()).isZero();
    }

    @Test
    @DisplayName("T-55 조각에 찍힌 때가 있으면 길이를 더한 것보다 먼저 믿는다")
    void trustsClockOnPieces() {
        String late =
                FIVE.replaceFirst(
                        "#EXTINF", "#EXT-X-PROGRAM-DATE-TIME:2026-12-26T11:00:04.000Z\n#EXTINF");

        assertThat(cut(late, 0, 5).text()).contains("100@0").doesNotContain("150@100");
    }

    @Test
    @DisplayName("T-55 쇼호스트의 영상이 끊겼다 이어진 장면은 두 녹화를 잇는다")
    void joinsRecordings() {
        URI second = URI.create("https://cdn.test/second/v.m3u8");
        ScenePlaylist scene =
                ScenePlaylist.forBroadcast(
                                List.of(
                                        new Recording(START, AT, FIVE),
                                        new Recording(START.plusSeconds(60), second, FIVE)),
                                START,
                                null)
                        .cut(START.plusSeconds(8), START.plusSeconds(62));

        assertThat(scene.length()).isEqualTo(Duration.ofSeconds(4));
        assertThat(scene.text())
                .containsSubsequence(
                        "720p30/1.ts\n#EXT-X-DISCONTINUITY\n", "https://cdn.test/second/0.ts\n");
    }

    @Test
    @DisplayName("T-398-1 공개 경계에 걸친 조각은 상품 장면에도 없고 바이트 위치는 유지된다")
    void keepsOnlyPublicRanges() {
        var playlist =
                ScenePlaylist.forBroadcast(
                        List.of(new Recording(START, AT, FIVE)),
                        START.plusMillis(1),
                        START.plusSeconds(8).minusNanos(1));
        assertThat(playlist.length()).isEqualTo(Duration.ofSeconds(4));
        assertThat(playlist.cut(START.plusSeconds(3), null).text())
                .containsSubsequence("150@100", "200@0")
                .doesNotContain("100@0", "250@200");
    }

    @Test
    @DisplayName("T-360-1 방송 밖의 조각과 녹화 공백을 뺀 재생 위치를 찾는다")
    void positionAcrossRecordings() {
        var playlist =
                ScenePlaylist.forBroadcast(
                        List.of(
                                new Recording(START.minusSeconds(1), AT, FIVE),
                                new Recording(START.plusSeconds(30), AT, FIVE)),
                        START,
                        START.plusSeconds(35));
        assertThat(playlist.positionMs(START)).isEmpty();
        assertThat(playlist.positionMs(START.plusSeconds(1))).hasValue(0);
        assertThat(playlist.positionMs(START.plusMillis(8999))).hasValue(7999);
        assertThat(playlist.positionMs(START.plusSeconds(9))).isEmpty();
        assertThat(playlist.positionMs(START.plusSeconds(29))).isEmpty();
        assertThat(playlist.positionMs(START.plusSeconds(30))).hasValue(8000);
        assertThat(playlist.positionMs(START.plusMillis(32123))).hasValue(10123);
        assertThat(playlist.positionMs(START.plusSeconds(34))).isEmpty();
    }

    @Test
    @DisplayName("T-360-1 조각의 시계로 경계를 확인하고 길이는 합산한 뒤 밀리초로 바꾼다")
    void positionWithinRecording() {
        var playlist =
                cut(
                        """
                        #EXTM3U
                        #EXTINF:1.5005,
                        a.ts
                        #EXTINF:1.5005,
                        b.ts
                        #EXT-X-DISCONTINUITY
                        #EXT-X-PROGRAM-DATE-TIME:2026-12-26T11:00:10.000Z
                        #EXTINF:2.000,
                        c.ts
                        """,
                        0,
                        12);
        assertThat(playlist.positionMs(START.plusSeconds(4))).isEmpty();
        assertThat(playlist.pendingAt(START.plusSeconds(4))).isFalse();
        assertThat(playlist.positionMs(START.plusMillis(10005))).hasValue(3006);
        assertThat(playlist.positionMs(START.plusSeconds(12))).isEmpty();
    }

    private static ScenePlaylist cut(String playlist, int from, int to) {
        return ScenePlaylist.forBroadcast(List.of(new Recording(START, AT, playlist)), START, null)
                .cut(START.plusSeconds(from), START.plusSeconds(to));
    }
}
