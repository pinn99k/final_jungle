package com.tcomuse.broadcast;

import com.tcomuse.product.ProductFile;
import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

/** 공유 앱이 읽는 HTML이다. 이동 경로에는 서버가 확인한 방송 번호만 넣는다. */
record BroadcastShare(long id, String title, String imagePath) {
    static final String MISSING =
            """
            <!doctype html>
            <html lang="ko"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>방송을 열 수 없어요 | SALGU</title></head>
            <body><main><h1>지금은 볼 수 없는 방송이에요.</h1><a href="/live">라이브 보러 가기</a></main></body></html>
            """;
    private static final Pattern IMAGE =
            Pattern.compile(
                    "/api/products/images/[0-9a-fA-F-]+|/demo/[a-zA-Z0-9_-]+[.](jpg|jpeg|png|webp|svg)");

    String html(HttpServletRequest request) {
        String path = "/broadcasts/" + id;
        String origin = HtmlUtils.htmlEscape(origin(request), "UTF-8");
        String text = HtmlUtils.htmlEscape(title, "UTF-8");
        String photo = ProductFile.photoPath(imagePath);
        String image =
                photo != null && IMAGE.matcher(photo).matches()
                        ? "<meta property=\"og:image\" content=\"" + origin + photo + "\">"
                        : "";
        return """
        <!doctype html>
        <html lang="ko"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <title>%1$s | SALGU</title>
        <meta property="og:type" content="website">
        <meta property="og:site_name" content="SALGU">
        <meta property="og:title" content="%1$s">
        <meta property="og:url" content="%2$s/api%3$s/share">
        %4$s
        <meta http-equiv="refresh" content="0;url=%3$s">
        </head><body><a href="%3$s">방송 보러 가기</a></body></html>
        """
                .formatted(text, origin, path, image);
    }

    private static String origin(HttpServletRequest request) {
        // 배포에서는 로드밸런서가 TLS를 끝낸다. 외부에서 보낸 다른 호스트나 이동 주소는 쓰지 않는다.
        boolean secure =
                request.isSecure()
                        || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
        int port = request.getServerPort();
        return UriComponentsBuilder.newInstance()
                .scheme(secure ? "https" : "http")
                .host(request.getServerName())
                .port(port == 80 || port == 443 ? -1 : port)
                .build()
                .toUriString();
    }
}
