package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.broadcast.Recordings.Recording;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** 진짜 AWS 대신 S3처럼 답하는 작은 서버에 붙인다. */
class S3RecordingsTest {

    private static final String ARN = "arn:aws:ivs:ap-northeast-2:123456789012:channel/AbC";
    private static final String CHANNEL = "ivs/v1/123456789012/AbC/2026/12/26/11/";

    private final Map<String, String> objects = new ConcurrentSkipListMap<>();
    private final AtomicInteger lists = new AtomicInteger();
    private volatile boolean refused;
    private HttpServer server;
    private S3Recordings recordings;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    String key = exchange.getRequestURI().getPath().replaceFirst("^/box/?", "");
                    String query = exchange.getRequestURI().getQuery();
                    int status = 200;
                    String answer;
                    if (refused) {
                        status = 403;
                        answer = "<Error><Code>AccessDenied</Code></Error>";
                    } else if (query != null && query.contains("list-type=2")) {
                        lists.incrementAndGet();
                        String prefix = query.replaceFirst(".*prefix=([^&]*).*", "$1");
                        answer =
                                objects.keySet().stream()
                                        .filter(each -> each.startsWith(prefix))
                                        .map(each -> "<Contents><Key>" + each + "</Key></Contents>")
                                        .collect(
                                                Collectors.joining(
                                                        "",
                                                        "<ListBucketResult><IsTruncated>false</IsTruncated>",
                                                        "</ListBucketResult>"));
                    } else if (objects.containsKey(key)) {
                        answer = objects.get(key);
                    } else {
                        status = 404;
                        answer = "<Error><Code>NoSuchKey</Code></Error>";
                    }
                    byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(status, bytes.length);
                    exchange.getResponseBody().write(bytes);
                    exchange.close();
                });
        server.start();
        recordings =
                new S3Recordings(
                        S3Client.builder()
                                .region(Region.AP_NORTHEAST_2)
                                .endpointOverride(
                                        URI.create(
                                                "http://localhost:"
                                                        + server.getAddress().getPort()))
                                .forcePathStyle(true)
                                .credentialsProvider(
                                        StaticCredentialsProvider.create(
                                                AwsBasicCredentials.create("test", "test")))
                                .httpClientBuilder(UrlConnectionHttpClient.builder())
                                .build(),
                        "box",
                        "https://cdn.test",
                        new ObjectMapper());
    }

    @AfterEach
    void stop() {
        recordings.close();
        server.stop(0);
    }

    @Test
    @DisplayName("T-58 이 채널의 녹화만 시작한 순서로, 가장 좋은 화질로 찾는다")
    void findsRecordings() {
        record("30/second", "2026-12-26T11:30:00Z");
        record("05/first", "2026-12-26T11:05:00Z");
        objects.put("ivs/v1/123456789012/Other/x/events/recording-started.json", "{}");

        List<Recording> found = recordings.findAll(ARN);

        assertThat(found)
                .extracting(Recording::startedAt)
                .containsExactly(
                        Instant.parse("2026-12-26T11:05:00Z"),
                        Instant.parse("2026-12-26T11:30:00Z"));
        assertThat(found.getFirst().playlistUrl())
                .hasToString(
                        "https://cdn.test/" + CHANNEL + "05/first/media/hls/720p30/range.m3u8");
        assertThat(found.getFirst().playlist()).isEqualTo("720 05/first");
    }

    @Test
    @DisplayName("T-58 아직 쌓이지 않은 녹화는 비어 있고, 읽을 권한이 없으면 실패한다")
    void notYetOrRefused() {
        assertThat(recordings.findAll(ARN)).isEmpty();
        record("05/first", "2026-12-26T11:05:00Z");
        objects.remove(CHANNEL + "05/first/media/hls/720p30/range.m3u8");
        assertThat(recordings.findAll(ARN)).isEmpty();

        refused = true;
        assertThatThrownBy(() -> recordings.findAll(ARN)).isInstanceOf(SdkException.class);
    }

    @Test
    @DisplayName("T-58 여러 명이 한꺼번에 열어도 S3에는 한 번만 묻는다")
    void asksOnce() {
        record("05/first", "2026-12-26T11:05:00Z");
        CachedRecordings cached = new CachedRecordings(recordings);

        for (int i = 0; i < 5; i++) {
            assertThat(cached.findAll(ARN)).hasSize(1);
        }

        assertThat(lists).hasValue(1);
    }

    @Test
    @DisplayName("T-58 설정 세 개가 모두 있고 영상을 보내는 서버에서만 녹화한다")
    void needsAllSettings() {
        assertThat(new RecordingSettings(true, "arn", "box", "https://cdn.test").enabled())
                .isTrue();
        assertThat(new RecordingSettings(false, "arn", "box", "https://cdn.test").enabled())
                .isFalse();
        assertThat(new RecordingSettings(true, "arn", "box", "").enabled()).isFalse();
        assertThat(new RecordingSettings(true, "", "", "").enabled()).isFalse();
    }

    private void record(String folder, String startedAt) {
        String at = CHANNEL + folder;
        objects.put(
                at + "/events/recording-started.json",
                """
                {"recording_started_at": "%s", "media": {"hls": {"path": "media/hls", "renditions": [
                  {"path": "160p30", "byte_range_playlist": "range.m3u8", "resolution_height": 160},
                  {"path": "720p30", "byte_range_playlist": "range.m3u8", "resolution_height": 720}
                ]}}}
                """
                        .formatted(startedAt));
        objects.put(at + "/media/hls/160p30/range.m3u8", "160 " + folder);
        objects.put(at + "/media/hls/720p30/range.m3u8", "720 " + folder);
    }
}
