package com.tcomuse.broadcast;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 녹화에 필요한 AWS 이름 세 개. 모두 있어야 녹화한다. */
@Component
class RecordingSettings {

    private static final Logger log = LoggerFactory.getLogger(RecordingSettings.class);

    private final String configurationArn;
    private final String bucket;
    private final String cdnUrl;
    private final boolean enabled;

    RecordingSettings(
            @Value("${app.video.enabled}") boolean videoEnabled,
            @Value("${app.video.recording.configuration-arn}") String configurationArn,
            @Value("${app.video.recording.bucket}") String bucket,
            @Value("${app.video.recording.cdn-url}") String cdnUrl) {
        this.configurationArn = configurationArn.strip();
        this.bucket = bucket.strip();
        this.cdnUrl = cdnUrl.strip();
        boolean all =
                !this.configurationArn.isEmpty()
                        && !this.bucket.isEmpty()
                        && !this.cdnUrl.isEmpty();
        boolean none =
                this.configurationArn.isEmpty() && this.bucket.isEmpty() && this.cdnUrl.isEmpty();
        this.enabled = videoEnabled && all;
        if (!all && !none) {
            // 하나가 빠졌다고 방송까지 막지는 않는다.
            log.warn("녹화 설정 세 개 가운데 빠진 것이 있어 녹화하지 않는다");
        }
    }

    /** 이 서버에서 켜는 방송을 녹화하는가. */
    boolean enabled() {
        return enabled;
    }

    String configurationArn() {
        return configurationArn;
    }

    String bucket() {
        return bucket;
    }

    String cdnUrl() {
        return cdnUrl;
    }
}
