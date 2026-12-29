package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class BroadcastReviewTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private JdbcClient jdbc;

    private long companyId;
    private Browser company;
    private long hostId;
    private Browser host;
    private long id;

    @BeforeEach
    void endedBroadcast() {
        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
        hostId = fixtures.member(Role.SHOWHOST);
        host = Browser.as(port, hostId);
        id = ended(hostId);
    }

    @Test
    @DisplayName("T-331-1 기업이 남긴 평가를 쇼호스트가 리포트와 내 방송 목록에서 본다")
    void showsReviewToHost() {
        long starsOnly = ended(hostId);
        long notYet = ended(hostId);
        assertThat(company.get(path(id)).data().path("canReview").asBoolean()).isTrue();
        assertThat(host.get(path(id)).data().path("canReview").asBoolean()).isFalse();
        assertThat(host.get(path(id)).data().path("review").isNull()).isTrue();

        Answer written = review(company, id, 4, "  차분해서 좋았어요\n");
        review(company, starsOnly, 1, "  ");

        assertThat(written.status()).isEqualTo(201);
        assertThat(written.data().path("canReview").asBoolean()).isFalse();
        JsonNode review = written.data().path("review");
        assertThat(review.path("stars").asInt()).isEqualTo(4);
        assertThat(review.path("message").asText()).isEqualTo("차분해서 좋았어요");
        assertThat(review.path("reviewedAt").isNull()).isFalse();
        assertThat(company.get(path(id)).data()).isEqualTo(written.data());
        assertThat(host.get(path(id)).data()).isEqualTo(written.data());
        assertThat(host.get(path(starsOnly)).data().at("/review/message").isNull())
                .as("적지 않은 한마디")
                .isTrue();
        for (Browser who : List.of(company, host)) {
            Map<Long, Integer> stars = stars(who);
            assertThat(stars).containsEntry(id, 4).containsEntry(starsOnly, 1);
            assertThat(stars).containsEntry(notYet, null);
        }
    }

    @Test
    @DisplayName("T-331-1 별점은 1~5의 정수, 한마디는 500자까지 받고 저장할 수 없는 글자는 막는다")
    void limitsReview() {
        for (Answer wrong :
                List.of(
                        review(company, id, 0, ""),
                        review(company, id, 6, ""),
                        company.post(path(id), Map.of("message", "별점 없음")),
                        company.post(path(id), Map.of("stars", 5.9)),
                        company.post(path(id), Map.of("stars", 4.5)),
                        company.post(path(id), Map.of("stars", 0.9)),
                        review(company, id, 5, "가".repeat(501)),
                        review(company, id, 5, "안녕\0하세요"))) {
            assertThat(wrong.status()).isEqualTo(400);
            assertThat(wrong.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(count(id)).isZero();

        assertThat(review(company, id, 5, "가".repeat(500)).status()).isEqualTo(201);
        assertThat(company.post(path(ended(hostId)), Map.of("stars", 1)).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-331-2 여러 번 한꺼번에 눌러도 평가는 하나이고 같은 답이 온다")
    void reviewsOnce() {
        List<CompletableFuture<Answer>> presses =
                IntStream.range(0, 8)
                        .mapToObj(i ->
                                CompletableFuture.supplyAsync(() -> review(company, id, 5, "고마워요")))
                        .toList();
        List<Answer> answers = presses.stream().map(CompletableFuture::join).toList();

        assertThat(answers).extracting(Answer::status).containsOnly(201);
        assertThat(answers.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(count(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-331-2 다른 별점이나 다른 한마디로 다시 보내면 막고 처음 것이 남는다")
    void neverChanges() {
        JsonNode first = review(company, id, 5, "고마워요").data();

        for (Answer changed :
                List.of(review(company, id, 1, "고마워요"), review(company, id, 5, "별로예요"))) {
            assertThat(changed.status()).isEqualTo(409);
            assertThat(changed.errorCode()).isEqualTo("ALREADY_REVIEWED");
        }
        assertThat(host.get(path(id)).data()).isEqualTo(first);
    }

    @Test
    @DisplayName("T-331-3 끝나지 않았거나 기업이 직접 진행한 방송에는 남길 수 없다")
    void onlyEntrustedAndEnded() {
        long scheduled = fixtures.scheduledBroadcast(companyId, hostId, Instant.now()).getId();
        long live = live(hostId).getId();
        long selfHosted = ended(companyId);

        for (long wrong : List.of(scheduled, live, selfHosted)) {
            Answer answer = review(company, wrong, 5, "");
            assertThat(answer.status()).isEqualTo(409);
            assertThat(answer.errorCode()).isEqualTo("INVALID_STATE");
            assertThat(count(wrong)).isZero();
        }
        assertThat(company.get(path(scheduled)).status()).isEqualTo(409);
        assertThat(host.get(path(live)).status()).isEqualTo(409);
        assertThat(company.get(path(selfHosted)).data().path("canReview").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("T-331-4 남긴 기업과 그 쇼호스트만 평가를 보고, 기업만 남긴다")
    void hidesFromOthers() {
        long unreviewed = ended(hostId);
        review(company, id, 2, "아쉬웠어요");

        assertThat(review(host, unreviewed, 5, "제가 봐도 잘했어요").status()).isEqualTo(403);
        Browser otherCompany = Browser.as(port, fixtures.member(Role.COMPANY));
        assertThat(otherCompany.get(path(id)).status()).isEqualTo(404);
        assertThat(review(otherCompany, unreviewed, 1, "").status()).isEqualTo(404);
        assertThat(Browser.as(port, fixtures.member(Role.SHOWHOST)).get(path(id)).status())
                .isEqualTo(404);
        Map<Browser, Integer> outsiders =
                Map.of(
                        Browser.as(port, fixtures.member(Role.BUYER)), 403,
                        Browser.as(port, fixtures.member(Role.ADMIN)), 403,
                        Browser.visit(port), 401);
        outsiders.forEach((outsider, status) -> {
            assertThat(outsider.get(path(id)).status()).isEqualTo(status);
            assertThat(review(outsider, unreviewed, 1, "").status()).isEqualTo(status);
        });
        assertThat(count(unreviewed)).isZero();
    }

    private static String path(long broadcast) {
        return "/api/broadcasts/" + broadcast + "/review";
    }

    private static Answer review(Browser who, long broadcast, int stars, String message) {
        return who.post(path(broadcast), Map.of("stars", stars, "message", message));
    }

    private Broadcast live(long host) {
        Broadcast broadcast = fixtures.scheduledBroadcast(companyId, host, Instant.now());
        broadcast.start(Instant.now());
        return broadcasts.save(broadcast);
    }

    private long ended(long host) {
        Broadcast broadcast = live(host);
        broadcast.end(EndReason.HOST, Instant.now());
        return broadcasts.save(broadcast).getId();
    }

    /** 내 방송 목록의 별점. 평가가 없는 방송은 {@code null}이다. */
    private static Map<Long, Integer> stars(Browser who) {
        Map<Long, Integer> stars = new HashMap<>();
        for (JsonNode each : who.get("/api/broadcasts/mine").data()) {
            JsonNode given = each.path("stars");
            stars.put(each.path("id").asLong(), given.isNull() ? null : given.asInt());
        }
        return stars;
    }

    private long count(long broadcast) {
        return jdbc.sql("SELECT count(*) FROM broadcast_reviews WHERE broadcast_id = :id")
                .param("id", broadcast)
                .query(Long.class)
                .single();
    }
}
