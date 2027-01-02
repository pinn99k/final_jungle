package com.tcomuse.product;

import java.util.UUID;

/** 사진과 그 상품의 3D 파일은 대표 사진의 번호를 공유하고 확장자로 구분한다. */
public record ProductFile(UUID id, boolean model) {

    private static final String PREFIX = "/api/products/images/";
    private static final String MARKER = "?model=1";

    static ProductFile photo(UUID id) {
        return new ProductFile(id, false);
    }

    static ProductFile registeredPhoto(String url) {
        String path = photoPath(url);
        if (path == null || !path.startsWith(PREFIX)) throw new IllegalArgumentException();
        return photo(UUID.fromString(path.substring(PREFIX.length())));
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

    private static boolean hasModel(String url) {
        return url != null && url.startsWith(PREFIX) && url.endsWith(MARKER);
    }

    /** 공유 미리보기와 운영자 사진 조회에는 대표 사진의 3D 등록 표시가 필요 없다. */
    public static String photoPath(String url) {
        return hasModel(url) ? url.substring(0, url.length() - MARKER.length()) : url;
    }

    static String modelUrl(String photoUrl) {
        return hasModel(photoUrl) ? photoPath(photoUrl) + "?format=glb" : null;
    }
}
