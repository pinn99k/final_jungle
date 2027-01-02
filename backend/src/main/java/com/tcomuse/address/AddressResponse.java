package com.tcomuse.address;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 저장한 배송지 하나. */
public record AddressResponse(
        long id,
        String recipient,
        String phone,
        String zonecode,
        String address,
        String detail,
        @JsonProperty("isDefault") boolean isDefault,
        int version) {}
