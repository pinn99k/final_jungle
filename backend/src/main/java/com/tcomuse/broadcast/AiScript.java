package com.tcomuse.broadcast;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * AI가 상품과 트렌드를 분석해 쓴 대본. 할 말을 다 적지 않는다. 문장은 방송 중에 AI가 앞에서 한 말과 그때 상황을 보고 만들고, 여기에는 언제 무엇을 말해도 되는지와
 * 말투만 있다.
 *
 * @param basic AI가 답하지 않아 백엔드가 상품 정보로 채운 대본({@link BasicScript})이다
 */
record AiScript(Analysis analysis, List<Story> stories, boolean basic) {

    /** 가격은 상품에만 적는다(R-405). 말하거나 보여 줄 때 이 자리에 상품의 가격을 넣는다. */
    static final String PRICE = "{가격}";

    /** 이야기의 {@code must}에 적는 말. AI라고 밝히기와 상품의 가격은 기업도 AI도 뺄 수 없다. */
    static final String SAYS_AI = "ai";

    static final String SAYS_PRICE = "price";

    /** 임시. 이야기 하나의 예시를 모두 더한 길이다. */
    private static final int MAX_EXAMPLES = 400;

    /** "239,000원", "23만 9천 원". "2027 원피스"와 "지름 120 원형"의 '원'은 돈이 아니고, "3만 원하고"의 '원'은 돈이다. */
    private static final Pattern MONEY =
            Pattern.compile("\\d[\\d,만천백십 ]*원(?!피스)(?<! 원(?=[두목형단통료래]|하(?!고)))");

    private static final String COUNTED =
            "(?:\\d+|한|두|세|네|다섯|여섯|일곱|여덟|아홉|열|몇) ?(?:개|벌|장|켤레|점|세트|병|대|권|봉|팩|상자)";

    private static final String COUNT = "(?:" + COUNTED + "|하나|둘|셋|넷)";

    /**
     * "하나 남았어요", "남은 게 두 벌", "마지막 한 개". "두 개 먹고 남은 것", "10분 남았어요", "마지막 한 장까지 바삭해요"는 재고가 아니다.
     * ai-engine의 sonnet.py가 같은 말을 먼저 뺀다. 여기서만 막으면 말 하나 때문에 대본을 통째로 다시 쓰게 된다.
     */
    private static final Pattern COUNT_LEFT =
            Pattern.compile(
                    COUNT
                            + "(?:밖에|만|뿐|쯤|정도|이|가)? *(?:딱|겨우|안|못)? *남(?:았|아|은)"
                            + "|(?:남은 ?(?:게|건|거|것|수량)|재고)[은는이가]? *(?:이제|지금|딱|겨우|단)? *"
                            + COUNT
                            + "|마지막 (?:남은 )?(?:하나(?:예요|뿐|입니다)|"
                            + COUNTED
                            + "(?!까지))");

    AiScript withStories(List<Story> changed) {
        return new AiScript(analysis, changed, basic);
    }

    /** 이 말투 예시를 쓸 수 없는 까닭. 쓸 수 있으면 비어 있다. */
    static Optional<String> problemWith(Long productId, List<String> examples) {
        String all = String.join("\n", examples);
        if (examples.isEmpty() || all.length() > MAX_EXAMPLES) {
            return Optional.of("말투 예시는 1자부터 400자까지 쓸 수 있습니다.");
        }
        // 대본에 적은 숫자는 상품의 가격이 바뀌어도 그대로라 틀린 값을 말하게 된다.
        if (MONEY.matcher(all).find()) {
            return Optional.of("금액은 숫자로 적을 수 없습니다. 상품의 가격은 {가격}이라고 적어 주세요. 방송할 때의 가격이 들어갑니다.");
        }
        if (productId == null && all.contains(PRICE)) {
            return Optional.of("상품이 없는 이야기에는 {가격}을 쓸 수 없습니다.");
        }
        if (countsLeft(all)) {
            return Optional.of("남은 수량은 적을 수 없습니다. 방송 전에 팔리면 틀린 말이 됩니다. 얼마 안 남으면 방송할 때 세어서 알립니다.");
        }
        return Optional.empty();
    }

    static boolean countsLeft(String text) {
        return COUNT_LEFT.matcher(text).find();
    }

    /**
     * @param plan 왜 이렇게 방송하는지
     * @param order 소개할 순서대로 적은 상품 번호. 방송의 모든 상품이 한 번씩 있다
     * @param worries 손님이 사기 전에 망설일 것
     */
    record Analysis(List<Finding> now, String plan, List<Long> order, List<String> worries) {}

    /** 트렌드 하나와 그 출처. 우리 서비스의 기록처럼 열어 볼 곳이 없으면 {@code url}이 {@code null}이다. */
    record Finding(String say, String source, String url) {}

    /**
     * 이야기 하나.
     *
     * @param productId 인사처럼 상품이 없으면 {@code null}이다
     * @param must 이 이야기가 맡은 꼭 할 말. 하나라도 있으면 뺄 수 없다
     * @param facts 말의 근거. {@code p1001.무게}는 1001번 상품의 '무게' 칸, {@code q1}은 기업의 답이다
     * @param when 이 이야기를 꺼내는 때
     * @param examples 말투 예시. 가격은 바뀔 수 있어 숫자 대신 {@code {가격}}이라고 적는다
     * @param edited 기업이 예시를 고쳤다
     * @param removed 기업이 뺐다
     * @param event 방송 중에 이 일이 생기면 알리는 말이다. 보통 이야기는 {@code null}이다
     */
    record Story(
            String id,
            Long productId,
            String topic,
            List<String> must,
            List<String> facts,
            List<String> when,
            List<String> examples,
            boolean edited,
            boolean removed,
            AiEvent event) {

        Story withExamples(List<String> written) {
            return new Story(
                    id, productId, topic, must, facts, when, written, true, removed, event);
        }

        Story withRemoved(boolean gone) {
            return new Story(
                    id, productId, topic, must, facts, when, examples, edited, gone, event);
        }

        /** 이 이야기의 예시로 쓸 수 없는 까닭. 쓸 수 있으면 비어 있다. */
        Optional<String> problemWith(List<String> written) {
            if (event != null) {
                Optional<String> wrong =
                        written.stream()
                                .map(event::problemWith)
                                .flatMap(Optional::stream)
                                .findFirst();
                if (wrong.isPresent()) {
                    return wrong;
                }
            }
            return AiScript.problemWith(productId, written);
        }
    }

    /**
     * 상품 정보에 없어 기업에게 묻는 것. {@code productId}가 {@code null}이면 모든 상품에 대한 것이고, 비워 둔 답은 {@code null}이다.
     *
     * @param savedAt 전에 적은 답을 가져왔으면 그 답을 적은 때. 이번에 새로 물었으면 {@code null}이다
     */
    record Question(String id, Long productId, String question, String answer, Instant savedAt) {

        Question withAnswer(String next) {
            return new Question(id, productId, question, next, savedAt);
        }
    }
}
