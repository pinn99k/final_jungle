package com.tcomuse.broadcast;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;
import org.apache.tomcat.util.http.parser.AcceptEncoding;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
    private final ObjectMapper json;
    private final BroadcastReportService reports;
    private final BroadcastComparisonService comparisons;
    private final LiveMetricsService liveMetrics;
    private final ViewingService viewing;

    BroadcastController(
            BroadcastService service,
            BroadcastHostService hostService,
            BroadcastVideoService videoService,
            BookingService bookingService,
            ObjectMapper json,
            BroadcastReportService reports,
            BroadcastComparisonService comparisons,
            LiveMetricsService liveMetrics,
            ViewingService viewing) {
        this.service = service;
        this.hostService = hostService;
        this.videoService = videoService;
        this.bookingService = bookingService;
        this.json = json;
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

    @GetMapping(value = "/{id}/report", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> report(
            @PathVariable long id,
            CurrentMember me,
            @RequestHeader(value = HttpHeaders.ACCEPT_ENCODING, defaultValue = "") String encoding)
            throws IOException {
        var body = ApiResponse.ok(reports.get(id, me));
        var response =
                ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_JSON)
                        .varyBy(HttpHeaders.ACCEPT_ENCODING);
        if (!acceptsGzip(encoding)) return response.body(body);

        // 리포트만 압축한다. JSON 원본을 한 번 더 메모리에 쌓지 않고 압축 스트림에 쓴다.
        var bytes = new ByteArrayOutputStream();
        try (var gzip = new ReportGzipStream(bytes)) {
            json.writeValue(gzip, body);
        }
        return response.header(HttpHeaders.CONTENT_ENCODING, "gzip").body(bytes.toByteArray());
    }

    private static final class ReportGzipStream extends GZIPOutputStream {
        ReportGzipStream(ByteArrayOutputStream bytes) throws IOException {
            super(bytes, 8192);
            // 긴 리포트에서는 기본 압축 단계의 CPU 비용이 구간 병합으로 줄인 시간을 상쇄한다.
            def.setLevel(Deflater.BEST_SPEED);
        }
    }

    private static boolean acceptsGzip(String encoding) throws IOException {
        boolean wildcard = false;
        // Tomcat 파서는 q=0 항목을 버린다. gzip의 명시적 거절이 *보다 우선하도록 따로 읽는다.
        for (String item : encoding.split(",")) {
            String name = item.split(";", 2)[0].trim();
            if ("gzip".equalsIgnoreCase(name)) {
                return !AcceptEncoding.parse(new StringReader(item)).isEmpty();
            }
            if ("*".equals(name)) {
                wildcard = !AcceptEncoding.parse(new StringReader(item)).isEmpty();
            }
        }
        return wildcard;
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
