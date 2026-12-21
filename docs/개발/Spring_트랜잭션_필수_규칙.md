# Spring `@Transactional` 필수 규칙 (무조건 준수)

> 커머스 핵심 기능(주문 · 재고 동시성 · 결제 · 감사 로그 · 이벤트 발행) 구현 시 **예외 없이 지켜야 하는 절대 규칙**입니다.  
> 아래 규칙 중 하나라도 어기면 컴파일 에러 없이 통과하지만 **운영/부하 테스트에서 초과 판매, 데이터 유실, DB 커넥션 풀 고갈(서버 마비)**로 이어집니다.

---

## 0. 모든 규칙의 출발점: Spring Proxy 원리

Spring의 `@Transactional`은 실제 클래스 앞을 감싸는 **프록시(Proxy) 객체**가 트랜잭션을 열고 닫는 방식으로 동작합니다.

```text
외부 호출 ──▶ [ Proxy: TX 시작 ] ──▶ [ 실제 Service 실행 ] ──▶ [ Proxy: 커밋 / 롤백 ]
```

**외부 Bean에서 Proxy를 통과해 들어올 때만 `@Transactional`이 작동합니다.** 이 한 줄만 기억하면 아래 6가지 규칙의 이유가 모두 명확해집니다.

---

## 규칙 1. 같은 클래스 내부 호출(`this.method()`) 절대 금지

- **NEVER**: 같은 클래스 안에서 `@Transactional`이 붙은 다른 메서드를 직접 호출하지 않는다. `private` / `protected` 메서드에 `@Transactional`을 붙이지 않는다.
- **MUST**: 트랜잭션 경계(또는 `REQUIRES_NEW` 등 전파 속성)가 다른 메서드는 **반드시 별도 클래스(Bean)로 분리**하고, **`public` 메서드**에만 `@Transactional`을 선언한다.
- **어기면 터지는 문제**: Proxy를 거치지 않고 실행되므로 `@Transactional`이 **아무 에러 없이 조용히 무시**된다. (감사 로그가 부모 롤백과 함께 사라지거나, 트랜잭션 자체가 아예 안 열림)

```java
// ❌ 절대 금지: this 호출은 Proxy를 타지 않아 REQUIRES_NEW가 무시됨
@Service
public class OrderService {
    @Transactional
    public void createOrder() {
        this.saveAuditLog(); // 무시됨!
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveAuditLog() { /* ... */ }
}

// ✅ 필수 준수: 별도 Bean으로 분리해 외부에서 호출
@Service
@RequiredArgsConstructor
public class OrderService {
    private final AuditLogService auditLogService;

    @Transactional
    public void createOrder() {
        auditLogService.saveAuditLog(); // Proxy 경유 -> 정상 동작
    }
}
```

---

## 규칙 2. 분산 락(Redis/Redisson)은 무조건 `@Transactional` 바깥에서 잡고 푼다

- **NEVER**: `@Transactional` 메서드 **안에서** Redis 분산 락을 획득하고 해제하지 않는다.
- **MUST**: **Facade 계층(트랜잭션 없음)에서 락 획득 → `@Transactional` Service 호출(커밋 완료) → `finally`에서 락 해제** 순서를 무조건 지킨다.
- **어기면 터지는 문제**: DB 커밋이 끝나기 전에 락이 먼저 풀리면서 다음 요청이 **차감 전 재고**를 읽는다 → **한정 딜 초과 판매 발생.**

```text
❌ 금지 순서: [TX 시작] → [락 획득] → [재고 차감] → [락 해제!] → (커밋 전 다른 요청 진입) → [TX 커밋]
✅ 필수 순서: [락 획득] → [TX 시작 → 재고 차감 → TX 커밋 완료] → [락 해제]
```

```java
// ✅ 필수 준수: Facade(락) -> Service(트랜잭션) 분리
@Component
@RequiredArgsConstructor
public class DealOrderFacade {
    private final RedissonClient redissonClient;
    private final DealOrderService dealOrderService;

    public void order(Long dealId, Long memberId) {
        RLock lock = redissonClient.getLock("lock:deal:" + dealId);
        lock.lock();
        try {
            dealOrderService.decreaseStockAndOrder(dealId, memberId); // 내부 @Transactional 커밋 완료
        } finally {
            lock.unlock(); // 커밋 후 락 해제
        }
    }
}
```

---

## 규칙 3. 비즈니스 예외는 무조건 `RuntimeException` 상속 + `catch`로 삼키지 않기

- **NEVER**: Checked Exception(`IOException` 등)이 롤백될 거라고 가정하지 않는다. 롤백이 필요한 예외를 `try-catch`로 잡은 뒤 다시 던지지 않고 종료하지 않는다.
- **MUST**:
  1. 모든 커스텀 비즈니스 예외는 **`RuntimeException`을 상속**한다 (`BusinessException extends RuntimeException`).
  2. Checked Exception 가능성이 있는 메서드에는 `@Transactional(rollbackFor = Exception.class)`를 명시한다.
  3. 로깅을 위해 `try-catch`를 쓰더라도 롤백이 필요하면 **반드시 예외를 다시 던진다(`throw e;`)**.
- **어기면 터지는 문제**: Spring은 `RuntimeException`과 `Error`만 기본 롤백한다. 예외를 삼키거나 Checked Exception이 나가면 **중간까지 실행된 DB 변경이 그대로 커밋**되어 데이터가 깨진다.

```java
// ❌ 절대 금지: 예외를 삼켜서 Proxy가 정상 종료로 판단 -> 그대로 커밋됨
@Transactional
public void processOrder() {
    try {
        stockRepository.decrease(optionId, 1);
        orderRepository.save(order);
    } catch (RuntimeException e) {
        log.error("주문 실패", e); // throw 안 하면 재고 차감만 커밋될 수 있음!
    }
}

// ✅ 필수 준수: RuntimeException 계열 사용 및 재전파
@Transactional(rollbackFor = Exception.class)
public void processOrder() {
    try {
        stockRepository.decrease(optionId, 1);
        orderRepository.save(order);
    } catch (Exception e) {
        log.error("주문 실패", e);
        throw e; // 반드시 재전파해야 롤백됨
    }
}
```

---

## 규칙 4. `@Transactional` 안에서 외부 I/O(토스 PG · AI · S3 · HTTP) 호출 절대 금지

- **NEVER**: DB 트랜잭션이 열린 상태에서 외부 네트워크 호출(토스 결제 승인, Python AI 호출, S3 업로드 등)을 실행하지 않는다.
- **MUST**: **`[짧은 TX 1: 재고 차감·가주문]` → `[TX 바깥: 외부 PG 호출]` → `[짧은 TX 2: 주문 확정 / 실패 시 재고 원복]`** 패턴으로 트랜잭션을 물리적으로 분리한다.
- **어기면 터지는 문제**: 외부 API 응답을 기다리는 1~3초 동안 HikariCP DB 커넥션을 붙잡고 있게 되어, 동시 요청 수십 건만 몰려도 **DB 커넥션 풀이 고갈되어 서버 전체가 마비**된다.

```java
// ✅ 필수 준수: Facade에서 트랜잭션과 외부 PG 호출을 완전히 분리
@Component
@RequiredArgsConstructor
public class PaymentFacade {
    private final OrderTxService orderTxService;
    private final PaymentGateway paymentGateway;

    public OrderResult pay(OrderRequest req) {
        // [TX 1] 재고 차감 + PENDING_PAYMENT 주문 생성 (수 ms 내 커넥션 반납)
        Order pendingOrder = orderTxService.reserveOrder(req);

        try {
            // [TX 바깥] DB 커넥션 미점유 상태에서 외부 PG 승인 호출
            PgResponse pgRes = paymentGateway.approve(pendingOrder);

            // [TX 2] 결제 기록 + 주문 PAID 확정
            return orderTxService.confirmOrder(pendingOrder.getId(), pgRes);
        } catch (Exception e) {
            // [TX 2-보상] 결제 실패 시 차감한 재고 즉시 원복 + 주문 실패 처리
            orderTxService.cancelAndRestoreStock(pendingOrder.getId());
            throw e;
        }
    }
}
```

---

## 규칙 5. Redis Streams 발행 · WebSocket 알림은 반드시 `AFTER_COMMIT` 이후에 실행

- **NEVER**: `@Transactional` 메서드 중간에서 Redis Streams 이벤트 발행, Redis 집계 증가, WebSocket "구매자 전환" 알림을 직접 쏘지 않는다.
- **MUST**: 트랜잭션 내부에서는 `ApplicationEventPublisher`로 도메인 이벤트만 발행하고, 실제 외부 전파는 **`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`**에서 실행한다.
- **어기면 터지는 문제**: 이벤트를 먼저 보냈는데 직후 DB 커밋이 실패(롤백)되면, **DB에는 없는 주문이 알림·AI·집계로 전송되는 유령 이벤트**가 발생한다.

```java
// ✅ 필수 준수: DB 커밋이 확정된 직후에만 Redis / WebSocket 전파
@Component
@RequiredArgsConstructor
public class OrderEventListener {
    private final RedisTemplate<String, String> redisTemplate;
    private final BroadcastNotifier notifier;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPaid(OrderPaidEvent event) {
        // DB 커밋 성공이 보장된 시점에만 실행
        redisTemplate.opsForValue().increment("live:" + event.broadcastId() + ":sales");
        notifier.switchToBuyerView(event.broadcastId(), event.memberId());
    }
}
```

---

## 규칙 6. `REQUIRES_NEW` 남발 금지 + 조회는 무조건 `readOnly = true` + `OSIV` 끄기

- **NEVER**:
  - `REQUIRES_NEW`를 습관적으로 중첩 호출하지 않는다.
  - 단순 조회 메서드에 `@Transactional`만 덜렁 붙이거나, `spring.jpa.open-in-view`를 기본값(`true`)으로 방치하지 않는다.
- **MUST**:
  1. `REQUIRES_NEW`는 부모 커넥션을 쥔 채 **커넥션 2개를 동시에 점유**하므로(동시 요청 시 커넥션 풀 데드락 위험), 꼭 필요한 감사 로그 등에만 최소화하고 가능하면 **Facade 분리 또는 `AFTER_COMMIT` 이벤트**로 대체한다.
  2. 조회 전용 서비스/메서드에는 무조건 **`@Transactional(readOnly = true)`**를 붙인다 (Dirty Checking 스냅샷 생략으로 50만 상품 조회 시 메모리·CPU 절감).
  3. `application.yml`에 아래 안전장치를 프로젝트 시작부터 고정한다.

```yaml
spring:
  jpa:
    open-in-view: false # Controller/View 렌더링까지 DB 커넥션을 붙잡는 현상 원천 차단
  datasource:
    hikari:
      maximum-pool-size: 20
      connection-timeout: 3000        # 커넥션 대기 3초 초과 시 빠르게 실패
      leak-detection-threshold: 5000  # 5초 이상 커넥션을 안 놓아주면 스택트레이스 경고 출력
```

---

## PR / 커밋 전 30초 자가 점검 체크리스트

트랜잭션 코드를 작성했다면 커밋 전에 아래 6항목을 반드시 확인한다.

- [ ] `@Transactional`이 붙은 메서드가 모두 `public`이며, 같은 클래스 내부(`this.`)에서 호출하는 곳이 없는가?
- [ ] Redis 분산 락을 사용하는 코드에서 락 획득/해제가 `@Transactional` **바깥(Facade)**에 위치하는가?
- [ ] 비즈니스 예외가 `RuntimeException`을 상속하며, `try-catch`로 예외를 삼켜 롤백을 막고 있지 않은가?
- [ ] `@Transactional` 메서드 안에 토스 PG, Python AI, S3 업로드 등 **외부 네트워크 호출**이 들어있지 않은가?
- [ ] Redis Streams 발행, 실시간 집계, WebSocket 알림이 `AFTER_COMMIT` 이후에 실행되도록 분리되어 있는가?
- [ ] 조회 전용 메서드에 `@Transactional(readOnly = true)`가 붙어 있고, `open-in-view: false`가 적용되어 있는가?
