package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/** 한국 날짜별로 백엔드 전체가 한도를 나눈다. 반환이 늦어도 다음 날 한도를 깎지 않는다. */
@Component
class ProductQaBudget {
    private static final Logger log = LoggerFactory.getLogger(ProductQaBudget.class);
    static final int MAX_INPUT = 32768;
    static final int MAX_OUTPUT = 64;
    static final long DAILY = 500_000_000L;
    static final long HOLD = cost(MAX_INPUT, MAX_OUTPUT);
    private static final RedisScript<Long> RESERVE =
            RedisScript.of(
                    """
                    local count = redis.call('INCR', KEYS[2])
                    if count == 1 then redis.call('EXPIRE', KEYS[2], 30) end
                    if count > 10 then return -1 end
                    local used = tonumber(redis.call('GET', KEYS[1]) or '0')
                    if used + tonumber(ARGV[1]) > tonumber(ARGV[2]) then return 0 end
                    redis.call('INCRBY', KEYS[1], ARGV[1])
                    redis.call('EXPIRE', KEYS[1], 172800)
                    return 1
                    """,
                    Long.class);
    private static final RedisScript<Long> REFUND =
            RedisScript.of(
                    """
                    if tonumber(redis.call('GET', KEYS[1]) or '0') < tonumber(ARGV[1]) then return 0 end
                    return redis.call('DECRBY', KEYS[1], ARGV[1])
                    """,
                    Long.class);

    private final StringRedisTemplate redis;

    ProductQaBudget(StringRedisTemplate redis) {
        this.redis = redis;
    }

    // 서울 호출 단가(백만 토큰당 입력 0.041달러, 출력 0.164달러), 1달러 1,500원 가정. 백만분의 1원으로 올림.
    static long cost(int in, int out) {
        return (in * 123L + out * 492L + 1) / 2;
    }

    String reserve(long memberId) {
        String day = LocalDate.now(ZoneId.of("Asia/Seoul")).toString();
        String key = "{product-qa}:day:" + day;
        try {
            Long result =
                    redis.execute(
                            RESERVE,
                            List.of(key, "{product-qa}:member:" + memberId),
                            Long.toString(HOLD),
                            Long.toString(DAILY));
            if (Long.valueOf(1).equals(result)) return key;
            if (Long.valueOf(-1).equals(result))
                throw new BusinessException(ErrorCode.TOO_MANY_ATTEMPTS);
            if (Long.valueOf(0).equals(result))
                throw new BusinessException(
                        ErrorCode.PRODUCT_QA_UNAVAILABLE, "오늘은 AI 답변 한도를 다 썼어요. 내일 다시 질문해 주세요.");
        } catch (DataAccessException ex) {
            log.warn("상품 질문 한도를 확인하지 못해 호출 중지");
        }
        throw new BusinessException(ErrorCode.PRODUCT_QA_UNAVAILABLE);
    }

    void settle(String key, int input, int output) {
        try {
            redis.execute(REFUND, List.of(key), Long.toString(HOLD - cost(input, output)));
        } catch (DataAccessException ex) {
            log.warn("상품 질문 정산 실패로 최대 예약액 유지");
        }
    }
}
