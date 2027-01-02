package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiMaterial.Asked;
import com.tcomuse.broadcast.AiScript.Analysis;
import com.tcomuse.broadcast.AiScript.Story;
import com.tcomuse.product.ProductSheet;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** ai-engine에 물어볼 것과 대본을 써 달라고 한다. 답의 모양은 ai-engine이, 우리 상품과 맞는지는 여기서 확인한다. 맞지 않으면 버린다. */
@Component
class AiWriter {

    /** 임시. 진짜 모델로 잰 뒤에 다시 정한다. */
    private static final Duration ASK_TIMEOUT = Duration.ofMinutes(1);

    /** 임시. 진짜 모델로 잰 뒤에 다시 정한다. */
    static final Duration WRITE_TIMEOUT = Duration.ofMinutes(5);

    /** 임시. 주문 이야기는 1분에 한 번까지라, 다섯이면 같은 말은 빨라야 5분 뒤에 나온다. */
    private static final int MAX_LINES = 5;

    private record Questions(List<Asked> questions) {}

    private record Written(
            String plan,
            List<Long> order,
            List<String> worries,
            List<WrittenStory> stories,
            List<WrittenEvent> events) {}

    private record WrittenStory(
            Long productId,
            String topic,
            List<String> must,
            List<String> facts,
            List<String> when,
            List<String> examples) {}

    private record WrittenEvent(AiEvent event, List<String> examples) {}

    private final String url;
    private final RestClient asking;
    private final RestClient writing;

    AiWriter(@Value("${app.ai-engine.url}") String url) {
        this.url = url;
        this.asking = client(ASK_TIMEOUT);
        this.writing = client(WRITE_TIMEOUT);
    }

    /** 주소를 비워 두면 AI를 부르지 않는다. */
    boolean isOn() {
        return !url.isBlank();
    }

    List<Asked> ask(AiMaterial material) {
        Questions answer = send(asking, "/scripts/questions", material, Questions.class);
        require(answer != null && answer.questions() != null, "물어볼 것이 없다");
        Set<Long> products = idsOf(material);
        List<Asked> questions = new ArrayList<>();
        for (Asked each : answer.questions()) {
            require(isKnown(each.productId(), products), "방송에 없는 상품을 물었다");
            require(each.question() != null && !each.question().isBlank(), "빈 질문이 있다");
            questions.add(new Asked(each.productId(), each.question().strip()));
        }
        return questions;
    }

    /**
     * @param job 도중에 그만두게 할 때 쓰는 이름. 없으면 {@code null}이다
     */
    AiScript write(AiMaterial material, String job) {
        String path = job == null ? "/scripts" : "/scripts?job=" + job;
        Written written = send(writing, path, material, Written.class);
        require(
                written != null
                        && written.plan() != null
                        && written.order() != null
                        && written.worries() != null
                        && written.stories() != null,
                "대본에 빠진 칸이 있다");
        Set<Long> products = idsOf(material);
        Set<String> sources = material.sources();
        List<Story> stories = new ArrayList<>();
        for (WrittenStory each : written.stories()) {
            check(each, products);
            // 비워 둔 질문을 적고 모른다고 말하는 이야기는 맞지만, 화면에 기업의 답이 근거라고 보이면 안 된다.
            List<String> facts = new ArrayList<>(each.facts());
            facts.removeAll(material.unanswered());
            require(sources.containsAll(facts), "근거가 상품 정보에 없다");
            stories.add(
                    new Story(
                            "s" + (stories.size() + 1),
                            each.productId(),
                            each.topic(),
                            each.must(),
                            facts,
                            each.when(),
                            each.examples(),
                            false,
                            false,
                            null));
        }
        // 기업이 뺄 수 없는 말이라 대본에 처음부터 있어야 한다.
        require(says(stories, null, AiScript.SAYS_AI), "AI라고 밝히는 이야기가 없다");
        require(
                products.stream().allMatch(id -> says(stories, id, AiScript.SAYS_PRICE)),
                "가격을 말하지 않는 상품이 있다");
        for (AiEvent event : AiEvent.values()) {
            stories.add(event.story("s" + (stories.size() + 1), linesFor(event, written.events())));
        }
        return new AiScript(
                new Analysis(
                        material.trends(),
                        written.plan(),
                        everyProduct(written.order(), material),
                        written.worries()),
                stories,
                false);
    }

    /** AI가 쓴 말 가운데 쓸 수 있는 것. 하나도 없으면 정해 둔 말이다. 이것 때문에 대본을 버리고 돈을 들여 다시 쓰지는 않는다. */
    private static List<String> linesFor(AiEvent event, List<WrittenEvent> written) {
        List<String> lines =
                Stream.ofNullable(written)
                        .flatMap(List::stream)
                        .filter(each -> each.event() == event && each.examples() != null)
                        .flatMap(each -> each.examples().stream())
                        .filter(line -> event.problemWith(line).isEmpty())
                        .distinct()
                        .limit(MAX_LINES)
                        .toList();
        boolean usable = AiScript.problemWith(null, lines).isEmpty();
        return usable ? lines : event.basic();
    }

    /** 순서가 조금 틀렸다고 대본을 버리면 돈을 들여 다시 써야 한다. 모르는 번호는 빼고, 빠진 상품은 담은 순서대로 뒤에 붙인다. */
    private static List<Long> everyProduct(List<Long> order, AiMaterial material) {
        Set<Long> all = new LinkedHashSet<>(order);
        all.retainAll(idsOf(material));
        material.products().forEach(product -> all.add(product.id()));
        return List.copyOf(all);
    }

    private static void check(WrittenStory story, Set<Long> products) {
        require(
                story.topic() != null
                        && story.must() != null
                        && story.facts() != null
                        && story.when() != null
                        && story.examples() != null,
                "이야기에 빠진 칸이 있다");
        require(isKnown(story.productId(), products), "방송에 없는 상품의 이야기가 있다");
        AiScript.problemWith(story.productId(), story.examples())
                .ifPresent(problem -> {
                    throw new IllegalStateException(problem);
                });
    }

    private static boolean says(List<Story> stories, Long productId, String must) {
        return stories.stream()
                .anyMatch(story ->
                        (productId == null || productId.equals(story.productId()))
                                && story.must().contains(must));
    }

    private static boolean isKnown(Long productId, Set<Long> products) {
        return productId == null || products.contains(productId);
    }

    private static Set<Long> idsOf(AiMaterial material) {
        return material.products().stream().map(ProductSheet::id).collect(Collectors.toSet());
    }

    private static void require(boolean right, String problem) {
        if (!right) {
            throw new IllegalStateException("ai-engine의 답을 버린다: " + problem);
        }
    }

    /** 쓰던 대본을 그만두게 한다. 그러지 않으면 아무도 받지 않는 대본에 몇 분 동안 돈이 나간다. */
    void giveUp(String job) {
        asking.delete().uri(url + "/scripts?job=" + job).retrieve().toBodilessEntity();
    }

    private <T> T send(RestClient client, String path, AiMaterial material, Class<T> answer) {
        return client.post().uri(url + path).body(material).retrieve().body(answer);
    }

    private static RestClient client(Duration timeout) {
        // uvicorn은 HTTP/2로 바꾸자는 요청을 알아듣지 못하고 경고를 남긴다.
        HttpClient http =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(3))
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return RestClient.builder().requestFactory(factory).build();
    }
}
