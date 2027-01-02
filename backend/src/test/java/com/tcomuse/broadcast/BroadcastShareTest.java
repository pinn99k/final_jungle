package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@IntegrationTest
class BroadcastShareTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private BroadcastEventStore events;
    @Autowired private BroadcastVideoStore videos;
    @Autowired private BroadcastRepository broadcasts;
    @MockitoBean private RecordingSettings recording;
    private Browser guest;

    @BeforeEach
    void prepare() {
        when(recording.enabled()).thenReturn(true);
        guest = Browser.visit(port);
    }

    private String path(long id) {
        return "/api/broadcasts/" + id + "/share";
    }

    private void video(Broadcast broadcast) {
        long id = broadcast.getId();
        videos.add(
                id,
                new VideoChannels.Channel(
                        "channel-" + id, "key-" + id, "ingest.test", "https://play.test"));
    }

    @Test
    @DisplayName("T-319-31 3D 상품은 방송 공유에 모델 표시를 뺀 대표 사진만 싣는다")
    void sharedModelPhoto() {
        var item = fixtures.product(4000, 3);
        Broadcast show = fixtures.liveBroadcast(Instant.now(), item);
        String photo = "/api/products/images/" + UUID.randomUUID();
        jdbc.sql("UPDATE products SET image_url = :path WHERE id=:id")
                .param("id", item.id())
                .param("path", photo + "?model=1")
                .update();
        var answer = guest.getHtml(path(show.getId()));
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body())
                .contains("property=\"og:image\" content=\"http://localhost:" + port + photo + "\"")
                .doesNotContain("?model=1", "?format=glb");
    }

    @Test
    @DisplayName("T-453-1 공유 주소는 제목을 글자로만 싣고 소개가 바뀌면 대표 사진도 바꾼다")
    void metadata() {
        var a = fixtures.product(4000, 3);
        var b = fixtures.product(a.companyId(), 5000, 2);
        Broadcast show = fixtures.liveBroadcast(Instant.now(), a, b);
        long id = show.getId();
        video(show);
        String photo = "/api/products/images/" + UUID.randomUUID();
        jdbc.sql("UPDATE products SET image_url = :path WHERE id=:id")
                .param("id", a.id())
                .param("path", photo)
                .update();
        jdbc.sql("UPDATE products SET image_url = '/demo/coat.svg' WHERE id=:id")
                .param("id", b.id())
                .update();
        jdbc.sql("UPDATE broadcasts SET title = :title WHERE id=:id")
                .param("id", id)
                .param("title", "봄 \"특가\" & <script>1</script>")
                .update();
        var answer = guest.getHtml(path(id));
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.headers().firstValue("Content-Type").orElseThrow())
                .containsIgnoringCase("text/html;charset=UTF-8");
        assertThat(answer.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
        assertThat(answer.body())
                .contains(
                        "og:title",
                        "봄 &quot;특가&quot; &amp; &lt;script&gt;",
                        "og:image",
                        "http://localhost:" + port + photo,
                        "content=\"0;url=/broadcasts/" + id + "\"",
                        "href=\"/broadcasts/" + id + "\"")
                .doesNotContain(
                        "<script>", "ingest.test", "play.test", "/studio", "/demo/coat.svg");
        events.productChanged(show, b.id(), Instant.now());
        assertThat(guest.getHtml(path(id)).body()).contains("/demo/coat.svg").doesNotContain(photo);
        var headers = guest.head(path(id));
        assertThat(headers.statusCode()).isEqualTo(200);
        assertThat(headers.body()).isEmpty();
    }

    @Test
    @DisplayName("T-453-1 운영자에게도 비공개·삭제된 다시보기와 공개 기한이 지난 제목을 보내지 않는다")
    void privateReplay() {
        Instant now = Instant.now();
        Broadcast show = fixtures.liveBroadcast(now.minusSeconds(60));
        video(show);
        show.end(EndReason.HOST, now);
        broadcasts.save(show);
        String address = path(show.getId());
        assertThat(guest.getHtml(address).body()).contains("시험 방송").doesNotContain("og:image");
        when(recording.enabled()).thenReturn(false);
        unavailable(guest, show.getId());
        when(recording.enabled()).thenReturn(true);
        show.setReplayHidden(true, now);
        broadcasts.save(show);
        unavailable(guest, show.getId());
        unavailable(Browser.as(port, fixtures.member(Role.ADMIN)), show.getId());
        show.deleteReplay(now);
        broadcasts.save(show);
        unavailable(guest, show.getId());

        Broadcast expired = fixtures.liveBroadcast(now.minusSeconds(8 * 86400));
        video(expired);
        expired.end(EndReason.TIME_LIMIT, now.minusSeconds(7 * 86400));
        broadcasts.save(expired);
        unavailable(guest, expired.getId());
    }

    @Test
    @DisplayName("T-453-1 시작 전·운영 종료·녹화 없는 방송과 없는 주소는 공통 안내만 보낸다")
    void unlisted() {
        var pending =
                fixtures.scheduledBroadcast(
                        fixtures.member(Role.COMPANY),
                        fixtures.member(Role.SHOWHOST),
                        Instant.now());
        unavailable(guest, pending.getId());
        unavailable(guest, Long.MAX_VALUE);
        var stopped = fixtures.liveBroadcast(Instant.now());
        video(stopped);
        stopped.end(EndReason.OPERATOR, Instant.now());
        broadcasts.save(stopped);
        unavailable(guest, stopped.getId());
        var noVideo = fixtures.liveBroadcast(Instant.now());
        noVideo.end(EndReason.HOST, Instant.now());
        broadcasts.save(noVideo);
        unavailable(guest, noVideo.getId());
    }

    private void unavailable(Browser visitor, long id) {
        var answer = visitor.getHtml(path(id));
        assertThat(answer.statusCode()).isEqualTo(404);
        assertThat(answer.body())
                .contains("href=\"/live\"")
                .doesNotContain("og:", "시험 방송", "/broadcasts/", "/studio");
    }
}
