package com.tcomuse.broadcast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.tcomuse.product.ProductFacts;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** ai-engine의 AI 진행자(#315). 주소와 모양은 {@code docs/api.md} 5장에 있다. */
@Component
class AiHostEngine {

    /** 임시. 묻는 간격이 0.5초라 이보다 늦으면 그 차례는 버리고 다음에 다시 묻는다. */
    private static final Duration BEAT_TIMEOUT = Duration.ofSeconds(2);

    /** 임시. 긴 말의 뒤쪽 소리는 앞쪽을 말하는 동안 만들어서 기다릴 수 있다. */
    private static final Duration SOUND_TIMEOUT = Duration.ofSeconds(10);

    record Option(String color, String size, int stock) {}

    record Product(
            long id,
            String name,
            String kind,
            int price,
            String description,
            List<Option> options,
            List<ProductFacts.Fact> features,
            List<ProductFacts.Fact> notices) {}

    record Answered(Long productId, String question, String answer) {}

    record Story(
            String id,
            Long productId,
            String topic,
            List<String> must,
            List<String> facts,
            List<String> when,
            List<String> examples,
            AiEvent event) {}

    /**
     * 방송 하나를 진행하는 데 드는 것.
     *
     * @param now "2026년 12월 31일 목요일 저녁"처럼 말로 적은 방송 시각
     * @param minutes 방송할 시간. 도중에 다시 준비하면 남은 시간이다
     * @param strict 시험 방송이라, AI를 못 부르면 승인한 예시로 갈아타지 않고 멈춘다
     */
    record Prepare(
            String title,
            String company,
            String now,
            double minutes,
            List<Product> products,
            List<Answered> answers,
            List<Long> order,
            List<String> worries,
            List<Story> stories,
            boolean strict) {}

    /**
     * 시험 방송을 켤 수 있는지.
     *
     * @param missing 빠진 것. {@code docs/api.md} 5장에 있다
     * @param spentUsd 오늘 쓴 돈. 대본과 방송을 모두 더한다
     */
    record Ready(List<String> missing, double spentUsd, double limitUsd, boolean fakeVoice) {}

    /** 방송에서 생긴 일 하나. 종류마다 쓰는 칸이 다르다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Event(
            String type,
            Long id,
            String name,
            String text,
            Integer count,
            Long productId,
            List<Option> options,
            Integer price) {

        static Event chat(long id, String nickname, String text) {
            return new Event("chat", id, nickname, text, null, null, null, null);
        }

        static Event join(int count) {
            return new Event("join", null, null, null, count, null, null, null);
        }

        /** 누가 샀는지는 보내지 않는다. 모두가 듣는 방송에서 부르면 안 된다. */
        static Event order(long productId) {
            return new Event("order", null, null, null, null, productId, null, null);
        }

        static Event stock(long productId, List<Option> options) {
            return new Event("stock", null, null, null, null, productId, options, null);
        }

        static Event price(long productId, int price) {
            return new Event("price", null, null, null, null, productId, null, price);
        }
    }

    /** 한 번에 알리는 일의 수. ai-engine이 받는 수({@code app/host/studio.py})와 같다. */
    static final int MOST_EVENTS = 500;

    /**
     * @param turn {@code events} 한 묶음의 번호. 준비시킬 때마다 1부터 센다. 답을 못 받아 다시 보낼 때는 같은 번호를 써서, ai-engine이
     *     두 번 듣지 않게 한다
     */
    record Beat(long seen, long turn, boolean open, List<Event> events) {}

    enum State {
        PREPARING,
        READY,
        LIVE,
        ENDED,
        BROKEN;

        @JsonCreator
        static State of(String json) {
            return valueOf(json.toUpperCase(Locale.ROOT));
        }
    }

    record Sound(String key, long ms) {}

    /** 그사이 있었던 일 하나. {@code type}은 line, cut, reply 가운데 하나이고 종류마다 쓰는 칸이 다르다. */
    record News(
            long seq,
            String type,
            long agoMs,
            String id,
            String text,
            List<Sound> sounds,
            long durationMs,
            List<HostLine.Face> faces,
            double energy,
            HostLine.Gesture gesture,
            Long productId,
            HostLine.ReplyTo replyTo,
            List<Long> chatIds,
            long afterMs,
            List<String> to) {}

    record Pulse(State state, String trouble, List<News> news, List<String> preload) {}

    private final String url;
    private final RestClient beats;
    private final RestClient sounds;

    AiHostEngine(@Value("${app.ai-engine.url}") String url) {
        this.url = url;
        this.beats = client(BEAT_TIMEOUT);
        this.sounds = client(SOUND_TIMEOUT);
    }

    /** 주소를 비워 두면 AI 진행자가 없다. */
    boolean isOn() {
        return !url.isBlank();
    }

    void prepare(long broadcastId, Prepare prepare) {
        beats.put()
                .uri(url + "/host/{id}", broadcastId)
                .body(prepare)
                .retrieve()
                .toBodilessEntity();
    }

    Ready ready() {
        return beats.get().uri(url + "/trial").retrieve().body(Ready.class);
    }

    /** 준비한 적이 없거나 ai-engine이 꺼졌다 켜져 잊었으면 비어 있다. */
    Optional<Pulse> beat(long broadcastId, Beat beat) {
        try {
            return Optional.ofNullable(
                    beats.post()
                            .uri(url + "/host/{id}/beat", broadcastId)
                            .body(beat)
                            .retrieve()
                            .body(Pulse.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    void stop(long broadcastId) {
        beats.delete().uri(url + "/host/{id}", broadcastId).retrieve().toBodilessEntity();
    }

    Optional<byte[]> sound(String key) {
        try {
            return Optional.ofNullable(
                    sounds.get()
                            .uri(url + "/host/sounds/{key}", key)
                            .retrieve()
                            .body(byte[].class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    private static RestClient client(Duration timeout) {
        // uvicorn은 HTTP/2로 바꾸자는 요청을 알아듣지 못하고 경고를 남긴다.
        HttpClient http =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(1))
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return RestClient.builder().requestFactory(factory).build();
    }
}
