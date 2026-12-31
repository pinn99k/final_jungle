package com.tcomuse.auth;

import com.tcomuse.product.ProductCategory;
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

    /** 이미 있으면 바꾼다. 같은 문구에 다시 동의한 것이면 처음 동의한 때를 그대로 둔다. */
    void save(
            long memberId,
            List<String> interests,
            @Nullable Integer birthYear,
            @Nullable Gender gender,
            String consentVersion,
            Instant now) {
        jdbc.sql(
                        """
                        INSERT INTO member_optional_info AS saved
                            (member_id, interests, birth_year, gender, consent_version, consented_at)
                        VALUES (:memberId, :interests::text[], :birthYear, :gender, :version, :now)
                        ON CONFLICT (member_id) DO UPDATE SET
                            interests = EXCLUDED.interests,
                            birth_year = EXCLUDED.birth_year,
                            gender = EXCLUDED.gender,
                            consent_version = EXCLUDED.consent_version,
                            consented_at = CASE
                                WHEN saved.consent_version = EXCLUDED.consent_version
                                THEN saved.consented_at ELSE EXCLUDED.consented_at END
                        """)
                .param("memberId", memberId)
                .param("interests", interests.toArray(String[]::new))
                .param("birthYear", birthYear, Types.INTEGER)
                .param("gender", gender == null ? null : gender.name(), Types.VARCHAR)
                .param("version", consentVersion)
                .param("now", Timestamp.from(now))
                .update();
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
