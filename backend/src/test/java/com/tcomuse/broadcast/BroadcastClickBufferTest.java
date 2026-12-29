package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.tcomuse.broadcast.BroadcastClickStore.Row;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.error.GlobalExceptionHandler;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(OutputCaptureExtension.class)
class BroadcastClickBufferTest {

    /** 이 방송에 없는 상품. 실제 DB는 외래 키로 거부한다. */
    private static final long STRANGE = 999;

    private final List<Row> saved = new ArrayList<>();
    private int calls;
    private boolean databaseDown;
    private Runnable whileSaving = () -> {};
    private BroadcastClickBuffer buffer;

    @BeforeEach
    void start() {
        BroadcastClickStore store = mock(BroadcastClickStore.class);
        doAnswer(
                        call -> {
                            List<Row> rows = call.getArgument(0);
                            calls++;
                            whileSaving.run();
                            if (databaseDown) {
                                throw new DataAccessResourceFailureException("DB가 답하지 않음");
                            }
                            if (rows.stream().anyMatch(row -> row.productId() == STRANGE)) {
                                throw new DataIntegrityViolationException("없는 상품");
                            }
                            saved.addAll(rows);
                            return null;
                        })
                .when(store)
                .addAll(anyList());
        buffer = new BroadcastClickBuffer(store);
    }

    @Test
    @DisplayName("T-278-8 DB가 잠깐 멈춰도 모은 누름을 버리지 않고 다음 차례에 저장한다")
    void retriesAfterFailure() {
        List<Row> rows = add(2_500);

        databaseDown = true;
        buffer.save();
        assertThat(saved).isEmpty();

        databaseDown = false;
        buffer.save();
        assertThat(saved).containsExactlyElementsOf(rows);

        buffer.save();
        assertThat(saved).hasSize(2_500);
    }

    @Test
    @DisplayName("T-278-8 서버를 끌 때 남은 누름을 저장한다")
    void savesRestOnShutdown() {
        List<Row> rows = add(3);
        databaseDown = true;
        buffer.save();
        databaseDown = false;
        rows.addAll(add(2));

        buffer.saveRest();

        assertThat(saved).containsExactlyElementsOf(rows);
    }

    @Test
    @DisplayName("T-278-8 한도까지 찼으면 DB를 건드리지 않고 거절한다")
    void refusesWhenFull() {
        List<Row> rows = add(BroadcastClickBuffer.LIMIT);

        assertThatThrownBy(() -> buffer.add(row(1)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.CLICK_UNAVAILABLE));
        assertThat(calls).isZero();

        buffer.save();
        assertThat(saved).containsExactlyElementsOf(rows);
        buffer.add(row(1));
    }

    @Test
    @DisplayName("T-278-8 거절할 때마다 로그를 남기지 않고 수를 모아 한 줄만 남긴다")
    void logsRefusedOnce(CapturedOutput output) {
        add(BroadcastClickBuffer.LIMIT);
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> buffer.add(row(1)))
                    .isInstanceOfSatisfying(
                            BusinessException.class, handler::handleBusinessException);
            assertThatThrownBy(buffer::requireRoom)
                    .isInstanceOfSatisfying(
                            BusinessException.class, handler::handleBusinessException);
        }

        buffer.save();
        buffer.save();

        assertThat(output).doesNotContain("CLICK_UNAVAILABLE");
        assertThat(output).containsOnlyOnce("거절한 누름 6개");
        assertThat(output).containsOnlyOnce("거절한 누름");
    }

    @Test
    @DisplayName("T-278-8 저장에 실패하는 사이 자리가 다 차도, 받은 누름을 버리지 않는다")
    void keepsFailedBatchWhenFull() {
        List<Row> rows = add(BroadcastClickBuffer.LIMIT);
        databaseDown = true;
        whileSaving = () -> rows.addAll(add(BroadcastClickBuffer.BATCH));
        buffer.save();

        databaseDown = false;
        whileSaving = () -> {};
        buffer.save();

        assertThat(saved).containsExactlyElementsOf(rows);
    }

    @Test
    @DisplayName("T-278-9 저장하는 동안 온 누름은 다음 차례에 모아 저장한다")
    void leavesNewcomersToNextTurn() {
        List<Row> rows = add(1_500);
        List<Row> newcomers = new ArrayList<>();
        // 잘못되면 끝없이 돌므로 백 번에서 멈춘다.
        whileSaving =
                () -> {
                    if (calls < 100) {
                        newcomers.addAll(add(1));
                    }
                };

        buffer.save();
        assertThat(calls).isEqualTo(2);
        assertThat(newcomers).hasSize(2);
        assertThat(saved).containsExactlyElementsOf(rows);

        whileSaving = () -> {};
        buffer.save();
        assertThat(calls).isEqualTo(3);
        rows.addAll(newcomers);
        assertThat(saved).containsExactlyElementsOf(rows);
    }

    @Test
    @DisplayName("T-278-10 저장할 수 없는 누름이 섞여도 그것만 버리고 나머지를 저장한다")
    void dropsOnlyStrangeRow() {
        List<Row> rows = add(700);
        buffer.add(row(STRANGE));
        rows.addAll(add(800));

        buffer.save();
        assertThat(saved).containsExactlyElementsOf(rows);

        int before = calls;
        buffer.save();
        assertThat(calls).isEqualTo(before);
    }

    private List<Row> add(int count) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            rows.add(row(1));
        }
        rows.forEach(buffer::add);
        return rows;
    }

    private static Row row(long productId) {
        return new Row(
                UUID.randomUUID(),
                1,
                productId,
                "PRODUCT_CLICKED",
                UUID.randomUUID(),
                Instant.now(),
                0);
    }
}
