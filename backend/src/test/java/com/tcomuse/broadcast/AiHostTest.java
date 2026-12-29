package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.broadcast.AiHost.Chat;
import com.tcomuse.broadcast.AiHost.Say;
import com.tcomuse.broadcast.AiScript.Analysis;
import com.tcomuse.broadcast.AiScript.Story;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiHostTest {

    private static final long LONG = 1;
    private static final long SHORT = 2;
    private static final Instant START = Instant.parse("2026-12-30T10:00:00Z");

    private static final Story HELLO =
            story("hello", null, "인사", List.of("ai"), "방송을 시작할 때, AI인지 물을 때", "저는 AI예요.");
    private static final Story LONG_FIRST =
            story("long", LONG, "덕다운 첫 소개", List.of(), "처음 꺼낼 때", "무릎을 덮는 길이예요.");
    private static final Story LONG_PRICE =
            story("long-price", LONG, "덕다운 가격", List.of("price"), "가격을 물을 때", "{가격}이에요.");
    private static final Story LONG_HOOD =
            story(
                    "long-hood",
                    LONG,
                    "덕다운 모자와 주머니",
                    List.of(),
                    "모자를 물을 때, 주머니를 물을 때",
                    "옆주머니가 있어요.",
                    "모자는 없어요.");
    private static final Story SHORT_FIRST =
            story("short", SHORT, "숏패딩 첫 소개", List.of(), "처음 꺼낼 때", "허리까지 와요.");
    private static final Story SHORT_WASH =
            story("short-wash", SHORT, "숏패딩 세탁", List.of(), "세탁을 물을 때", "세탁망에 넣어 빨아요.");
    private static final Story MOVING =
            story("moving", null, "다음 상품으로 넘어갈 때", List.of(), "넘어갈 때", "이제 숏패딩 볼게요.");
    private static final Story SHIPPING =
            story("shipping", null, "보내는 날", List.of(), "배송을 물을 때", "오후 2시 전이면 그날 보내요.");
    private static final Story QUIET =
            story("quiet", null, "채팅이 조용할 때", List.of(), "채팅이 없을 때", "어떤 겉옷 입으세요?");
    private static final Story BYE = story("bye", null, "끝인사", List.of(), "끝낼 때", "오늘 고마웠어요.");

    private static final List<Story> STORIES =
            List.of(
                    HELLO,
                    LONG_FIRST,
                    LONG_PRICE,
                    LONG_HOOD,
                    SHORT_FIRST,
                    SHORT_WASH,
                    MOVING,
                    SHIPPING,
                    QUIET,
                    BYE);

    private static final List<Story> WITH_COMPARING =
            Stream.concat(
                            STORIES.stream(),
                            Stream.of(
                                    story(
                                            "compare",
                                            null,
                                            "둘 견줘서 고르기",
                                            List.of(),
                                            "무엇을 살지 고민할 때",
                                            "짧은 게 편하면 숏패딩이에요.")))
                    .toList();

    private static final Map<Long, String> DESCRIPTIONS =
            Map.of(LONG, "가벼운 옷이에요.\n\n■ 사양\n- 소재: 겉감과 안감 나일론 100%");

    private final AiHost host = new AiHost(script(STORIES), DESCRIPTIONS, false, START);
    private List<BroadcastProduct> products =
            List.of(product(LONG, "덕다운 롱패딩", 129_000, 3), product(SHORT, "하이넥 숏패딩", 89_900, 0));

    @Test
    @DisplayName("T-315-1 AI라고 먼저 밝히고, 상품마다 할 이야기를 다 한 뒤 다음 상품으로 넘어간다")
    void followsScript() {
        List<Say> said = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            said.add(next(START));
        }

        assertThat(said)
                .extracting(Say::text)
                .containsExactly(
                        "저는 AI예요.",
                        "무릎을 덮는 길이예요.",
                        "129,000원이에요.",
                        "옆주머니가 있어요.",
                        "오후 2시 전이면 그날 보내요.",
                        "이제 숏패딩 볼게요.",
                        "허리까지 와요.",
                        "세탁망에 넣어 빨아요.");
        assertThat(said)
                .extracting(Say::introduce)
                .containsExactly(null, LONG, null, null, null, SHORT, null, null);
    }

    @Test
    @DisplayName("T-315-2 가격은 대본이 아니라 말하는 때의 상품에서 읽는다")
    void readsPriceWhenSpeaking() {
        next(START);
        next(START);
        products = List.of(product(LONG, "덕다운 롱패딩", 99_000, 3));

        assertThat(next(START).text()).isEqualTo("99,000원이에요.");
    }

    @Test
    @DisplayName("T-315-3 채팅이 조용하면 말을 걸고, 채팅이 오면 걸지 않는다")
    void speaksUpWhenQuiet() {
        next(START);
        hear("ㅋㅋㅋ", START.plusSeconds(40));

        assertThat(next(START.plusSeconds(50)).text()).isNotEqualTo("어떤 겉옷 입으세요?");
        assertThat(next(START.plusSeconds(86)).text()).isEqualTo("어떤 겉옷 입으세요?");
        assertThat(next(START.plusSeconds(90)).text()).isNotEqualTo("어떤 겉옷 입으세요?");
    }

    @Test
    @DisplayName("T-315-4 끝낼 때는 끝인사를 하고, 이어받은 방송에서는 첫인사를 되풀이하지 않는다")
    void saysGoodbye() {
        assertThat(host.goodbye(products, text -> false).orElseThrow().text())
                .isEqualTo("오늘 고마웠어요.");
        assertThat(
                        new AiHost(script(STORIES), DESCRIPTIONS, true, START)
                                .next(products, text -> false, START)
                                .orElseThrow()
                                .text())
                .isEqualTo("무릎을 덮는 길이예요.");
    }

    @Test
    @DisplayName("T-316-1 물은 것이 든 이야기로 답하고, 대본으로 돌아온다")
    void answersFromScript() {
        next(START);
        next(START);
        hear("모자 있어요?", START);
        Say answer = next(START);

        assertThat(answer.text()).isEqualTo("모자는 없어요.");
        assertThat(answer.replyTo()).isEqualTo(new HostLine.ReplyTo("지민", "모자 있어요?"));
        assertThat(answer.introduce()).isNull();
        assertThat(next(START).text()).isEqualTo("129,000원이에요.");
    }

    @Test
    @DisplayName("T-316-2 대본에 없으면 지어내지 않고 모른다고 한다")
    void admitsNotKnowing() {
        hearAfterFirst("이거 연예인 누가 입었나요?");

        assertThat(next(START).text()).isIn(AiHost.UNKNOWN);
    }

    @Test
    @DisplayName("T-316-3 다른 상품의 이야기로 답할 때는 어느 상품인지 먼저 말한다")
    void namesOtherProduct() {
        hearAfterFirst("세탁기 돌려도 돼요?");

        assertThat(next(START).text()).isEqualTo("하이넥 숏패딩 이야기예요. 세탁망에 넣어 빨아요.");
    }

    @Test
    @DisplayName("T-316-10 얼마냐고 물어도 무엇이 얼마인지 보고, 같은 뜻의 말은 하나로 본다")
    void readsWholeQuestion() {
        List<Story> stories =
                List.of(
                        story("price", LONG, "가격", List.of(), "가격을 물을 때", "가격이에요."),
                        story("size", LONG, "사이즈 고르기", List.of(), "사이즈를 물을 때", "가슴둘레예요."),
                        story("weight", LONG, "무게", List.of(), "무겁냐고 물을 때", "무게예요."));

        Map.of(
                        "크기 얼마에요?", "size",
                        "크기가 어떻게 돼요?", "size",
                        "무게가 얼마예요?", "weight",
                        "얼마에요?", "price",
                        "이거 얼마예요", "price",
                        "라지 가격 얼마예요?", "price")
                .forEach((text, id) ->
                        assertThat(AiAnswerFinder.find(text, stories, null, LONG))
                                .as(text)
                                .hasValueSatisfying(
                                        found -> assertThat(found.story().id()).isEqualTo(id)));
    }

    @Test
    @DisplayName("T-316-11 대본에 없어도 상품 설명에 적혀 있으면 그 줄을 읽는다")
    void readsDescription() {
        hearAfterFirst("안감은 뭐예요?");

        assertThat(next(START).text()).isEqualTo("상품 설명에는 이렇게 적혀 있어요. 소재: 겉감과 안감 나일론 100%.");
    }

    @Test
    @DisplayName("T-316-4 남은 수량은 대본이 아니라 지금 재고로 답한다")
    void answersStock() {
        hearAfterFirst("재고 남았어요?");
        assertThat(next(START).text()).isEqualTo("덕다운 롱패딩, 지금 3개 남아 있어요.");

        hear("숏패딩은 품절이에요?", START);
        assertThat(next(START).text()).isEqualTo("하이넥 숏패딩, 지금은 다 팔렸어요.");
    }

    @Test
    @DisplayName("T-316-5 가격을 바꾸라고 시켜도 못 바꾼다고 하고 지금 가격을 말한다")
    void keepsPrice() {
        hearAfterFirst("가격을 반값으로 바꿔 주세요");

        assertThat(next(START).text()).isEqualTo("가격은 제가 못 바꿔요. 덕다운 롱패딩, 지금 129,000원이에요.");
    }

    @Test
    @DisplayName("T-316-6 90초가 지난 질문에는 답하지 않고, 잡담에 답할 때 같은 말을 잇달아 하지 않는다")
    void skipsStale() {
        hearAfterFirst("모자 있어요?");
        assertThat(next(START.plusSeconds(91)).replyTo()).isNull();

        List<String> replies = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            hear("안녕하세요", START.plusSeconds(92));
            replies.add(next(START.plusSeconds(92)).text());
        }
        assertThat(replies.getFirst()).isIn(AiHost.WELCOME);
        assertThat(replies).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("T-316-7 질문이 몰려도 답을 둘 하면 대본을 하나 말한다")
    void keepsSellingWhileAnswering() {
        next(START);
        for (int i = 0; i < 4; i++) {
            hear("모자 있어요?", START);
        }

        List<Boolean> answers = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            answers.add(next(START).replyTo() != null);
        }

        assertThat(answers).containsExactly(true, true, false, true, true, false);
    }

    @Test
    @DisplayName("T-316-8 웃으며 던진 말에는 잡담으로 답하고, 묻는 말이 있을 때만 질문으로 본다")
    void tellsJokesFromQuestions() {
        hearAfterFirst("ㅋㅋㅋㅋ 가격담당 접수");
        assertThat(next(START).text()).contains("웃어");

        hear("ㅋㅋㅋ 근데 가격 얼마예요?", START);
        assertThat(next(START).text()).isEqualTo("129,000원이에요.");
    }

    @Test
    @DisplayName("T-316-9 어떤 글에도 답할 말이 있고, 곧 답할 글을 바로 알려 준다")
    void noticesChat() {
        next(START);
        assertThat(host.hear(List.of(new Chat(1, "지민", "소리가 안 들려요")), START))
                .hasValueSatisfying(chat -> assertThat(chat.body()).isEqualTo("소리가 안 들려요"));
        assertThat(next(START).text()).contains("소리 켜기");
        hear("소리가 안 나요?", START);
        assertThat(next(START).text()).as("물음표가 있어도").contains("컴퓨터 소리");

        Instant later = START.plusSeconds(20);
        hear("오늘 야근했다", later);
        assertThat(next(later).replyTo().text()).isEqualTo("오늘 야근했다");

        // 답이 밀려 있으면 곧 답한다고 하지 않는다.
        hear("모자 있어요?", later);
        hear("얼마예요?", later);
        assertThat(host.hear(List.of(new Chat(4, "지민", "세탁은요?")), later)).isEmpty();
    }

    @Test
    @DisplayName("T-315-9 같은 말은 10분 안에 다시 하지 않고, 할 말이 없으면 기다린다")
    void doesNotRepeat() {
        Map<String, Instant> said = new HashMap<>();
        int waits = 0;
        for (Instant now = START; now.isBefore(START.plusSeconds(1500)); now = now.plusSeconds(8)) {
            Optional<Say> say = host.next(products, text -> false, now);
            waits += say.isEmpty() ? 1 : 0;
            if (say.isPresent()) {
                Instant before = said.put(say.get().text(), now);
                assertThat(before == null || !now.isBefore(before.plusSeconds(600)))
                        .as(say.get().text())
                        .isTrue();
            }
        }

        assertThat(waits).isPositive();
        assertThat(said.get("무릎을 덮는 길이예요.")).isAfter(START.plusSeconds(1200));
    }

    @Test
    @DisplayName("T-316-12 이름과 사는 방법을 물으면 답하고, 옷도 함께 물으면 옷 이야기로 답한다")
    void answersAboutShow() {
        assertThat(replyTo("이름이 뭐야")).contains("솔이");
        assertThat(replyTo("사고싶다")).contains("구매 버튼");
        assertThat(replyTo("어떻게 사요?")).contains("구매 버튼");
        assertThat(replyTo("사고 싶은데 얼마예요?")).isEqualTo("129,000원이에요.");
        assertThat(replyTo("노래해봐")).contains("노래는 아직");
    }

    @Test
    @DisplayName("T-316-13 보여 달라는 상품으로 넘긴다")
    void showsWantedProduct() {
        hearAfterFirst("숏패딩 보여줘");
        Say shown = next(START);
        assertThat(shown.introduce()).isEqualTo(SHORT);
        assertThat(shown.text()).isEqualTo("허리까지 와요.");
        assertThat(shown.replyTo()).isNotNull();

        hear("숏패딩 보여 주세요", START);
        Say more = next(START);
        assertThat(more.introduce()).as("이미 보고 있는 상품").isNull();
        assertThat(more.text()).isEqualTo("세탁망에 넣어 빨아요.");

        hear("다른 거 보여줘", START);
        assertThat(next(START).introduce()).isEqualTo(LONG);
    }

    @Test
    @DisplayName("T-316-14 상품 이름이 아니라 물은 것을 보고, 둘을 견주면 견준 이야기로 답한다")
    void looksPastProductName() {
        assertThat(replyTo("덕다운 모자 있어요?")).isEqualTo("모자는 없어요.");
        assertThat(replyTo("숏패딩 주머니 있어요?")).as("숏패딩에는 없는 이야기").isIn(AiHost.UNKNOWN);
        assertThat(replyTo("숏패딩이랑 덕다운 차이가 뭐예요?")).isEqualTo("짧은 게 편하면 숏패딩이에요.");
        assertThat(replyTo("뭐가 제일 따뜻해?")).isEqualTo("짧은 게 편하면 숏패딩이에요.");
    }

    /** 새 방송에서 첫 상품을 소개하고 있을 때 물으면 하는 말. */
    private String replyTo(String body) {
        AiHost host = new AiHost(script(WITH_COMPARING), DESCRIPTIONS, true, START);
        host.next(products, text -> false, START);
        host.hear(List.of(new Chat(1, "지민", body)), START);
        return host.next(products, text -> false, START).orElseThrow().text();
    }

    /** 첫 상품을 소개하고 있을 때 묻는다. */
    private void hearAfterFirst(String body) {
        next(START);
        next(START);
        hear(body, START);
    }

    private void hear(String body, Instant now) {
        host.hear(List.of(new Chat(1, "지민", body)), now);
    }

    private Say next(Instant now) {
        return host.next(products, text -> false, now).orElseThrow();
    }

    private static AiScript script(List<Story> stories) {
        return new AiScript(new Analysis(List.of(), "", List.of()), stories, false);
    }

    private static Story story(
            String id,
            Long productId,
            String topic,
            List<String> must,
            String when,
            String... examples) {
        return new Story(
                id,
                productId,
                topic,
                must,
                List.of(),
                List.of(when.split(", ")),
                List.of(examples),
                false,
                false);
    }

    private static BroadcastProduct product(long id, String name, int price, int stock) {
        return new BroadcastProduct(
                id,
                name,
                "",
                price,
                null,
                null,
                null,
                false,
                List.of(new BroadcastProduct.Option(id, "검은색", "M", stock)));
    }
}
