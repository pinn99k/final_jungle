package com.tcomuse.broadcast;

import java.util.List;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * 방송 중에 일이 생기면 AI가 알리는 말. 대본에 함께 적어 기업이 승인한다. 일이 생겼는지는 방송하는 엔진이 세어서 알고, 빈칸도 말하기 직전에 엔진이 채운다. 이름과
 * 빈칸은 엔진과 맞춘 약속이다.
 *
 * <p>빈칸에는 숫자나 이름만 들어간다. '개', '명'은 문장에 적는다. 이름 뒤의 '이/가'는 엔진이 맞추고, "잠시만요" 같은 앞말도 엔진이 붙인다. 문구는 모두 임시다.
 */
enum AiEvent {
    SOLD_OUT(
            "품절",
            "상품이 다 팔렸을 때",
            List.of("{상품}"),
            List.of(
                    "{상품}이 방금 다 팔렸어요. 이제 주문이 안 돼요.",
                    "{상품}은 여기까지예요. 준비한 수량이 다 나갔어요.",
                    "방금 {상품}이 품절됐어요. 사 주신 분들 고마워요.",
                    "{상품}이 다 나갔어요. 고르고 계셨던 분은 어떤 점이 마음에 드셨는지 채팅으로 알려 주세요.",
                    "{상품}이 모두 팔렸네요. 담아 두셨던 분은 주문이 안 될 수 있어요.")),
    LOW_STOCK(
            "남은 수량",
            "남은 수량이 적을 때",
            List.of("{상품}", "{남은 수량}"),
            List.of(
                    "{상품}이 {남은 수량}개 남았어요. 생각해 두신 분은 지금 담아 주세요.",
                    "{상품}은 이제 {남은 수량}개예요. 고민되는 게 있으면 지금 물어봐 주세요.",
                    "지금 {상품} 수량이 {남은 수량}개까지 줄었어요. 다 나가면 주문을 못 받아요.",
                    "{상품} 보고 계신 분, {남은 수량}개 남았어요. 꼭 필요하신 분부터 챙기세요.",
                    "{상품} 남은 게 {남은 수량}개뿐이에요. 망설이는 까닭이 있으면 채팅에 적어 주세요.")),
    ORDER_RUSH(
            "주문 몰림",
            "주문이 한꺼번에 들어올 때",
            List.of("{상품}", "{주문 수}"),
            List.of(
                    "주문이 한꺼번에 들어와요. 벌써 {주문 수}건이에요.",
                    "방금 {주문 수}건이 들어왔어요. 주문해 주신 분들 고마워요.",
                    "지금 주문이 몰리고 있어요. 잠깐 사이에 {주문 수}건이 들어왔어요.",
                    "{상품} 주문이 이어지고 있어요. 고맙습니다.",
                    "{주문 수}건이 한꺼번에 들어와서 인사드려요. 고마워요.")),
    VIEWERS_UP(
            "새 손님",
            "손님이 한꺼번에 들어올 때",
            List.of("{시청자 수}"),
            List.of(
                    "방금 {시청자 수}명이 들어오셨어요. 어서 오세요.",
                    "갑자기 북적북적하네요. 막 오신 분들은 궁금한 걸 채팅으로 물어봐 주세요.",
                    "새로 오신 분들 반가워요. 저는 AI 진행자예요.",
                    "{시청자 수}명이 한꺼번에 오셨어요. 지금 보여 드리는 상품부터 다시 말씀드릴게요.",
                    "어서 오세요. 처음 오신 분들은 천천히 구경하세요."));

    private static final Pattern BLANK = Pattern.compile("\\{[^{}]*}");

    private final String topic;
    private final String when;
    private final List<String> blanks;

    /** AI가 쓰지 못했을 때 쓰는 말. */
    private final List<String> basic;

    AiEvent(String topic, String when, List<String> blanks, List<String> basic) {
        this.topic = topic;
        this.when = when;
        this.blanks = blanks;
        this.basic = basic;
    }

    List<String> basic() {
        return basic;
    }

    AiScript.Story story(String id, List<String> examples) {
        return new AiScript.Story(
                id, null, topic, List.of(), List.of(), List.of(when), examples, false, false, this);
    }

    /** 이 말을 쓸 수 없는 까닭. 숫자를 적어 두면 방송에서 센 것과 다른 거짓말이 된다. */
    Optional<String> problemWith(String example) {
        String words = BLANK.matcher(example).replaceAll("");
        boolean unknown =
                BLANK.matcher(example)
                        .results()
                        .map(MatchResult::group)
                        .anyMatch(each -> !blanks.contains(each));
        if (!unknown && words.chars().noneMatch(Character::isDigit)) {
            return Optional.empty();
        }
        return Optional.of(
                "숫자는 적을 수 없습니다. 이 말에는 %s만 쓸 수 있고, 방송할 때 채웁니다."
                        .formatted(String.join(", ", blanks)));
    }
}
