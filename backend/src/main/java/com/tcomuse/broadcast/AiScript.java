package com.tcomuse.broadcast;

import java.util.List;

/**
 * AI가 상품과 트렌드를 분석해 쓴 대본. 할 말을 다 적지 않는다. 문장은 방송 중에 AI가 앞에서 한 말과 그때 상황을 보고 만들고, 여기에는 언제 무엇을 말해도 되는지와
 * 말투만 있다.
 */
record AiScript(Analysis analysis, List<Story> stories) {

    /** {@code plan}은 소개할 순서와 까닭, {@code worries}는 손님이 사기 전에 망설일 것이다. */
    record Analysis(List<Finding> now, String plan, List<String> worries) {}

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
            boolean removed) {

        Story withExamples(List<String> written) {
            return new Story(id, productId, topic, must, facts, when, written, true, removed);
        }

        Story withRemoved(boolean gone) {
            return new Story(id, productId, topic, must, facts, when, examples, edited, gone);
        }
    }

    /**
     * 상품 정보에 없어 기업에게 묻는 것. {@code productId}가 {@code null}이면 모든 상품에 대한 것이고, 비워 둔 답은 {@code null}이다.
     */
    record Question(String id, Long productId, String question, String answer) {}
}
