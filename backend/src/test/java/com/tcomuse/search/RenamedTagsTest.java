package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 이름을 바꾸기 전의 DB를 다른 스키마에 만들고, 바꾸는 파일을 돌려 본다. */
@IntegrationTest
class RenamedTagsTest {

    private static final String BEFORE = "202612271320";
    private static final String RENAME = "202612271730";
    private static final String SHOP_USE = "202612271800";
    private static final String MORE_KINDS = "202612290100";
    private static final String TAG_WORDS = "202612290110";
    private static final String SCHEMA = "before_rename";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcClient jdbc;
    @Autowired private Fixtures fixtures;
    @Autowired private SearchVocabulary vocabulary;

    @AfterEach
    void drop() {
        jdbc.sql("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE").update();
        jdbc.sql("DELETE FROM search_words WHERE word = '세곳이쓴말'").update();
    }

    @Test
    @DisplayName("T-133 이미 단 태그는 새 이름으로 바뀌고, 겹치면 하나만 남는다")
    void renamesTagsOnProducts() {
        migrateTo(BEFORE);
        product("{가죽,평소용,출근용}");
        product("{부모님선물,방수,부모님용}");
        product("{하객용,봄가을용,커플용}");
        product("{방수}");
        product("{}");

        migrateTo(RENAME);

        assertThat(tags()).containsExactly("가죽,데일리,출근용", "부모님선물,방수", "하객룩,간절기,커플", "방수", "");
    }

    @Test
    @DisplayName("T-133 여러 기업이 써서 이미 사전에 오른 '부모님선물'도 꺼진다")
    void turnsOffLearnedParentsGift() {
        migrateTo(BEFORE);
        word("부모님선물", "부모님선물", true);

        migrateTo(RENAME);

        assertThat(words("부모님선물")).containsExactly("부모님선물=부모님선물 false");
    }

    @Test
    @DisplayName("T-133 새 이름이 사전에 따로 올라가 있어도 멈추지 않고 하나만 남는다")
    void keepsOneWordWhenNewNameExists() {
        migrateTo(BEFORE);
        word("데일리", "데일리", true);

        migrateTo(RENAME);

        assertThat(words("데일리")).containsExactly("데일리=데일리 true");
    }

    @Test
    @DisplayName("T-133 사전에서 꺼 둔 말은 '업소용'으로 옮겨도 꺼져 있다")
    void keepsDisabledShopUse() {
        migrateTo(RENAME);
        word("식당용", "식당용", false);
        word("상업용", "상업용", true);

        migrateTo(SHOP_USE);

        assertThat(words("식당용", "상업용", "영업용"))
                .containsExactly("상업용=업소용 true", "식당용=업소용 false", "영업용=업소용 true");
    }

    @Test
    @DisplayName("T-133 '식당용'을 달았거나 사전에 올렸어도 '업소용'으로 합쳐진다")
    void mergesShopUse() {
        migrateTo(RENAME);
        product("{스테인리스,식당용,매장용}");
        product("{영업용,업소용}");
        product("{가정용}");
        word("식당용", "식당용", true);
        word("가정용", "가정용", true);

        migrateTo(SHOP_USE);

        assertThat(tags()).containsExactly("스테인리스,업소용", "업소용", "가정용");
        assertThat(words("식당용", "가정용")).containsExactly("가정용=가정용 true", "식당용=업소용 true");
    }

    @Test
    @DisplayName("T-133 옛 이름으로 적거나 찾아도 새 이름으로 읽는다")
    void readsOldNames() {
        assertThat(vocabulary.canonicalTags(List.of("평소용", "하객용", "부모님용", "봄가을용", "커플용")))
                .containsExactly("데일리", "하객룩", "부모님선물", "간절기", "커플");
        assertThat(vocabulary.canonicalTags(List.of("일상용", "결혼식", "효도", "환절기", "커플룩")))
                .containsExactly("데일리", "하객룩", "부모님선물", "간절기", "커플");
    }

    @Test
    @DisplayName("T-296-2 뜻이 둘인 말을 태그로 달면 두 뜻을 다 단 것으로 본다")
    void readsEveryMeaningOfTag() {
        assertThat(vocabulary.canonicalTags(List.of("졸업선물")))
                .containsExactlyInAnyOrder("졸업", "선물용");
    }

    @Test
    @DisplayName("T-133 부모님 선물을 찾으면 선물용만 단 상품도 맞고, 뒤에 말이 붙어도 읽는다")
    void parentsGiftIsAlsoGift() {
        for (String sentence : List.of("부모님 선물", "부모님선물", "부모님 선물로 홍삼")) {
            assertThat(SentenceParser.parse(sentence, vocabulary::find).tags())
                    .as(sentence)
                    .containsExactlyInAnyOrder("부모님선물", "선물용");
        }
        Understood giftSet = SentenceParser.parse("부모님 선물세트 홍삼", vocabulary::find);
        assertThat(giftSet.tags()).containsExactlyInAnyOrder("부모님선물", "선물세트");
    }

    @Test
    @DisplayName("T-133 부모님 선물이라고 단 태그는 하나로 남고, 기업 세 곳이 써도 사전에 올라가지 않는다")
    void parentsGiftStaysOneTag() {
        assertThat(vocabulary.canonicalTags(List.of("부모님 선물"))).containsExactly("부모님선물");
        for (int company = 0; company < 3; company++) {
            fixtures.searchable("안마기", null, 1000, 0, "부모님선물", "세곳이쓴말");
        }

        vocabulary.learn(List.of("부모님선물", "세곳이쓴말"));

        assertThat(vocabulary.find(Set.of("부모님선물", "세곳이쓴말")))
                .extracting(Word::word)
                .containsExactly("세곳이쓴말");
    }

    @Test
    @DisplayName("T-133 옷이 아닌 상품에서 많이 쓰는 쓰임새도 알아듣는다")
    void readsUsesOutsideFashion() {
        assertThat(vocabulary.canonicalTags(List.of("가정용", "식당용", "포터블", "자동차")))
                .containsExactly("가정용", "업소용", "휴대용", "차량용");
    }

    @Test
    @DisplayName("T-296-1 기업 세 곳이 써서 이미 배운 말도 뜻이 같은 말과 이어지고, 사전에 없는 말은 그대로 남는다")
    void linksLearnedWords() {
        migrateTo(MORE_KINDS);
        word("골프", "골프", true);
        word("레트로", "레트로", true);
        word("모임룩", "모임룩", true);

        migrateTo(TAG_WORDS);

        assertThat(words("골프", "레트로", "모임룩"))
                .containsExactly("골프=골프용 true", "레트로=빈티지 true", "모임룩=모임룩 true");
    }

    private void migrateTo(String version) {
        FluentConfiguration flyway =
                Flyway.configure()
                        .dataSource(dataSource)
                        .locations("classpath:db/migration")
                        .schemas(SCHEMA)
                        .target(version);
        flyway.load().migrate();
    }

    private void word(String word, String value, boolean enabled) {
        jdbc.sql(
                        """
                        INSERT INTO before_rename.search_words (word, meaning, value, enabled)
                        VALUES (:word, 'TAG', :value, :enabled)
                        """)
                .param("word", word)
                .param("value", value)
                .param("enabled", enabled)
                .update();
    }

    private List<String> words(String... words) {
        return jdbc.sql(
                        """
                        SELECT word || '=' || value || ' ' || enabled FROM before_rename.search_words
                        WHERE word IN (:words) ORDER BY word
                        """)
                .param("words", List.of(words))
                .query(String.class)
                .list();
    }

    private List<String> tags() {
        return jdbc.sql(
                        """
                        SELECT array_to_string(tags, ',') FROM before_rename.products ORDER BY id
                        """)
                .query(String.class)
                .list();
    }

    private void product(String tags) {
        jdbc.sql(
                        """
                        INSERT INTO before_rename.members (email, password_hash, nickname, role, created_at)
                        VALUES ('company@example.com', 'x', '기업', 'COMPANY', now())
                        ON CONFLICT DO NOTHING
                        """)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO before_rename.products (company_id, name, image_url, price, created_at, tags)
                        SELECT id, '상품', '/x.svg', 1000, now(), CAST(:tags AS text[])
                        FROM before_rename.members
                        """)
                .param("tags", tags)
                .update();
    }
}
