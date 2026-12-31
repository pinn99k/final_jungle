package com.tcomuse.broadcast;

import com.tcomuse.broadcast.Recordings.Recording;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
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
    }

    private final List<List<Piece>> runs;

    private ScenePlaylist(List<List<Piece>> runs) {
        this.runs = runs;
    }

    /** {@code from}부터 {@code to}까지. {@code to}가 {@code null}이면 지금까지 녹화한 끝까지다. */
    static ScenePlaylist cut(List<Recording> recordings, Instant from, Instant to) {
        List<List<Piece>> runs = new ArrayList<>();
        for (Recording recording : recordings) {
            for (List<Piece> run : read(recording)) {
                List<Piece> inside =
                        run.stream()
                                .filter(piece -> piece.end().isAfter(from))
                                .filter(piece -> to == null || piece.start().isBefore(to))
                                .toList();
                if (!inside.isEmpty()) {
                    runs.add(inside);
                }
            }
        }
        return new ScenePlaylist(runs);
    }

    /** 끊긴 구간을 고르면 뒤의 엉뚱한 영상으로 건너뛰지 않는다. */
    boolean contains(Instant at) {
        return runs.stream()
                .flatMap(List::stream)
                .anyMatch(piece -> !at.isBefore(piece.start()) && at.isBefore(piece.end()));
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
                        .mapToLong(piece -> piece.length().plusMillis(999).toSeconds())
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
        return Duration.ofMillis(Math.round(Double.parseDouble(seconds) * 1000));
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
