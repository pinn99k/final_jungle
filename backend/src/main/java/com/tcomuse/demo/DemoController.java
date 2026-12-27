package com.tcomuse.demo;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 화면이 '시연 방송으로 가기'를 보일 때 읽는다. 내 컴퓨터에서만 열린다. */
@RestController
@Profile("local")
class DemoController {

    private final JdbcClient jdbc;

    DemoController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Demo(long broadcastId) {}

    @GetMapping("/api/dev/demo")
    ApiResponse<Demo> demo() {
        long broadcastId =
                jdbc.sql("SELECT id FROM broadcasts WHERE title = :title ORDER BY id LIMIT 1")
                        .param("title", DemoDataInitializer.LIVE_TITLE)
                        .query(Long.class)
                        .optional()
                        .orElseThrow(() ->
                                new BusinessException(ErrorCode.NOT_FOUND, "시연 방송을 찾을 수 없습니다."));
        return ApiResponse.ok(new Demo(broadcastId));
    }
}
