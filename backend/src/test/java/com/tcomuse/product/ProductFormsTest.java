package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.product.ProductQuestion.Type;
import com.tcomuse.support.IntegrationTest;
import java.util.List;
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
                .containsOnly("과일·채소", "쌀", "고기", "해산물", "달걀", "가공식품", "건강기능식품", "반려동물 먹거리", "책");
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
    @DisplayName("T-213-8 원산지를 묻는 종류는 모두 상품 화면의 이름 곁에 보일 자리가 정해져 있다")
    void knowsWhereOriginIs() {
        assertThat(forms.byKind().values())
                .allSatisfy(form -> {
                    List<String> asked = form.notices().stream().map(ProductQuestion::key).toList();
                    if (asked.contains("origin")) {
                        assertThat(form.originIn()).as(form.name()).isEqualTo("origin");
                    }
                    if (form.originIn() != null) {
                        assertThat(asked).as(form.name()).contains(form.originIn());
                    }
                });
        assertThat(form("라면").originIn()).isEqualTo("ingredients");
        assertThat(form("홍삼").originIn()).isEqualTo("ingredients");
        assertThat(form("립스틱").originIn()).isNull();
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
