package com.tcomuse.broadcast;

import com.tcomuse.broadcast.Recordings.Recording;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 긴 녹화에서 한 장면만 잘라 낸 HLS 재생 목록. 영상은 그대로 두고, 그 장면의 조각만 적은 목록을 새로 만든다.
 *
 * <p>조각 하나는 큰 파일의 한 부분(BYTERANGE)이다. 앞의 조각을 빼면 어디부터인지 알 수 없는 줄이 생기므로 시작하는 곳을 늘 적는다.
 */
class ScenePlaylist {

    private static final Pattern MAP_URI = Pattern.compile("URI=\"([^\"]*)\"");

    private record Piece(
            Instant start, Duration length, String extinf, String range, String map, URI uri) {

        Instant end() {
            return start.plus(length);
        }

        boolean contains(Instant at) {
            return !at.isBefore(start) && at.isBefore(end());
        }
    }

    private final List<List<Piece>> runs;

    private final boolean reachedEnd;

    private ScenePlaylist(List<List<Piece>> runs, boolean reachedEnd) {
        this.runs = runs;
        this.reachedEnd = reachedEnd;
    }

    /** 조각은 일부만 재생하게 할 수 없으므로 실제 방송 안에 온전히 들어온 것만 공개한다. */
    static ScenePlaylist forBroadcast(List<Recording> recordings, Instant start, Instant end) {
        List<List<Piece>> runs = new ArrayList<>();
        boolean reachedEnd = false;
        for (Recording recording : recordings) {
            for (List<Piece> run : read(recording)) {
                List<Piece> inside = new ArrayList<>();
                for (Piece piece : run) {
                    Instant until = piece.end();
                    if (end != null && !until.isBefore(end)) reachedEnd = true;
                    if (!piece.start().isBefore(start) && (end == null || !until.isAfter(end)))
                        inside.add(piece);
                }
                if (!inside.isEmpty()) runs.add(inside);
            }
        }
        return new ScenePlaylist(runs, reachedEnd);
    }

    boolean reachedEnd() {
        return reachedEnd;
    }

    /** 방송 공개 범위 안에서는 소개 시작 시각에 걸친 조각도 재생한다. */
    ScenePlaylist cut(Instant from, Instant to) {
        List<List<Piece>> selected = new ArrayList<>();
        for (List<Piece> run : runs) {
            List<Piece> inside =
                    run.stream()
                            .filter(piece -> piece.end().isAfter(from))
                            .filter(piece -> to == null || piece.start().isBefore(to))
                            .toList();
            if (!inside.isEmpty()) selected.add(inside);
        }
        return new ScenePlaylist(selected, reachedEnd);
    }

    /** 끊긴 구간을 고르면 뒤의 엉뚱한 영상으로 건너뛰지 않는다. */
    boolean contains(Instant at) {
        return runs.stream().flatMap(List::stream).anyMatch(piece -> piece.contains(at));
    }

    /** 방송 시계에서 빠진 구간은 재생 시간에 더하지 않는다. 조각별 반올림 오차도 누적하지 않는다. */
    OptionalLong positionMs(Instant at) {
        Duration played = Duration.ZERO;
        for (var run : runs) {
            for (var piece : run) {
                if (piece.contains(at)) {
                    return OptionalLong.of(
                            played.plus(Duration.between(piece.start(), at)).toMillis());
                }
                played = played.plus(piece.length());
            }
        }
        return OptionalLong.empty();
    }

    boolean pendingAt(Instant at) {
        return !reachedEnd
                && runs.stream()
                        .flatMap(List::stream)
                        .noneMatch(piece -> piece.start().isAfter(at));
    }

    Duration length() {
        return runs.stream()
                .flatMap(List::stream)
                .map(Piece::length)
                .reduce(Duration.ZERO, Duration::plus);
    }

    String text() {
        long longest =
                runs.stream()
                        .flatMap(List::stream)
                        .mapToLong(piece -> piece.length().plusNanos(999_999_999).toSeconds())
                        .max()
                        .orElse(1);
        StringBuilder text = new StringBuilder();
        line(text, "#EXTM3U");
        line(text, "#EXT-X-VERSION:6");
        line(text, "#EXT-X-TARGETDURATION:" + longest);
        line(text, "#EXT-X-MEDIA-SEQUENCE:0");
        line(text, "#EXT-X-PLAYLIST-TYPE:VOD");
        String map = null;
        for (int i = 0; i < runs.size(); i++) {
            if (i > 0) {
                line(text, "#EXT-X-DISCONTINUITY");
            }
            for (Piece piece : runs.get(i)) {
                if (piece.map() != null && !piece.map().equals(map)) {
                    line(text, piece.map());
                }
                map = piece.map();
                line(text, piece.extinf());
                if (piece.range() != null) {
                    line(text, "#EXT-X-BYTERANGE:" + piece.range());
                }
                line(text, piece.uri().toString());
            }
        }
        line(text, "#EXT-X-ENDLIST");
        return text.toString();
    }

    /** 이어지는 조각끼리 묶는다. 영상이 끊긴 곳(DISCONTINUITY)에서 나뉜다. */
    private static List<List<Piece>> read(Recording recording) {
        List<List<Piece>> runs = new ArrayList<>();
        List<Piece> run = new ArrayList<>();
        Instant at = recording.startedAt();
        String map = null;
        String extinf = null;
        String range = null;
        URI rangeUri = null;
        long rangeEnd = 0;
        for (String raw : recording.playlist().lines().toList()) {
            String line = raw.strip();
            if (line.startsWith("#EXTINF:")) {
                extinf = line;
            } else if (line.startsWith("#EXT-X-BYTERANGE:")) {
                range = value(line);
            } else if (line.startsWith("#EXT-X-PROGRAM-DATE-TIME:")) {
                // 조각마다 찍힌 때가 있으면 길이를 더한 것보다 정확하다.
                at = OffsetDateTime.parse(value(line)).toInstant();
            } else if (line.startsWith("#EXT-X-MAP:")) {
                map = absolute(line, recording.playlistUrl());
            } else if (line.equals("#EXT-X-DISCONTINUITY")) {
                runs.add(run);
                run = new ArrayList<>();
            } else if (!line.isEmpty() && !line.startsWith("#") && extinf != null) {
                URI uri = recording.playlistUrl().resolve(line);
                if (range != null) {
                    String[] parts = range.split("@");
                    long size = Long.parseLong(parts[0]);
                    long offset =
                            parts.length > 1
                                    ? Long.parseLong(parts[1])
                                    : uri.equals(rangeUri) ? rangeEnd : 0;
                    range = size + "@" + offset;
                    rangeUri = uri;
                    rangeEnd = offset + size;
                }
                Duration length = length(extinf);
                run.add(new Piece(at, length, extinf, range, map, uri));
                at = at.plus(length);
                extinf = null;
                range = null;
            }
        }
        runs.add(run);
        return runs;
    }

    private static Duration length(String extinf) {
        String seconds = value(extinf).split(",", 2)[0];
        return Duration.ofNanos(Math.round(Double.parseDouble(seconds) * 1_000_000_000));
    }

    private static String absolute(String map, URI playlistUrl) {
        Matcher uri = MAP_URI.matcher(map);
        return uri.replaceFirst(found ->
                Matcher.quoteReplacement("URI=\"" + playlistUrl.resolve(found.group(1)) + "\""));
    }

    private static String value(String line) {
        return line.substring(line.indexOf(':') + 1);
    }

    private static void line(StringBuilder text, String line) {
        text.append(line).append('\n');
    }
}
