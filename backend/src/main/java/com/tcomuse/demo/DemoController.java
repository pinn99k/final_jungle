package com.tcomuse.demo;

import com.tcomuse.auth.Role;
import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 화면이 '누구로 볼지'와 '시연 방송으로 가기'를 보일 때 읽는다. 내 컴퓨터에서만 열린다. */
@RestController
@Profile("local")
class DemoController {

    private final JdbcClient jdbc;

    DemoController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record DemoMember(long id, String nickname, Role role) {}

    record Demo(List<DemoMember> members, long broadcastId) {}

    @GetMapping("/api/dev/demo")
    ApiResponse<Demo> demo() {
        List<DemoMember> members =
                jdbc.sql(
                                """
                                SELECT id, nickname, role FROM members
                                WHERE email IN (:emails) ORDER BY id
                                """)
                        .param("emails", DemoDataInitializer.EMAILS)
                        .query(DemoMember.class)
                        .list();
        long broadcastId =
                jdbc.sql("SELECT min(id) FROM broadcasts WHERE title = :title")
                        .param("title", DemoDataInitializer.LIVE_TITLE)
                        .query(Long.class)
                        .single();
        return ApiResponse.ok(new Demo(members, broadcastId));
    }
}
