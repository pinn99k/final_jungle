package com.tcomuse;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.IntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 실제 PostgreSQL과 Redis에 연결해 앱이 켜지는지 확인한다. */
@IntegrationTest
class DatabaseStartupTest {

    @Autowired private JdbcTemplate jdbcTemplate;

    @Autowired private Flyway flyway;

    @Test
    void startsWithAllMigrationsApplied() {
        assertThat(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
        assertThat(flyway.info().pending()).isEmpty();
    }
}
