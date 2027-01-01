package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
class TimelineController {
    private final TimelineKeys keys;
    private final TimelineService timelines;
    private final TimelineChapters chapters;

    TimelineController(TimelineKeys keys, TimelineService timelines, TimelineChapters chapters) {
        this.keys = keys;
        this.timelines = timelines;
        this.chapters = chapters;
    }

    record NewKey(String value) {
        @Override
        public String toString() {
            return "NewKey[비공개]";
        }
    }

    @GetMapping("/api/admin/timeline/key")
    ApiResponse<Boolean> status() {
        return ApiResponse.ok(keys.active().isPresent());
    }

    @PostMapping("/api/admin/timeline/key")
    ApiResponse<Void> register(@RequestBody NewKey key) {
        if (key.value() == null || !key.value().matches("[!-~]{16,480}"))
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "키 형식을 확인해 주세요.");
        keys.replace(key.value());
        return ApiResponse.ok();
    }

    @DeleteMapping("/api/admin/timeline/key")
    ApiResponse<Void> delete() {
        keys.disable();
        return ApiResponse.ok();
    }

    record Access(String reason) {}

    @PostMapping("/api/admin/timeline/{id}/captions")
    ApiResponse<List<TimelineService.Caption>> captions(
            @PathVariable long id, CurrentMember me, @RequestBody Access access) {
        return ApiResponse.ok(timelines.captions(id, me.id(), access.reason()));
    }

    @DeleteMapping("/api/broadcasts/{id}/replay")
    ApiResponse<Void> deleteReplay(@PathVariable long id, CurrentMember me) {
        timelines.deleteReplay(id, me);
        return ApiResponse.ok();
    }

    @GetMapping("/api/broadcasts/{id}/timeline")
    ApiResponse<TimelineService.Timeline> read(
            @PathVariable long id, Optional<CurrentMember> viewer) {
        return ApiResponse.ok(timelines.read(id, ReplayManagement.isAdmin(viewer)));
    }

    @GetMapping("/api/broadcasts/{id}/timeline/marks")
    ApiResponse<TimelineChapters.History> marks(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(chapters.read(id, me.id()));
    }

    @PostMapping("/api/broadcasts/{id}/timeline/marks")
    ApiResponse<TimelineChapters.Chapter> save(
            @PathVariable long id,
            CurrentMember me,
            @Valid @RequestBody TimelineChapters.Edit edit) {
        return ApiResponse.ok(chapters.save(id, me.id(), edit));
    }

    @PostMapping("/api/broadcasts/{id}/timeline/marks/remove")
    ApiResponse<Void> remove(
            @PathVariable long id,
            CurrentMember me,
            @Valid @RequestBody TimelineChapters.Chapter chapter) {
        chapters.delete(id, me.id(), chapter);
        return ApiResponse.ok();
    }

    record Options(boolean enabled, boolean autoSwitch, UUID revision) {}

    @GetMapping("/api/broadcasts/{id}/timeline/settings")
    ApiResponse<TimelineService.Settings> status(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(timelines.settings(id, me.id()));
    }

    @PostMapping("/api/broadcasts/{id}/timeline/settings")
    ApiResponse<Void> settings(
            @PathVariable long id, CurrentMember me, @RequestBody Options options) {
        timelines.configure(
                id, me.id(), options.enabled(), options.autoSwitch(), options.revision());
        return ApiResponse.ok();
    }
}
