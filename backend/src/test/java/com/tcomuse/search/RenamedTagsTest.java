package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.IntegrationTest;
import java.util.List;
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
    private static final String SCHEMA = "before_rename";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcClient jdbc;
    @Autowired private SearchVocabulary vocabulary;

    @AfterEach
    void drop() {
        jdbc.sql("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE").update();
        jdbc.sql("DELETE FROM search_words WHERE word = '두뜻'").update();
    }

    @Test
    @DisplayName("T-125 이미 단 태그는 새 이름으로 바뀌고, 겹치면 하나만 남는다")
    void renamesTagsOnProducts() {
        migrateTo(BEFORE);
        product("{가죽,평소용,출근용}");
        product("{부모님선물,방수,부모님용}");
        product("{하객용,봄가을용,커플용}");
        product("{방수}");
        product("{}");

        migrateTo(RENAME);

        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT array_to_string(tags, ',')
                                        FROM before_rename.products ORDER BY id
                                        """)
                                .query(String.class)
                                .list())
                .containsExactly("가죽,데일리,출근용", "부모님선물,방수", "하객룩,간절기,커플", "방수", "");
    }

    @Test
    @DisplayName("T-125 옛 이름으로 적거나 찾아도 새 이름으로 읽는다")
    void readsOldNames() {
        assertThat(vocabulary.canonicalTags(List.of("평소용", "하객용", "부모님용", "봄가을용", "커플용")))
                .containsExactly("데일리", "하객룩", "부모님선물", "간절기", "커플");
        assertThat(vocabulary.canonicalTags(List.of("일상용", "결혼식", "효도", "환절기", "커플룩")))
                .containsExactly("데일리", "하객룩", "부모님선물", "간절기", "커플");
    }

    @Test
    @DisplayName("T-125 부모님 선물을 찾으면 선물용만 단 상품도 맞는다")
    void parentsGiftIsAlsoGift() {
        assertThat(vocabulary.canonicalTags(List.of("부모님 선물"))).containsExactly("부모님선물");
        assertThat(SentenceParser.parse("부모님 선물로 홍삼", vocabulary::find).tags())
                .containsExactlyInAnyOrder("부모님선물", "선물용");
    }

    @Test
    @DisplayName("T-125 한 말이 태그 두 개를 뜻하면 이름이 같은 태그로 적는다")
    void prefersTagOfSameName() {
        // DB가 어느 순서로 꺼내 주어도 다른 태그가 먼저 나오게 한다.
        jdbc.sql(
                        """
                        INSERT INTO search_words (word, meaning, value)
                        VALUES ('두뜻', 'TAG', '가죽'), ('두뜻', 'TAG', '두뜻')
                        """)
                .update();

        assertThat(vocabulary.canonicalTags(List.of("두뜻"))).containsExactly("두뜻");
    }

    @Test
    @DisplayName("T-125 가정용과 업소용은 사전에 없어, 이름에 적힌 상품을 그대로 찾는다")
    void leavesHomeAndShopUseToNames() {
        assertThat(SentenceParser.parse("가정용 믹서기", vocabulary::find).unknown())
                .containsExactly("가정용");
        assertThat(SentenceParser.parse("업소용 믹서기", vocabulary::find).unknown())
                .containsExactly("업소용");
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
