package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tcomuse.auth.LoginMember;
import com.tcomuse.auth.Role;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** 실제 PostgreSQL과 Redis로 방송 API를 확인한다. Docker가 없는 PC에서는 건너뛰고 CI에서 실행한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class BroadcastApiTest {

    private static final LoginMember HOST = member(7, Role.SHOWHOST);
    private static final LoginMember OTHER = member(8, Role.SHOWHOST);
    private static final LoginMember BUYER = member(9, Role.BUYER);

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    // 로그인 세션 저장소. 앱이 켜질 때 연결한다 (ADR-0008).
    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired private MockMvc mockMvc;

    @Test
    void demoBroadcastExistsLocally() throws Exception {
        mockMvc.perform(get("/api/broadcasts/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hostId").value(1))
                .andExpect(jsonPath("$.data.categoryCode").value("COSMETICS"));
    }

    @Test
    void movesFromScheduledToLiveToEnded() throws Exception {
        int id = create();

        change(id, "start", HOST)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LIVE"))
                .andExpect(jsonPath("$.data.startedAt").isNotEmpty());
        mockMvc.perform(get("/api/broadcasts").param("status", "LIVE"))
                .andExpect(jsonPath("$.data[?(@.id == " + id + ")]").isNotEmpty());
        change(id, "end", HOST)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ENDED"))
                .andExpect(jsonPath("$.data.endedAt").isNotEmpty());

        // 바뀐 상태가 응답에만 있지 않고 DB에 저장됐는지 다시 조회한다.
        mockMvc.perform(get("/api/broadcasts/" + id))
                .andExpect(jsonPath("$.data.status").value("ENDED"));
        change(id, "start", HOST)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE"));
    }

    @Test
    void cannotEndBeforeStart() throws Exception {
        change(create(), "end", HOST)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE"));
    }

    @Test
    void onlyHostCanStartAndEnd() throws Exception {
        int id = create();

        change(id, "start", OTHER)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        change(id, "start", HOST).andExpect(status().isOk());
        change(id, "end", OTHER).andExpect(status().isForbidden());
    }

    @Test
    void simultaneousStartsSucceedOnlyOnce() throws Exception {
        int id = create();
        Callable<Integer> start =
                () -> change(id, "start", HOST).andReturn().getResponse().getStatus();

        try (var pool = Executors.newFixedThreadPool(5)) {
            List<Integer> statuses =
                    pool.invokeAll(List.of(start, start, start, start, start)).stream()
                            .map(future -> future.resultNow())
                            .toList();
            assertThat(statuses).containsExactlyInAnyOrder(200, 409, 409, 409, 409);
        }
    }

    @Test
    void onlyShowhostsCanCreateStartAndEnd() throws Exception {
        String body = "{\"title\":\"수분 앰플 방송\"}";
        createRequest(BUYER, body)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        change(1, "start", BUYER).andExpect(status().isForbidden());
        change(1, "end", BUYER).andExpect(status().isForbidden());

        mockMvc.perform(post("/api/broadcasts/1/start").with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsInvalidRequests() throws Exception {
        createRequest(HOST, "{\"title\":\" \"}").andExpect(status().isBadRequest());
        createRequest(HOST, "{\"title\":\"" + "가".repeat(101) + "\"}")
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/broadcasts/999999")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/broadcasts").param("status", "NOPE"))
                .andExpect(status().isBadRequest());
    }

    private int create() throws Exception {
        String body =
                createRequest(HOST, "{\"title\":\"수분 앰플 방송\"}")
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.status").value("SCHEDULED"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private ResultActions createRequest(LoginMember member, String body) throws Exception {
        return mockMvc.perform(
                post("/api/broadcasts")
                        .with(user(member))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions change(int id, String action, LoginMember member) throws Exception {
        return mockMvc.perform(
                post("/api/broadcasts/" + id + "/" + action).with(user(member)).with(csrf()));
    }

    private static LoginMember member(long id, Role role) {
        return new LoginMember(id, id + "@tcomuse.test", "", "회원" + id, role);
    }
}
