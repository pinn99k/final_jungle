package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts")
class BroadcastController {

    private final BroadcastService service;
    private final BroadcastHostService hostService;
    private final BroadcastVideoService videoService;
    private final BookingService bookingService;
    private final BroadcastReportService reports;
    private final BroadcastComparisonService comparisons;
    private final LiveMetricsService liveMetrics;
    private final ViewingService viewing;

    BroadcastController(
            BroadcastService service,
            BroadcastHostService hostService,
            BroadcastVideoService videoService,
            BookingService bookingService,
            BroadcastReportService reports,
            BroadcastComparisonService comparisons,
            LiveMetricsService liveMetrics,
            ViewingService viewing) {
        this.service = service;
        this.hostService = hostService;
        this.videoService = videoService;
        this.bookingService = bookingService;
        this.reports = reports;
        this.comparisons = comparisons;
        this.liveMetrics = liveMetrics;
        this.viewing = viewing;
    }

    @GetMapping
    ApiResponse<List<LiveBroadcastResponse>> live() {
        return ApiResponse.ok(service.live());
    }

    @GetMapping("/mine")
    ApiResponse<List<MyBroadcastResponse>> mine(CurrentMember me) {
        return ApiResponse.ok(hostService.mine(me));
    }

    @GetMapping("/hosts")
    ApiResponse<List<BookingStore.Host>> hosts() {
        return ApiResponse.ok(bookingService.hosts());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<MyBroadcastResponse> book(
            @Valid @RequestBody BookingRequest request, CurrentMember me) {
        return ApiResponse.ok(bookingService.book(me.id(), request));
    }

    @PostMapping("/{id}/ingest")
    ApiResponse<BroadcastVideoService.Ingest> ingest(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(videoService.ingest(id, me.id()).orElse(null));
    }

    @PostMapping("/{id}/start")
    ApiResponse<BroadcastHostService.Started> start(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(hostService.start(id, me.id()));
    }

    record Introduction(@NotNull Long productId, Long eventId) {}

    @PostMapping("/{id}/current-product")
    ApiResponse<CurrentProduct> introduce(
            @PathVariable long id, @Valid @RequestBody Introduction request, CurrentMember me) {
        return ApiResponse.ok(
                hostService.introduce(id, me.id(), request.productId(), request.eventId()));
    }

    record Finish(Long eventId) {}

    @PostMapping("/{id}/current-product/end")
    ApiResponse<CurrentProduct> finish(
            @PathVariable long id,
            CurrentMember me,
            @RequestBody(required = false) Finish request) {
        return ApiResponse.ok(
                hostService.finish(id, me.id(), request == null ? null : request.eventId()));
    }

    record NoticeRequest(String body) {}

    @PostMapping("/{id}/notice")
    ApiResponse<BroadcastNotice> notice(
            @PathVariable long id, @RequestBody NoticeRequest request, CurrentMember me) {
        return ApiResponse.ok(hostService.notice(id, me.id(), request.body()));
    }

    @PostMapping("/{id}/end")
    ApiResponse<BroadcastHostService.Ended> end(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(hostService.end(id, me.id()));
    }

    record Signal(@NotNull UUID visitorId, @NotNull UUID playbackId, @NotNull Boolean watching) {}

    @PostMapping("/{id}/entries")
    ApiResponse<Void> signal(@PathVariable long id, @Valid @RequestBody Signal signal) {
        viewing.signal(id, signal.visitorId(), signal.playbackId(), signal.watching());
        return ApiResponse.ok();
    }

    @GetMapping("/comparison")
    ApiResponse<BroadcastComparisonService.Comparison> compare(CurrentMember me) {
        return ApiResponse.ok(comparisons.get(me));
    }

    @GetMapping("/{id}/live-metrics")
    ApiResponse<LiveMetricsService.Metrics> metrics(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(liveMetrics.get(id, me));
    }

    @GetMapping("/{id}/report")
    ApiResponse<BroadcastReportService.Report> report(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(reports.get(id, me));
    }

    @GetMapping(value = "/{id}/share", produces = "text/html;charset=UTF-8")
    ResponseEntity<String> share(@PathVariable long id, HttpServletRequest request) {
        var preview = service.share(id);
        return ResponseEntity.status(preview.isPresent() ? HttpStatus.OK : HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                .body(preview.map(page -> page.html(request)).orElse(BroadcastShare.MISSING));
    }

    @GetMapping("/{id}")
    ApiResponse<BroadcastResponse> get(@PathVariable long id, Optional<CurrentMember> viewer) {
        return ApiResponse.ok(service.get(id, ReplayManagement.isAdmin(viewer)));
    }
}
