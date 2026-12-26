package com.tcomuse.broadcast;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
class RecordingsConfig {

    // 장면 하나에 세 번까지 묻는다. 화면이 기다리는 10초 안에 실패를 알려 준다.
    private static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration ATTEMPT_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    Recordings recordings(
            RecordingSettings settings,
            @Value("${app.video.region}") String region,
            ObjectMapper json) {
        if (!settings.enabled()) {
            return channelArn -> List.of();
        }
        S3Client s3 =
                S3Client.builder()
                        .region(Region.of(region))
                        .httpClientBuilder(UrlConnectionHttpClient.builder())
                        .overrideConfiguration(config ->
                                config.apiCallTimeout(TOTAL_TIMEOUT)
                                        .apiCallAttemptTimeout(ATTEMPT_TIMEOUT))
                        .build();
        return new CachedRecordings(
                new S3Recordings(s3, settings.bucket(), settings.cdnUrl(), json));
    }
}
