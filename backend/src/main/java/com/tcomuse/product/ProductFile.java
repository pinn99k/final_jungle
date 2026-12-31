package com.tcomuse.product;

import java.util.UUID;

/** 사진과 그 상품의 3D 파일은 대표 사진의 번호를 공유하고 확장자로 구분한다. */
record ProductFile(UUID id, boolean model) {

    private static final String PREFIX = "/api/products/images/";
    private static final String MARKER = "?model=1";

    static ProductFile photo(UUID id) {
        return new ProductFile(id, false);
    }

    static ProductFile model(UUID id) {
        return new ProductFile(id, true);
    }

    String filename() {
        return id + (model ? ".glb" : ".jpg");
    }

    String contentType() {
        return model ? "model/gltf-binary" : "image/jpeg";
    }

    String photoUrl(boolean hasModel) {
        return PREFIX + id + (hasModel ? MARKER : "");
    }

    static String modelUrl(String photoUrl) {
        if (photoUrl == null || !photoUrl.startsWith(PREFIX) || !photoUrl.endsWith(MARKER)) {
            return null;
        }
        return photoUrl.substring(0, photoUrl.length() - MARKER.length()) + "?format=glb";
    }
}
