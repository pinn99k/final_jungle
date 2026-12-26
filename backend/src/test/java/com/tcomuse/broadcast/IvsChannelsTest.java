package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import software.amazon.awssdk.services.ivs.IvsClient;
import software.amazon.awssdk.services.ivs.model.ChannelType;
import software.amazon.awssdk.services.ivs.model.ConflictException;
import software.amazon.awssdk.services.ivs.model.DeleteChannelRequest;
import software.amazon.awssdk.services.ivs.model.DeleteChannelResponse;
import software.amazon.awssdk.services.ivs.model.DeleteStreamKeyRequest;
import software.amazon.awssdk.services.ivs.model.DeleteStreamKeyResponse;
import software.amazon.awssdk.services.ivs.model.StopStreamRequest;
import software.amazon.awssdk.services.ivs.model.StopStreamResponse;

class IvsChannelsTest {

    private final IvsClient ivs = mock(IvsClient.class, CALLS_REAL_METHODS);
    private final IvsChannels channels = new IvsChannels(ivs, ChannelType.BASIC, "recording-arn");

    @BeforeEach
    void answers() {
        doReturn(DeleteStreamKeyResponse.builder().build())
                .when(ivs)
                .deleteStreamKey(any(DeleteStreamKeyRequest.class));
        doReturn(StopStreamResponse.builder().build())
                .when(ivs)
                .stopStream(any(StopStreamRequest.class));
        doReturn(DeleteChannelResponse.builder().build())
                .when(ivs)
                .deleteChannel(any(DeleteChannelRequest.class));
    }

    @Test
    @DisplayName("T-26 다시 잇지 못하게 키를 먼저 지우고, 끊고, 채널을 지운다")
    void closesInOrder() {
        assertThat(channels.close("arn", "key-arn")).isTrue();

        InOrder order = inOrder(ivs);
        order.verify(ivs).deleteStreamKey(any(DeleteStreamKeyRequest.class));
        order.verify(ivs).stopStream(any(StopStreamRequest.class));
        order.verify(ivs).deleteChannel(any(DeleteChannelRequest.class));
    }

    @Test
    @DisplayName("T-26 송출 중이라 키를 못 지워도 영상은 끊고, 채널은 다음 차례에 지운다")
    void stopsEvenIfKeyStays() {
        ConflictException sending = ConflictException.builder().message("송출 중").build();
        doThrow(sending).when(ivs).deleteStreamKey(any(DeleteStreamKeyRequest.class));
        doThrow(sending).when(ivs).deleteChannel(any(DeleteChannelRequest.class));

        assertThat(channels.close("arn", "key-arn")).isFalse();

        inOrder(ivs).verify(ivs).stopStream(any(StopStreamRequest.class));
    }
}
