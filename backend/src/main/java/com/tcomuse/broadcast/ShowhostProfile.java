package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.net.URI;
import java.util.regex.Pattern;

record ShowhostProfile(String career, String videoUrl, Long version) {
    private static final Pattern VIDEO = Pattern.compile("[A-Za-z0-9_-]{11}");

    static String link(String id) {
        return id == null ? null : "https://www.youtube.com/watch?v=" + id;
    }

    String checkedCareer() {
        if (version == null || version < 0) throw invalid("소개를 다시 불러와 주세요.");
        if (career == null || career.isBlank()) return null;
        if (career.length() > 500 || career.indexOf(0) >= 0)
            throw invalid("경력은 500자 이내의 글로 적어 주세요.");
        return career.strip();
    }

    // 원본 주소는 저장하거나 서버에서 열지 않는다. 식별자로 새 주소를 만들어 추적 매개변수도 버린다.
    String videoId() {
        if (videoUrl == null || videoUrl.isBlank()) return null;
        var error = invalid("유튜브 영상의 https 주소를 확인해 주세요.");
        URI url;
        try {
            url = URI.create(videoUrl.strip());
        } catch (IllegalArgumentException e) {
            throw error;
        }
        if (!"https".equalsIgnoreCase(url.getScheme())
                || url.getHost() == null
                || url.getRawUserInfo() != null
                || url.getPort() != -1) throw error;
        String path = url.getRawPath();
        String id = null;
        switch (url.getHost().toLowerCase(java.util.Locale.ROOT)) {
            case "youtu.be" -> {
                if (path.startsWith("/")) id = path.substring(1);
            }
            case "youtube.com", "www.youtube.com", "m.youtube.com" -> {
                if (path.equals("/watch") && url.getRawQuery() != null) {
                    for (String pair : url.getRawQuery().split("&")) {
                        if (pair.startsWith("v=")) {
                            if (id != null) throw error;
                            id = pair.substring(2);
                        }
                    }
                } else if (path.startsWith("/shorts/") || path.startsWith("/live/")) {
                    id = path.substring(path.indexOf('/', 1) + 1);
                }
            }
            default -> throw error;
        }
        if (id == null || !VIDEO.matcher(id).matches()) throw error;
        return id;
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }
}
