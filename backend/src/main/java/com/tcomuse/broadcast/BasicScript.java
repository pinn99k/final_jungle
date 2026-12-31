package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiMaterial.Asked;
import com.tcomuse.broadcast.AiScript.Analysis;
import com.tcomuse.broadcast.AiScript.Question;
import com.tcomuse.broadcast.AiScript.Story;
import com.tcomuse.product.ProductFacts.Fact;
import com.tcomuse.product.ProductSheet;
import java.util.ArrayList;
import java.util.List;

/**
 * AI가 답하지 않을 때 백엔드가 주는 물어볼 것과 대본. 틀은 정해 두고 상품 정보와 기업의 답으로 채워, 상품마다 다르고 적히지 않은 것은 말하지 않는다. 문구는 모두
 * 임시다.
 */
final class BasicScript {

    /** 임시. 빈칸이 많아도 이만큼만 묻는다. 상품마다 돌아가며 하나씩 고른다. */
    private static final int MAX_BLANKS = 6;

    /** 임시. 상품 하나에서 이야기로 만들 정보의 수. */
    private static final int MAX_FEATURES = 6;

    /** 임시. 치수표처럼 긴 것은 읽어 주지 않는다. */
    private static final int LONGEST_TO_SAY = 150;

    private final List<Story> stories = new ArrayList<>();

    private BasicScript() {}

    static List<Asked> questions(AiMaterial material) {
        List<Asked> questions = new ArrayList<>();
        int most =
                material.products().stream()
                        .mapToInt(product -> product.blanks().size())
                        .max()
                        .orElse(0);
        for (int i = 0; i < most; i++) {
            for (ProductSheet product : material.products()) {
                if (i < product.blanks().size() && questions.size() < MAX_BLANKS) {
                    Asked blank = new Asked(product.id(), asking(product.blanks().get(i)));
                    // 답한 것이 자리를 차지하면 남은 빈칸을 끝내 묻지 못한다.
                    if (!material.knows(blank)) {
                        questions.add(blank);
                    }
                }
            }
        }
        // 상품을 올릴 때 묻지 않는 것이라 늘 비어 있다.
        questions.add(new Asked(null, "주문하면 언제 보내 주시나요?"));
        questions.add(new Asked(null, "교환이나 반품은 어떻게 하나요?"));
        return questions;
    }

    private static String asking(ProductSheet.Blank blank) {
        String question = topic(blank.label()) + " 어떻게 되나요?";
        return blank.choices().isEmpty()
                ? question
                : question + " (%s)".formatted(String.join(", ", blank.choices()));
    }

    static AiScript write(AiMaterial material) {
        BasicScript script = new BasicScript();
        script.add(
                null,
                "인사",
                List.of(AiScript.SAYS_AI),
                List.of(),
                List.of("방송을 켰을 때", "새 손님이 여럿 들어왔을 때"),
                "안녕하세요. 저는 %s 방송을 맡은 AI예요.".formatted(whose(material.company())));
        material.products().forEach(script::introduce);
        material.answers().stream()
                .filter(question -> question.answer() != null)
                .forEach(script::tellAnswer);
        script.add(
                null,
                "질문 받기",
                List.of(),
                List.of(),
                List.of("채팅이 조용할 때"),
                "궁금한 게 있으면 채팅으로 물어봐 주세요. 적혀 있는 건 바로 답하고, 모르는 건 모른다고 할게요.");
        script.add(
                null,
                "끝인사",
                List.of(),
                List.of(),
                List.of("방송을 끝낼 때"),
                "오늘 방송은 여기까지예요. 함께해 주셔서 고마워요.");
        for (AiEvent event : AiEvent.values()) {
            script.stories.add(event.story(script.nextId(), event.basic()));
        }
        Analysis analysis =
                new Analysis(
                        List.of(),
                        "담은 순서대로, 상품에 적힌 정보와 채워 주신 답만 이야기해요.",
                        material.products().stream().map(ProductSheet::id).toList(),
                        List.of());
        return new AiScript(analysis, script.stories, true);
    }

    /** 상점과 상품의 이름은 꼭 할 말에 들어간다. "3만원샵", "[마지막 1개] 니트"를 그대로 넣으면 그 말이 통째로 빠진다. */
    private static boolean canSay(String name) {
        return AiScript.problemWith(null, List.of(name)).isEmpty();
    }

    private static String whose(String company) {
        return canSay(company) ? company + "의" : "이";
    }

    private void introduce(ProductSheet product) {
        String name = canSay(product.name()) ? product.name() : "이 상품";
        add(
                product.id(),
                "가격",
                List.of(AiScript.SAYS_PRICE),
                List.of(AiMaterial.source(product, "name"), AiMaterial.source(product, "price")),
                List.of("이 상품을 처음 꺼낼 때", "가격을 물었을 때"),
                "지금 보시는 건 %s, 가격은 %s이에요.".formatted(name, AiScript.PRICE));
        product.features().stream()
                .filter(fact -> fact.value().length() <= LONGEST_TO_SAY)
                .limit(MAX_FEATURES)
                .forEach(fact -> tell(product, fact));
    }

    private void tell(ProductSheet product, Fact fact) {
        add(
                product.id(),
                fact.label(),
                List.of(),
                List.of(AiMaterial.source(product, fact.label())),
                List.of("%s 이야기가 나왔을 때".formatted(fact.label())),
                topic(fact.label()) + " " + closed(fact.value()));
    }

    /** "무게는", "핏은". 받침이 있으면 '은'이다. */
    private static String topic(String word) {
        return word + (endsOpen(word) ? "는" : "은");
    }

    /** "검은색이에요.", "나일론 30%입니다." 읽는 법을 모르는 글자로 끝나면 받침이 없어도 되는 말로 맺는다. */
    private static String closed(String value) {
        char last = value.charAt(value.length() - 1);
        if (".!?~".indexOf(last) >= 0) {
            return value;
        }
        if (last == '요' || value.endsWith("니다")) {
            return value + ".";
        }
        if (last < '가' || last > '힣') {
            return value + "입니다.";
        }
        return value + (endsOpen(value) ? "예요." : "이에요.");
    }

    private static boolean endsOpen(String word) {
        int last = word.charAt(word.length() - 1);
        return last >= '가' && last <= '힣' && (last - '가') % 28 == 0;
    }

    private void tellAnswer(Question answered) {
        // 기업에게 보인 고를 답은 손님이 묻는 말이 아니다.
        String question = answered.question().replaceFirst(" \\(.*\\)$", "");
        add(
                answered.productId(),
                "사장님이 알려 준 것",
                List.of(),
                List.of(answered.id()),
                List.of("“%s” 하고 물었을 때".formatted(question)),
                answered.answer());
    }

    /** 금액이 든 답처럼 대본에 적을 수 없는 말은 뺀다. */
    private void add(
            Long productId,
            String topic,
            List<String> must,
            List<String> facts,
            List<String> when,
            String example) {
        List<String> examples = List.of(example);
        if (AiScript.problemWith(productId, examples).isEmpty()) {
            stories.add(
                    new Story(
                            nextId(), productId, topic, must, facts, when, examples, false, false,
                            null));
        }
    }

    private String nextId() {
        return "s" + (stories.size() + 1);
    }
}
