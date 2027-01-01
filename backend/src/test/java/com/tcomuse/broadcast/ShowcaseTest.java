package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@IntegrationTest
class ShowcaseTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private BroadcastEventStore events;
    @Autowired private BroadcastVideoStore videos;
    @Autowired private BroadcastRepository broadcasts;
    @MockitoBean private RecordingSettings recording;
    private Browser guest;
    private Product item;
    private Broadcast show;
    private String byProduct;
    private String host;
    private String seller;

    @BeforeEach
    void prepare() {
        when(recording.enabled()).thenReturn(true);
        guest = Browser.visit(port);
        item = fixtures.product(12000, 3);
        show =
                fixtures.liveBroadcast(
                        Instant.now().minusSeconds(600),
                        item,
                        fixtures.product(item.companyId(), 2000, 4));
        long id = show.getId();
        videos.add(
                id,
                new VideoChannels.Channel("channel-" + id, "key-" + id, "in", "https://live.test"));
        byProduct = "/api/broadcasts/replays?productId=" + item.id();
        host = "/api/profiles/" + show.getHostId();
        seller = "/api/profiles/" + item.companyId();
    }

    private void end(EndReason reason) {
        show.end(reason, Instant.now());
        broadcasts.save(show);
    }

    @Test
    @DisplayName("T-399-1 소개 기록과 녹화 조각이 없어도 종료 직후 목록에 나온다. 맡긴 기업은 볼 수만 있다")
    void immediatelyListed() {
        assertThat(guest.get(byProduct).data().isEmpty()).isTrue();
        end(EndReason.TIME_LIMIT);
        var rows = guest.get(byProduct).data();
        assertThat(rows.size()).isEqualTo(1);
        assertThat(rows.get(0).path("id").asLong()).isEqualTo(show.getId());
        assertThat(guest.get("/api/broadcasts/" + show.getId()).data().path("hostId").asLong())
                .isEqualTo(show.getHostId());
        assertThat(guest.get("/api/products/" + item.id()).data().path("companyId").asLong())
                .isEqualTo(item.companyId());
        var mine = Browser.as(port, item.companyId()).get("/api/broadcasts/mine").data().get(0);
        assertThat(mine.path("replayAvailable").asBoolean()).isTrue();
        assertThat(mine.path("replay").asText()).isEqualTo("NONE");
        when(recording.enabled()).thenReturn(false);
        assertThat(guest.get(byProduct).data().size()).isZero();
    }

    @Test
    @DisplayName("T-399-2 기업은 전체 상품, 쇼호스트는 공개 방송에서 소개한 상품만 노출하고 삭제 후에는 숨긴다")
    void publicOnly() {
        fixtures.product(item.companyId(), 4000, 0);
        events.productChanged(show, item.id(), show.getStartedAt().plusSeconds(1));
        assertThat(guest.get(host).data().path("broadcasts").size()).isEqualTo(1);
        end(EndReason.HOST);
        var profile = guest.get(host).data();
        assertThat(profile.path("products").size()).isEqualTo(1);
        assertThat(profile.path("products").get(0).path("id").asLong()).isEqualTo(item.id());
        assertThat(guest.get(seller).data().path("products").size()).isEqualTo(3);
        assertThat(guest.get("/api/profiles/" + fixtures.member(Role.BUYER)).status())
                .isEqualTo(404);
        assertThat(
                        Browser.as(port, show.getHostId())
                                .delete("/api/broadcasts/" + show.getId() + "/replay")
                                .status())
                .isEqualTo(200);
        assertThat(guest.get(host).status()).isEqualTo(404);
        assertThat(guest.get(seller).data().path("broadcasts").size()).isZero();
        assertThat(guest.get(byProduct).data().size()).isZero();
    }

    @Test
    @DisplayName("T-420-1 비공개 영상은 공개 목록, 상품, 양쪽 프로필과 내 방송에서 사라졌다가 재공개하면 돌아온다")
    void visibility() {
        events.productChanged(show, item.id(), show.getStartedAt().plusSeconds(1));
        end(EndReason.HOST);
        long id = show.getId();
        var admin = Browser.as(port, fixtures.member(Role.ADMIN));
        var presenter = Browser.as(port, show.getHostId());
        var company = Browser.as(port, item.companyId());
        String change = "/api/admin/broadcasts/" + id + "/replay-visibility";
        String page = "/api/broadcasts/" + id;
        String ended = "/api/admin/broadcasts/ended?paged=true&q=%23" + id;
        assertThat(guest.get(byProduct).data()).hasSize(1);
        assertThat(admin.get(ended).data().path("recordingEnabled").asBoolean()).isTrue();
        when(recording.enabled()).thenReturn(false);
        assertThat(admin.get(ended).data().path("recordingEnabled").asBoolean(true)).isFalse();
        when(recording.enabled()).thenReturn(true);
        assertThat(admin.put(change, Map.of("visibility", "PRIVATE")).status()).isEqualTo(200);
        assertThat(guest.get(byProduct).data()).isEmpty();
        assertThat(admin.get(byProduct).data()).isEmpty();
        assertThat(guest.get(host).status()).isEqualTo(404);
        assertThat(guest.get(seller).data().path("broadcasts")).isEmpty();
        assertThat(guest.get(seller).data().path("products")).hasSize(2);
        assertThat(admin.get(page).data().path("recorded").asBoolean()).isTrue();
        for (var viewer : List.of(presenter, company, guest)) {
            var detail = viewer.get(page).data();
            assertThat(detail.path("recorded").asBoolean()).isFalse();
            assertThat(detail.path("hostId").isNull()).isTrue();
        }
        for (var viewer : List.of(presenter, company))
            assertThat(
                            viewer.get("/api/broadcasts/mine")
                                    .data()
                                    .at("/0/replayAvailable")
                                    .asBoolean())
                    .isFalse();
        assertThat(
                        admin.get(ended + "&visibility=PRIVATE")
                                .data()
                                .at("/broadcasts/0/replayHidden")
                                .asBoolean())
                .isTrue();
        assertThat(admin.get(ended + "&visibility=PUBLIC").data().path("broadcasts")).isEmpty();
        assertThat(admin.put(change, Map.of("visibility", "PUBLIC")).status()).isEqualTo(200);
        assertThat(admin.get(ended + "&visibility=PRIVATE").data().path("broadcasts")).isEmpty();
        assertThat(admin.get(ended + "&visibility=PUBLIC").data().path("broadcasts")).hasSize(1);
        assertThat(guest.get(byProduct).data()).hasSize(1);
        assertThat(guest.get(host).data().path("products")).hasSize(1);
        assertThat(
                        presenter
                                .get("/api/broadcasts/mine")
                                .data()
                                .at("/0/replayAvailable")
                                .asBoolean())
                .isTrue();
    }

    @Test
    @DisplayName("T-399-2 운영자 종료와 기간 만료는 공개하지 않는다")
    void hidden() {
        end(EndReason.OPERATOR);
        Instant past = Instant.now().minus(ReplayManagement.RETENTION);
        Broadcast expired = fixtures.liveBroadcast(past.minusSeconds(900), item);
        long id = expired.getId();
        videos.add(
                id,
                new VideoChannels.Channel("channel-" + id, "key-" + id, "in", "https://live.test"));
        expired.end(EndReason.HOST, past);
        broadcasts.save(expired);
        assertThat(guest.get(byProduct).data().size()).isZero();
        assertThat(guest.get(host).status()).isEqualTo(404);
        assertThat(guest.get("/api/profiles/" + expired.getHostId()).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-399-2 판매자의 다음 상품을 중복 없이 끝까지 읽는다")
    void nextProducts() {
        for (int i = 0; i < 29; i++) fixtures.product(item.companyId(), 4000, 1);
        var first = guest.get(seller).data();
        assertThat(first.path("products").size()).isEqualTo(30);
        var last = guest.get(seller + "?before=" + first.path("nextBefore").asLong()).data();
        assertThat(last.path("products").size()).isOne();
        assertThat(last.path("products").get(0).path("id").asLong()).isEqualTo(item.id());
        assertThat(last.path("nextBefore").isNull()).isTrue();
        assertThat(last.path("remainingVersion").isNull()).isTrue();
        var version = first.path("remainingVersion");
        assertThat(version.isTextual()).isTrue();
        assertThat(guest.get(seller).data().path("remainingVersion")).isEqualTo(version);
        jdbc.sql("UPDATE products SET price=10000 WHERE id=:id").param("id", item.id()).update();
        var changed = guest.get(seller).data();
        assertThat(changed.path("products")).isEqualTo(first.path("products"));
        assertThat(changed.path("remainingVersion")).isNotEqualTo(version);
        jdbc.sql("UPDATE product_options SET stock=0 WHERE product_id=:id")
                .param("id", item.id())
                .update();
        assertThat(guest.get(seller).data().path("remainingVersion"))
                .isNotEqualTo(changed.path("remainingVersion"));
    }
}
