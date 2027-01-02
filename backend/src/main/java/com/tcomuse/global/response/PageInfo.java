package com.tcomuse.global.response;

/** 마지막 줄이 사라진 경우 남아 있는 마지막 페이지를 돌려준다. */
public record PageInfo(int page, int pageSize, long totalCount) {
    public static PageInfo of(int requested, int size, long count) {
        long last = count == 0 ? 1 : (count - 1) / size + 1;
        return new PageInfo((int) Math.min(requested, last), size, count);
    }

    public long offset() {
        return (long) (page - 1) * pageSize;
    }
}
