package com.tcomuse.broadcast;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class ShowhostService {
    record Summary(
            long id,
            String nickname,
            long broadcastCount,
            long recordedCount,
            BigDecimal averageVisitors,
            Long averageSales) {}

    record Detail(
            @JsonUnwrapped Summary summary,
            String career,
            String videoUrl,
            boolean hasPublicProfile) {}

    private final JdbcClient jdbc;
    private final ShowcaseService showcase;

    ShowhostService(JdbcClient jdbc, ShowcaseService showcase) {
        this.jdbc = jdbc;
        this.showcase = showcase;
    }

    ShowhostProfile mine(CurrentMember me) {
        require(me, Role.SHOWHOST);
        return read(me.id());
    }

    private ShowhostProfile read(long id) {
        return jdbc.sql(
                        "SELECT career, youtube_video_id, version FROM showhost_profiles WHERE member_id = :id")
                .param("id", id)
                .query((row, index) ->
                        new ShowhostProfile(
                                row.getString(1),
                                ShowhostProfile.link(row.getString(2)),
                                row.getLong(3)))
                .optional()
                .orElseGet(() -> new ShowhostProfile(null, null, 0L));
    }

    @Transactional
    ShowhostProfile save(CurrentMember me, ShowhostProfile input) {
        require(me, Role.SHOWHOST);
        String career = input.checkedCareer();
        String video = input.videoId();
        // 최초 등록 경쟁은 기본 키로, 수정 경쟁은 읽어 간 버전으로 막는다.
        String sql =
                input.version() == 0
                        ? """
                        INSERT INTO showhost_profiles(member_id, career, youtube_video_id, version)
                        VALUES (:id, :career, :video, 1) ON CONFLICT (member_id) DO NOTHING
                        """
                        : """
                        UPDATE showhost_profiles SET career=:career, youtube_video_id=:video, version=version+1
                        WHERE member_id=:id AND version=:version
                        """;
        int saved =
                jdbc.sql(sql)
                        .param("id", me.id())
                        .param("career", career)
                        .param("video", video)
                        .param("version", input.version())
                        .update();
        if (saved == 0)
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "다른 창에서 소개를 저장했어요. 최신 소개를 다시 확인해 주세요.");
        return new ShowhostProfile(career, ShowhostProfile.link(video), input.version() + 1);
    }

    List<Summary> search(CurrentMember me, String name) {
        return summaries(me, "strpos(lower(m.nickname), lower(:name)) > 0")
                .param("name", name.strip())
                .query(Summary.class)
                .list();
    }

    Detail detail(CurrentMember me, long id) {
        Summary summary =
                summaries(me, "m.id = :id")
                        .param("id", id)
                        .query(Summary.class)
                        .optional()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        var profile = read(id);
        return new Detail(
                summary, profile.career(), profile.videoUrl(), showcase.hasPublicShow(id));
    }

    private JdbcClient.StatementSpec summaries(CurrentMember me, String filter) {
        require(me, Role.COMPANY);
        // 집계 전에 소속 기업을 제한한다. 이력이 없는 진행자도 검색되도록 회원에서 시작한다.
        return jdbc.sql(
                        """
                        WITH candidates AS (
                            SELECT m.id, m.nickname FROM members m
                            WHERE m.role = 'SHOWHOST' AND m.withdrawn_at IS NULL AND %s
                        ), stats AS (
                            WITH visible AS (
                                SELECT b.id, b.host_id FROM broadcasts b JOIN candidates c ON c.id = b.host_id
                                WHERE b.company_id = :company AND b.status = 'ENDED'
                            )
                            %s
                        )
                        SELECT c.id, c.nickname, coalesce(s.broadcast_count, 0) AS broadcast_count,
                               coalesce(s.recorded_count, 0) AS recorded_count, s.average_visitors, s.average_sales
                        FROM candidates c LEFT JOIN stats s ON s.host_id = c.id
                        ORDER BY s.average_sales DESC NULLS LAST, c.nickname, c.id
                        """
                                .formatted(filter, BroadcastComparisonService.HOST_STATS))
                .param("company", me.id());
    }

    private static void require(CurrentMember me, Role role) {
        if (me.role() != role) throw new BusinessException(ErrorCode.FORBIDDEN);
    }
}
