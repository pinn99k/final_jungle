package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.product.ProductQuestion.Type;
import com.tcomuse.support.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class ProductFormsTest {

    @Autowired private ProductForms forms;
    @Autowired private JdbcClient jdbc;

    @Test
    @DisplayName("T-213-4 질문표의 종류는 모두 실제로 있고, 질문마다 답하는 데 필요한 것이 적혀 있다")
    void questionsAreComplete() {
        assertThat(jdbc.sql("SELECT name FROM product_kinds").query(String.class).list())
                .containsExactlyInAnyOrderElementsOf(forms.byKind().keySet());

        assertThat(Stream.concat(forms.byKind().values().stream(), Stream.of(forms.of(null))))
                .allSatisfy(form -> {
                    List<ProductQuestion> questions = form.questions().toList();
                    assertThat(form.name()).isNotBlank();
                    assertThat(form.basis()).isNotBlank();
                    assertThat(form.notices()).isNotEmpty();
                    assertThat(questions).extracting(ProductQuestion::key).doesNotHaveDuplicates();
                    assertThat(questions).allSatisfy(ProductFormsTest::assertAnswerable);
                });

        assertThat(forms.byKind().values())
                .filteredOn(form -> form.color() == null)
                .extracting(ProductForm::name)
                .containsOnly(
                        "과일·채소",
                        "쌀",
                        "고기",
                        "해산물",
                        "건어물",
                        "달걀",
                        "가공식품",
                        "건강기능식품",
                        "반려동물 먹거리",
                        "책",
                        "음반",
                        "살충제",
                        "자동차 오일·첨가제");
    }

    @Test
    @DisplayName("T-213-4 색과 크기는 나눠 파는 종류에만 묻는다")
    void asksOptionsByKind() {
        assertThat(form("패딩").color().required()).isTrue();
        assertThat(form("패딩").sizes()).contains("M");
        assertThat(form("운동화").sizes()).contains("260");
        assertThat(form("양말").color().required()).isFalse();
        assertThat(form("과일").color()).isNull();
        assertThat(form("과일").sizes()).isNull();
    }

    @Test
    @DisplayName("T-213-7 새 묶음에서 법으로 알려야 하는 것을 묻는다")
    void asksWhatTheLawRequires() {
        assertThat(notice("살충제", "chemicalNo").none()).contains("의약외품");
        assertThat(notice("살충제", "permit").none()).contains("의약외품");
        assertThat(notice("프린터잉크", "chemicalNo").none()).isNull();
        assertThat(notice("내비게이션", "mapUpdate").none()).isNull();
        assertThat(notice("콜라겐", "foodType").none()).isNotNull();
        assertThat(notice("콜라겐", "functionInfo").none()).isNotNull();
        assertThat(notice("콜라겐", "notMedicine").none()).isNotNull();
        assertThat(notice("건어물", "origin").none()).isNull();
        assertThat(notice("건어물", "ingredients").none()).isNotNull();
        assertThat(form("보호대").sizes()).contains("M");
        assertThat(form("혈압계").sizes()).isNull();
    }

    @Test
    @DisplayName("T-213-7 서로 어긋나게 답해 꼭 알릴 것을 모두 비울 수 없다")
    void rejectsContradictingAnswers() {
        assertThat(answered("살충제", "permit")).isNull();
        assertThat(answered("살충제", "chemicalNo")).isNull();
        assertThat(answered("살충제", "chemicalNo", "permit"))
                .isEqualTo("'살생물제품 승인번호', '의약외품 허가번호' 가운데 하나는 꼭 적어 주세요.");

        assertThat(answered("콜라겐", "foodType")).as("건강기능식품").isNull();
        assertThat(answered("콜라겐", "functionInfo", "notMedicine")).as("일반 식품").isNull();
        assertThat(answered("콜라겐", "foodType", "functionInfo")).contains("'식품 유형', '기능 정보'");
        assertThat(answered("콜라겐", "foodType", "notMedicine")).contains("'의약품이 아니라는 안내'");
    }

    @Test
    @DisplayName("T-213-8 원산지를 원재료와 함께 적는 종류는 어느 칸에 적었는지 알 수 있다")
    void knowsWhereOriginIs() {
        assertThat(forms.byKind().values())
                .allSatisfy(form -> {
                    List<String> asked = form.notices().stream().map(ProductQuestion::key).toList();
                    if (form.originIn() != null) {
                        assertThat(asked).as(form.name()).contains(form.originIn());
                    }
                });
        assertThat(form("라면").originIn()).isEqualTo("ingredients");
        assertThat(form("홍삼").originIn()).isEqualTo("ingredients");
        assertThat(form("립스틱").originIn()).isNull();
    }

    /** 이 질문들만 '해당 없음'이고 나머지는 다 적었을 때 막는 까닭. 받으면 {@code null}이다. */
    private String answered(String kind, String... nothing) {
        Map<String, JsonNode> answers = new HashMap<>();
        for (ProductQuestion question : form(kind).notices()) {
            JsonNode answer =
                    switch (question.type()) {
                        case NUMBER ->
                                JsonNodeFactory.instance
                                        .objectNode()
                                        .put("value", 1)
                                        .put("unit", question.units().getFirst());
                        case CHOICE ->
                                JsonNodeFactory.instance.textNode(question.options().getFirst());
                        default -> JsonNodeFactory.instance.textNode("적음");
                    };
            answers.put(question.key(), answer);
        }
        for (String key : nothing) {
            answers.put(key, JsonNodeFactory.instance.textNode(ProductQuestion.NOTHING));
        }
        try {
            form(kind).tidy(answers);
            return null;
        } catch (BusinessException e) {
            return e.getMessage();
        }
    }

    private ProductQuestion notice(String kind, String key) {
        return form(kind).notices().stream()
                .filter(question -> question.key().equals(key))
                .findFirst()
                .orElseThrow(() -> new AssertionError(kind + "에 " + key + "가 없다"));
    }

    private ProductForm form(String kind) {
        return forms.byKind().get(kind);
    }

    private static void assertAnswerable(ProductQuestion question) {
        assertThat(question.label()).isNotBlank();
        assertThat(question.type()).isNotNull();
        assertThat(question.options().isEmpty()).isEqualTo(question.type() != Type.CHOICE);
        assertThat(question.units().isEmpty()).isEqualTo(question.type() != Type.NUMBER);
    }
}
