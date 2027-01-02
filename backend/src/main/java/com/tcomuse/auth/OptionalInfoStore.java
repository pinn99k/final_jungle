package com.tcomuse.auth;

import com.tcomuse.global.category.ProductCategory;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

@Repository
class OptionalInfoStore {

    private final JdbcClient jdbc;

    OptionalInfoStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 고를 수 있는 관심사. 상품이 아직 없는 카테고리도 들어 있다. */
    Set<String> categories() {
        return jdbc.sql("SELECT DISTINCT " + ProductCategory.OF_KIND + " FROM product_kinds k")
                .query(String.class)
                .set();
    }

    /** 새로 동의한 것을 적는다. 이미 동의했으면 건드리지 않고 거짓을 준다. */
    boolean insert(
            long memberId,
            List<String> interests,
            @Nullable Integer birthYear,
            @Nullable Gender gender,
            String consentVersion,
            Instant now) {
        return jdbc.sql(
                                """
                                INSERT INTO member_optional_info
                                    (member_id, interests, birth_year, gender, consent_version, consented_at)
                                VALUES (:memberId, :interests::text[], :birthYear, :gender, :version, :now)
                                ON CONFLICT (member_id) DO NOTHING
                                """)
                        .param("memberId", memberId)
                        .param("interests", interests.toArray(String[]::new))
                        .param("birthYear", birthYear, Types.INTEGER)
                        .param("gender", gender == null ? null : gender.name(), Types.VARCHAR)
                        .param("version", consentVersion)
                        .param("now", Timestamp.from(now))
                        .update()
                == 1;
    }

    /** 그때 한 동의가 아직 있을 때만 고치고, 없으면 거짓을 준다. 먼저 읽어 보고 고치면 그사이 철회한 것이 되살아날 수 있어 한 문장으로 한다. */
    boolean update(
            long memberId,
            Instant consentedAt,
            List<String> interests,
            @Nullable Integer birthYear,
            @Nullable Gender gender) {
        return jdbc.sql(
                                """
                                UPDATE member_optional_info
                                SET interests = :interests::text[], birth_year = :birthYear, gender = :gender
                                WHERE member_id = :memberId AND consented_at = :consentedAt
                                """)
                        .param("memberId", memberId)
                        .param("consentedAt", Timestamp.from(consentedAt))
                        .param("interests", interests.toArray(String[]::new))
                        .param("birthYear", birthYear, Types.INTEGER)
                        .param("gender", gender == null ? null : gender.name(), Types.VARCHAR)
                        .update()
                == 1;
    }

    Optional<OptionalInfoResponse> find(long memberId) {
        return jdbc.sql(
                        """
                        SELECT interests, birth_year, gender, consented_at
                        FROM member_optional_info WHERE member_id = :memberId
                        """)
                .param("memberId", memberId)
                .query((row, number) -> {
                    String gender = row.getString("gender");
                    return new OptionalInfoResponse(
                            List.of((String[]) row.getArray("interests").getArray()),
                            row.getObject("birth_year", Integer.class),
                            gender == null ? null : Gender.valueOf(gender),
                            row.getTimestamp("consented_at").toInstant());
                })
                .optional();
    }

    void delete(long memberId) {
        jdbc.sql("DELETE FROM member_optional_info WHERE member_id = :memberId")
                .param("memberId", memberId)
                .update();
    }
}
