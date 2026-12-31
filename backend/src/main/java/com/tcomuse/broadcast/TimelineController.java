package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.*;

@RestController
class TimelineController {
    private final TimelineKeys keys;
    private final TimelineService timelines;

    TimelineController(TimelineKeys keys, TimelineService timelines) {
        this.keys = keys;
        this.timelines = timelines;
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

    record Options(boolean enabled, boolean autoSwitch) {}

    @GetMapping("/api/broadcasts/{id}/timeline/settings")
    ApiResponse<TimelineService.Settings> status(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(timelines.settings(id, me.id()));
    }

    @PostMapping("/api/broadcasts/{id}/timeline/settings")
    ApiResponse<Void> settings(
            @PathVariable long id, CurrentMember me, @RequestBody Options options) {
        timelines.configure(id, me.id(), options.enabled(), options.autoSwitch());
        return ApiResponse.ok();
    }
}
