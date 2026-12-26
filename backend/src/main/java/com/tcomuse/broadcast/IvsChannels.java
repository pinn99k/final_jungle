package com.tcomuse.broadcast;

import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ivs.IvsClient;
import software.amazon.awssdk.services.ivs.model.ChannelLatencyMode;
import software.amazon.awssdk.services.ivs.model.ChannelNotBroadcastingException;
import software.amazon.awssdk.services.ivs.model.ChannelType;
import software.amazon.awssdk.services.ivs.model.ConflictException;
import software.amazon.awssdk.services.ivs.model.CreateChannelResponse;
import software.amazon.awssdk.services.ivs.model.ResourceNotFoundException;

/** Amazon IVS 저지연 채널(docs/adr.md #141). AWS 권한은 서버의 IAM 역할에서 저절로 받는다. */
@Component
@ConditionalOnProperty("app.video.enabled")
class IvsChannels implements VideoChannels, DisposableBean {

    // 화면은 10초를 기다린다. 그 전에 실패를 알려 준다.
    private static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration ATTEMPT_TIMEOUT = Duration.ofSeconds(4);

    private final IvsClient ivs;
    private final ChannelType channelType;

    /** 비어 있으면 녹화하지 않는다. */
    private final String recordingArn;

    @Autowired
    IvsChannels(
            @Value("${app.video.region}") String region,
            @Value("${app.video.channel-type}") String channelType,
            RecordingSettings recording) {
        this(
                connect(region),
                ChannelType.fromValue(channelType),
                recording.enabled() ? recording.configurationArn() : "");
        if (this.channelType == ChannelType.UNKNOWN_TO_SDK_VERSION) {
            throw new IllegalArgumentException("모르는 IVS 채널 종류: " + channelType);
        }
    }

    IvsChannels(IvsClient ivs, ChannelType channelType, String recordingArn) {
        this.ivs = ivs;
        this.channelType = channelType;
        this.recordingArn = recordingArn;
    }

    private static IvsClient connect(String region) {
        return IvsClient.builder()
                .region(Region.of(region))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .overrideConfiguration(config ->
                        config.apiCallTimeout(TOTAL_TIMEOUT).apiCallAttemptTimeout(ATTEMPT_TIMEOUT))
                .build();
    }

    @Override
    public Channel create(long broadcastId) {
        CreateChannelResponse created =
                ivs.createChannel(request ->
                        request.name("tcomuse-broadcast-" + broadcastId)
                                .type(channelType)
                                .latencyMode(ChannelLatencyMode.LOW)
                                .recordingConfigurationArn(recordingArn)
                                .tags(Map.of("Project", "tcomuse")));
        return new Channel(
                created.channel().arn(),
                created.streamKey().arn(),
                created.channel().ingestEndpoint(),
                created.channel().playbackUrl());
    }

    @Override
    public String readStreamKey(String streamKeyArn) {
        return ivs.getStreamKey(request -> request.arn(streamKeyArn)).streamKey().value();
    }

    @Override
    public boolean close(String arn, String streamKeyArn) {
        // 키를 먼저 지워야 끊은 뒤에 저절로 다시 잇지 못한다.
        try {
            ivs.deleteStreamKey(request -> request.arn(streamKeyArn));
        } catch (ResourceNotFoundException alreadyDeleted) {
            // 앞서 여기까지 하고 멈췄던 것이다.
        } catch (ConflictException sending) {
            // 키를 못 지워도 영상은 끊는다. 키는 다음 차례에, 늦어도 채널과 함께 지워진다.
        }
        try {
            ivs.stopStream(request -> request.channelArn(arn));
        } catch (ChannelNotBroadcastingException | ResourceNotFoundException notSending) {
            // 쇼호스트가 먼저 끊었다.
        }
        try {
            ivs.deleteChannel(request -> request.arn(arn));
        } catch (ResourceNotFoundException alreadyDeleted) {
            return true;
        } catch (ConflictException stillStopping) {
            return false;
        }
        return true;
    }

    @Override
    public void destroy() {
        ivs.close();
    }
}
