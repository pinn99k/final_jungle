package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class OptionalInfoTest {

    private static final String PATH = "/api/auth/me/optional-info";
    private static final String PASSWORD = "only-for-signup";
    private static final String CONSENT = OptionalInfoService.CONSENT_VERSION;
    private static final int THIS_YEAR = Year.now(ZoneId.of("Asia/Seoul")).getValue();

    /** 화면의 카테고리(frontend의 products/categories.ts)와 같아야 한다. */
    private static final List<String> CATEGORIES =
            List.of(
                    "패션", "가구·침구", "가전", "주방", "생활", "디지털", "뷰티", "식품", "스포츠·캠핑", "반려동물", "유아·장난감",
                    "문구·도서", "취미·악기", "건강", "자동차용품");

    @LocalServerPort private int port;
    @Autowired private JdbcClient jdbc;
    @Autowired private Fixtures fixtures;

    private final String email = "new-" + UUID.randomUUID() + "@example.com";

    @Test
    @DisplayName("T-407-1 동의하고 고른 관심사, 출생연도, 성별이 저장되고 내 정보에서 보인다")
    void savesWhatWasAgreed() {
        Instant before = Instant.now().minusSeconds(60);

        assertThat(signup(info(CONSENT, List.of("뷰티", "식품", "뷰티"), 1999, "FEMALE")).status())
                .isEqualTo(201);

        JsonNode saved = Browser.login(port, email, PASSWORD).get(PATH).data();
        assertThat(texts(saved.path("interests"))).containsExactly("뷰티", "식품");
        assertThat(saved.path("birthYear").asInt()).isEqualTo(1999);
        assertThat(saved.path("gender").asText()).isEqualTo("FEMALE");
        assertThat(Instant.parse(saved.path("consentedAt").asText()))
                .isBetween(before, Instant.now().plusSeconds(60));
        assertThat(
                        jdbc.sql(
                                        "SELECT consent_version FROM member_optional_info WHERE member_id = :id")
                                .param("id", memberId())
                                .query(String.class)
                                .single())
                .isEqualTo(CONSENT);
    }

    @Test
    @DisplayName("T-407-1 화면에 있는 카테고리는 모두 고를 수 있고, 셋 다 비워 두어도 된다")
    void acceptsEveryCategoryAndBlanks() {
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));

        assertThat(buyer.post(PATH, info(CONSENT, CATEGORIES, null, null)).status()).isEqualTo(200);
        assertThat(texts(buyer.get(PATH).data().path("interests")))
                .containsExactlyElementsOf(CATEGORIES);

        assertThat(buyer.put(PATH, edited(consentedAt(buyer), null, null, null)).status())
                .isEqualTo(200);
        JsonNode blank = buyer.get(PATH).data();
        assertThat(texts(blank.path("interests"))).isEmpty();
        assertThat(blank.path("birthYear").isNull()).isTrue();
        assertThat(blank.path("gender").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-407-2 동의하지 않아도 가입되고 아무것도 저장하지 않는다")
    void signsUpWithoutConsent() {
        assertThat(signup(null).status()).isEqualTo(201);

        Answer mine = Browser.login(port, email, PASSWORD).get(PATH);
        assertThat(mine.status()).isEqualTo(200);
        assertThat(mine.data().isNull()).isTrue();
        assertThat(rowsOf(memberId())).isZero();
    }

    static Stream<Map<String, Object>> wrong() {
        return Stream.of(
                // 동의했다는 표시가 없거나, 지금의 문구에 동의한 것이 아니다.
                info(null, List.of("뷰티"), 1999, "FEMALE"),
                info("2020-01-01", List.of("뷰티"), 1999, "FEMALE"),
                info(CONSENT, List.of("뷰티", "없는 카테고리"), null, null),
                // 분야는 있지만 손님에게는 '패션'으로 보인다.
                info(CONSENT, List.of("의류"), null, null),
                info(CONSENT, Arrays.asList("뷰티", null), null, null),
                info(CONSENT, List.of(), 1899, null),
                info(CONSENT, List.of(), THIS_YEAR - 13, null),
                info(CONSENT, List.of(), null, "OTHER"));
    }

    @ParameterizedTest
    @MethodSource("wrong")
    @DisplayName("T-407-3 동의가 없거나 맞지 않는 값이면 회원도 만들지 않고, 고치면 같은 이메일로 가입된다")
    void rejectsWrongInfo(Map<String, Object> wrong) {
        Answer rejected = signup(wrong);

        assertThat(rejected.status()).isEqualTo(400);
        assertThat(rejected.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(
                        jdbc.sql("SELECT count(*) FROM members WHERE email = :email")
                                .param("email", email)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(signup(info(CONSENT, List.of("뷰티"), THIS_YEAR - 14, "MALE")).status())
                .isEqualTo(201);
    }

    @Test
    @DisplayName("T-407-4 바꾸면 처음 동의한 때는 그대로이고, 철회하면 줄이 사라지며 다시 동의할 수 있다")
    void changesAndWithdraws() {
        long buyerId = fixtures.member(Role.BUYER);
        Browser buyer = Browser.as(port, buyerId);
        buyer.post(PATH, info(CONSENT, List.of("뷰티"), 1999, "FEMALE"));
        String consentedAt = consentedAt(buyer);

        assertThat(buyer.put(PATH, edited(consentedAt, List.of("식품"), null, "MALE")).status())
                .isEqualTo(200);

        JsonNode changed = buyer.get(PATH).data();
        assertThat(texts(changed.path("interests"))).containsExactly("식품");
        assertThat(changed.path("birthYear").isNull()).isTrue();
        assertThat(changed.path("gender").asText()).isEqualTo("MALE");
        assertThat(changed.path("consentedAt").asText()).isEqualTo(consentedAt);

        assertThat(buyer.delete(PATH).status()).isEqualTo(200);
        assertThat(rowsOf(buyerId)).isZero();
        assertThat(buyer.get(PATH).data().isNull()).isTrue();
        // 답을 못 받아 다시 눌러도 된다.
        assertThat(buyer.delete(PATH).status()).isEqualTo(200);

        assertThat(buyer.post(PATH, info(CONSENT, List.of(), 1999, null)).status()).isEqualTo(200);
        assertThat(rowsOf(buyerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-407-3 고칠 때도 맞지 않는 값이면 전의 것이 남는다")
    void rejectsWrongEdit() {
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        buyer.post(PATH, info(CONSENT, List.of("뷰티"), 1999, "FEMALE"));
        String consentedAt = consentedAt(buyer);

        for (Map<String, Object> wrong :
                List.of(
                        edited(null, List.of("식품"), 1980, "MALE"),
                        edited(consentedAt, List.of("없는 카테고리"), 1980, "MALE"),
                        edited(consentedAt, List.of("식품"), THIS_YEAR - 13, "MALE"),
                        edited(consentedAt, List.of("식품"), 1980, "OTHER"))) {
            Answer rejected = buyer.put(PATH, wrong);
            assertThat(rejected.status()).isEqualTo(400);
            assertThat(rejected.errorCode()).isEqualTo("VALIDATION_ERROR");
        }

        assertThat(buyer.get(PATH).data().path("birthYear").asInt()).isEqualTo(1999);
    }

    @Test
    @DisplayName("T-407-8 한 탭에서 철회한 뒤 옛 화면이 남은 탭에서 저장해도 되살아나지 않는다")
    void doesNotReviveWithdrawn() {
        long buyerId = fixtures.member(Role.BUYER);
        Browser buyer = Browser.as(port, buyerId);
        buyer.post(PATH, info(CONSENT, List.of("뷰티"), 1999, "FEMALE"));
        String seenByOldTab = consentedAt(buyer);
        buyer.delete(PATH);

        assertStale(buyer.put(PATH, edited(seenByOldTab, List.of("뷰티"), 1999, "FEMALE")));

        assertThat(rowsOf(buyerId)).isZero();
        assertThat(buyer.get(PATH).data().isNull()).isTrue();
    }

    @Test
    @DisplayName("T-407-8 철회하고 다시 동의했으면 옛 화면의 저장이나 동의가 새로 적은 것을 덮지 않는다")
    void keepsNewConsent() {
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        buyer.post(PATH, info(CONSENT, List.of("뷰티"), 1999, "FEMALE"));
        String seenByOldTab = consentedAt(buyer);
        buyer.delete(PATH);
        buyer.post(PATH, info(CONSENT, List.of("식품"), null, null));

        assertStale(buyer.put(PATH, edited(seenByOldTab, List.of("뷰티"), 1999, "FEMALE")));
        assertStale(buyer.post(PATH, info(CONSENT, List.of("뷰티"), 1999, "FEMALE")));

        JsonNode saved = buyer.get(PATH).data();
        assertThat(texts(saved.path("interests"))).containsExactly("식품");
        assertThat(saved.path("birthYear").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-407-8 두 탭에서 고치기와 철회를 한꺼번에 해도 철회한 것이 남지 않는다")
    void withdrawalWinsTogether() throws Exception {
        long buyerId = fixtures.member(Role.BUYER);
        Browser buyer = Browser.as(port, buyerId);
        try (ExecutorService tabs = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 20; i++) {
                buyer.post(PATH, info(CONSENT, List.of("뷰티"), 1999, "FEMALE"));
                var edit = edited(consentedAt(buyer), List.of("식품"), 1980, "MALE");
                CyclicBarrier both = new CyclicBarrier(2);
                Future<Integer> edited =
                        tabs.submit(() -> {
                            both.await(10, TimeUnit.SECONDS);
                            return buyer.put(PATH, edit).status();
                        });
                Future<Integer> withdrawn =
                        tabs.submit(() -> {
                            both.await(10, TimeUnit.SECONDS);
                            return buyer.delete(PATH).status();
                        });

                assertThat(edited.get()).isIn(200, 409);
                assertThat(withdrawn.get()).isEqualTo(200);
                assertThat(rowsOf(buyerId)).isZero();
            }
        }
    }

    @Test
    @DisplayName("T-407-5 자기 것만 보고 바꾸고 지운다")
    void touchesOnlyMine() {
        Browser mine = Browser.as(port, fixtures.member(Role.BUYER));
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));
        mine.post(PATH, info(CONSENT, List.of("뷰티"), 1999, "FEMALE"));

        assertThat(other.get(PATH).data().isNull()).isTrue();
        assertStale(other.put(PATH, edited(consentedAt(mine), List.of("식품"), 1980, "MALE")));
        other.post(PATH, info(CONSENT, List.of("식품"), 1980, "MALE"));
        other.delete(PATH);

        assertThat(mine.get(PATH).data().path("birthYear").asInt()).isEqualTo(1999);
    }

    @Test
    @DisplayName("T-407-5 로그인하지 않았거나 CSRF 토큰이 없으면 막는다")
    void needsLogin() {
        Browser visitor = Browser.visit(port);
        Object info = info(CONSENT, List.of("뷰티"), null, null);
        assertThat(visitor.get(PATH).status()).isEqualTo(401);
        assertThat(visitor.post(PATH, info).status()).isEqualTo(401);
        assertThat(visitor.put(PATH, info).status()).isEqualTo(401);
        assertThat(visitor.delete(PATH).status()).isEqualTo(401);

        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        buyer.post(PATH, info);
        assertThat(buyer.deleteWithoutCsrf(PATH).status()).isEqualTo(403);
        assertThat(buyer.get(PATH).data().isNull()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(
            value = Role.class,
            names = {"BUYER"},
            mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("T-407-5 소비자가 아니면 쓰지 않는다")
    void isForBuyers(Role role) {
        long memberId = fixtures.member(role);
        Browser browser = Browser.as(port, memberId);

        assertThat(browser.get(PATH).status()).isEqualTo(403);
        assertThat(browser.post(PATH, info(CONSENT, List.of("뷰티"), null, null)).status())
                .isEqualTo(403);
        assertThat(
                        browser.put(PATH, edited("2026-12-31T00:00:00Z", List.of("뷰티"), null, null))
                                .status())
                .isEqualTo(403);
        assertThat(browser.delete(PATH).status()).isEqualTo(403);
        assertThat(rowsOf(memberId)).isZero();
    }

    private Answer signup(Map<String, Object> optionalInfo) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("nickname", "손님" + UUID.randomUUID().toString().substring(0, 13));
        body.put("optionalInfo", optionalInfo);
        body.put("termsVersion", SignupService.TERMS_VERSION);
        body.put("over14", true);
        return Browser.visit(port).post("/api/auth/signup", body);
    }

    private static Map<String, Object> info(
            String consent, List<String> interests, Integer birthYear, String gender) {
        Map<String, Object> info = new HashMap<>();
        info.put("consent", consent);
        info.put("interests", interests);
        info.put("birthYear", birthYear);
        info.put("gender", gender);
        return info;
    }

    private static Map<String, Object> edited(
            String consentedAt, List<String> interests, Integer birthYear, String gender) {
        Map<String, Object> edited = info(null, interests, birthYear, gender);
        edited.remove("consent");
        edited.put("consentedAt", consentedAt);
        return edited;
    }

    private static String consentedAt(Browser browser) {
        return browser.get(PATH).data().path("consentedAt").asText();
    }

    private static void assertStale(Answer answer) {
        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.errorCode()).isEqualTo("INVALID_STATE");
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(one -> texts.add(one.asText()));
        return texts;
    }

    private long memberId() {
        return jdbc.sql("SELECT id FROM members WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    private long rowsOf(long memberId) {
        return jdbc.sql("SELECT count(*) FROM member_optional_info WHERE member_id = :id")
                .param("id", memberId)
                .query(Long.class)
                .single();
    }
}
