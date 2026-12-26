package com.tcomuse.broadcast;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Object;

/**
 * IVS가 비공개 S3 버킷에 쌓는 녹화(docs/adr.md #182). 백엔드는 목록만 읽고, 영상은 시청자가 CloudFront에서 바로 받는다.
 *
 * <p>폴더의 모양은 IVS가 정한다: {@code ivs/v1/계정/채널/년/월/일/시/분/녹화/}
 */
class S3Recordings implements Recordings, AutoCloseable {

    private static final String STARTED = "/events/recording-started.json";

    private final S3Client s3;
    private final String bucket;
    private final String cdnUrl;
    private final ObjectMapper json;

    S3Recordings(S3Client s3, String bucket, String cdnUrl, ObjectMapper json) {
        this.s3 = s3;
        this.bucket = bucket;
        this.cdnUrl = cdnUrl.endsWith("/") ? cdnUrl : cdnUrl + "/";
        this.json = json;
    }

    @Override
    public List<Recording> findAll(String channelArn) {
        List<Recording> found = new ArrayList<>();
        for (String key : startedKeys(folderOf(channelArn))) {
            read(key).ifPresent(found::add);
        }
        found.sort(Comparator.comparing(Recording::startedAt));
        return found;
    }

    private List<String> startedKeys(String folder) {
        return s3
                .listObjectsV2Paginator(request -> request.bucket(bucket).prefix(folder))
                .contents()
                .stream()
                .map(S3Object::key)
                .filter(key -> key.endsWith(STARTED))
                .toList();
    }

    private Optional<Recording> read(String startedKey) {
        JsonNode started = parse(startedKey, text(startedKey));
        JsonNode hls = started.at("/media/hls");
        // 화질마다 폴더가 다르고 이름은 바뀔 수 있어, 적어 준 것 가운데 가장 좋은 것을 고른다.
        Optional<JsonNode> best =
                StreamSupport.stream(hls.path("renditions").spliterator(), false)
                        .max(
                                Comparator.comparingInt(
                                        each -> each.path("resolution_height").asInt()));
        if (best.isEmpty()) {
            return Optional.empty();
        }
        String key =
                String.join(
                        "/",
                        startedKey.substring(0, startedKey.length() - STARTED.length()),
                        hls.path("path").asText(),
                        best.get().path("path").asText(),
                        best.get().path("byte_range_playlist").asText());
        try {
            return Optional.of(
                    new Recording(
                            Instant.parse(started.path("recording_started_at").asText()),
                            URI.create(cdnUrl + key),
                            text(key)));
        } catch (NoSuchKeyException notYet) {
            // 녹화를 시작했다고 적은 뒤 첫 영상이 쌓이기까지 조금 걸린다.
            return Optional.empty();
        }
    }

    private String text(String key) {
        return s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asUtf8String();
    }

    private JsonNode parse(String key, String text) {
        try {
            return json.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException("녹화 정보를 읽을 수 없다: " + key, e);
        }
    }

    /** {@code arn:aws:ivs:리전:계정:channel/채널} → {@code ivs/v1/계정/채널/} */
    private static String folderOf(String channelArn) {
        String[] parts = channelArn.split(":", 6);
        return "ivs/v1/%s/%s/".formatted(parts[4], parts[5].substring("channel/".length()));
    }

    @Override
    public void close() {
        s3.close();
    }
}
