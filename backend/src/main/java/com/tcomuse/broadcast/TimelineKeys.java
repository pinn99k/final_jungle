package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.model.ResourceNotFoundException;

interface TimelineVault {
    void save(UUID id, String value);

    void remove(UUID id);
}

@Component
class AwsTimelineVault implements TimelineVault, AutoCloseable {
    private final SecretsManagerClient client;

    AwsTimelineVault(@Value("${app.video.region}") String region) {
        client =
                SecretsManagerClient.builder()
                        .region(Region.of(region))
                        .httpClientBuilder(UrlConnectionHttpClient.builder())
                        .overrideConfiguration(c ->
                                c.apiCallTimeout(Duration.ofSeconds(5))
                                        .apiCallAttemptTimeout(Duration.ofSeconds(2)))
                        .build();
    }

    private static String name(UUID id) {
        return "tcomuse/timeline/ollama/" + id;
    }

    public void save(UUID id, String value) {
        client.createSecret(
                r -> r.name(name(id)).clientRequestToken(id.toString()).secretString(value));
    }

    public void remove(UUID id) {
        try {
            client.deleteSecret(r -> r.secretId(name(id)).recoveryWindowInDays(7L));
        } catch (ResourceNotFoundException absent) {
            // 이전 요청의 응답만 잃었으면 이미 사라진 키도 삭제 완료다.
            return;
        }
    }

    public void close() {
        client.close();
    }
}

@Service
class TimelineKeys {
    private static final Logger log = LoggerFactory.getLogger(TimelineKeys.class);
    private final JdbcClient jdbc;
    private final TimelineVault vault;

    private final TransactionTemplate tx;

    TimelineKeys(JdbcClient jdbc, TimelineVault vault, TransactionTemplate tx) {
        this.tx = tx;
        this.jdbc = jdbc;
        this.vault = vault;
    }

    Optional<UUID> active() {
        return jdbc.sql("SELECT id FROM timeline_keys WHERE active").query(UUID.class).optional();
    }

    public void replace(String value) {
        UUID id = UUID.randomUUID();
        // 응답을 잃거나 저장 직후 서버가 꺼져도 새 비밀의 이름으로 삭제를 재시도할 수 있어야 한다.
        jdbc.sql(
                        "INSERT INTO timeline_keys(id,active,cleanup_after) VALUES(:id,false,now()+interval '1 minute')")
                .param("id", id)
                .update();
        try {
            tx.executeWithoutResult(status -> {
                jdbc.sql("LOCK TABLE timeline_keys IN SHARE ROW EXCLUSIVE MODE").update();
                if (jdbc.sql(
                                        "UPDATE timeline_keys SET cleanup_after=now() WHERE id=:id AND cleanup_after>now()")
                                .param("id", id)
                                .update()
                        != 1) throw new IllegalStateException();
                vault.save(id, value);
                jdbc.sql("UPDATE timeline_keys SET active=false WHERE active").update();
                jdbc.sql("UPDATE timeline_keys SET active=true WHERE id=:id")
                        .param("id", id)
                        .update();
            });
        } catch (RuntimeException failure) {
            log.warn("타임라인 키 등록 실패");
            throw new BusinessException(
                    ErrorCode.INTERNAL_ERROR, "키를 등록하지 못했어요. 등록 상태를 다시 확인해 주세요.");
        }
    }

    @Transactional
    public void disable() {
        jdbc.sql("LOCK TABLE timeline_keys IN SHARE ROW EXCLUSIVE MODE").update();
        jdbc.sql("UPDATE timeline_keys SET active=false WHERE active").update();
        jdbc.sql(
                        """
                        UPDATE timeline_settings SET enabled=false, auto_switch=false,
                            revision=gen_random_uuid(),changed_at=clock_timestamp() WHERE enabled
                        """)
                .update();
    }

    // 앱에서 먼저 차단한다. AWS에 닿지 않은 삭제 요청은 다음 차례에 재시도한다.
    @Scheduled(fixedDelay = 60000, scheduler = "timelineScheduler")
    public void purge() {
        for (UUID id :
                jdbc.sql("SELECT id FROM timeline_keys WHERE NOT active AND cleanup_after<=now()")
                        .query(UUID.class)
                        .list()) {
            try {
                vault.remove(id);
                jdbc.sql("DELETE FROM timeline_keys WHERE id=:id AND NOT active")
                        .param("id", id)
                        .update();
            } catch (RuntimeException failure) {
                log.warn("비활성 타임라인 키 삭제 예약 실패");
            }
        }
    }
}
