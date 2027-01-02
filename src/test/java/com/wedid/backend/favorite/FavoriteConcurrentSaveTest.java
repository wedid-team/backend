package com.wedid.backend.favorite;

import com.wedid.backend.favorite.repository.FavoriteVendorRepository;
import com.wedid.backend.favorite.service.FavoriteService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 같은 업체를 동시에 두 번 저장해도(하트를 빠르게 두 번 누름) 오류 없이 한 행만 남는지 확인한다.
 * 첫 요청이 행을 넣고 커밋하기 전에 두 번째 요청이 같은 기본 키를 넣으려다 기다리게 만든 뒤, 첫 요청을 커밋한다.
 * ON CONFLICT DO NOTHING이 없으면 두 번째 요청이 기본 키 중복 오류로 끝난다.
 *
 * <p>트랜잭션이 실제로 커밋돼야 하므로 테스트 트랜잭션(롤백)을 쓰지 않고, 데이터를 직접 넣고 지운다
 * (InvitationConcurrentAcceptTest와 같은 방식).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({FavoriteService.class, FavoriteVendorRepository.class, FavoriteConcurrentSaveTest.TestConfig.class})
class FavoriteConcurrentSaveTest {

    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final long SOURCE_FILE_ID = 990651;
    private static final long SOURCE_ROW_ID = 990652;
    private static final long VENDOR_ID = 990653;

    @TestConfiguration
    static class TestConfig {
        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    @Autowired
    private FavoriteService favoriteService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        cleanUp();
        jdbc.update("insert into users (id, display_name) values (?, '관심 업체 동시 저장')", USER);
        jdbc.update("insert into source_files (id, dataset, original_filename, sha256) overriding system value "
                + "values (?, 'favorite_concurrency_test', 'favorite_concurrency_test.xlsx', repeat('e', 64))", SOURCE_FILE_ID);
        jdbc.update("insert into source_rows (id, source_file_id, sheet_name, excel_row_number, cells, parse_status) "
                + "overriding system value values (?, ?, '관심 업체 동시 저장', 1, '[\"FAV-CONCURRENCY-H01\"]'::jsonb, 'READY')",
                SOURCE_ROW_ID, SOURCE_FILE_ID);
        jdbc.update("insert into vendors (id, source_dataset, source_vendor_id, source_row_id, name, category) "
                + "overriding system value values (?, 'wedding_venues', 'FAV-CONCURRENCY-H01', ?, '동시 저장 웨딩홀', 'WEDDING_HALL')",
                VENDOR_ID, SOURCE_ROW_ID);
        executor = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
        cleanUp();
    }

    @Test
    void 같은_업체를_동시에_두_번_저장해도_오류_없이_한_번만_남는다() throws Exception {
        CountDownLatch firstSaved = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // 1. 첫 요청: 행을 넣고 커밋하지 않고 멈춘다
        Future<?> first = executor.submit(() -> transaction.executeWithoutResult(status -> {
            favoriteService.save(USER, VENDOR_ID);
            firstSaved.countDown();
            await(releaseFirst);
        }));
        assertThat(firstSaved.await(10, TimeUnit.SECONDS)).isTrue();

        // 2. 두 번째 요청(다른 트랜잭션): 같은 기본 키를 넣으려다 첫 요청이 끝나기를 기다린다
        Future<?> second = executor.submit(() -> favoriteService.save(USER, VENDOR_ID));
        waitUntilInsertWaits(second);

        // 3. 첫 요청이 커밋되면 두 번째 요청은 오류 없이 아무것도 하지 않고 끝난다
        releaseFirst.countDown();
        first.get(10, TimeUnit.SECONDS);
        second.get(10, TimeUnit.SECONDS);

        assertThat(jdbc.queryForObject("select count(*) from user_favorite_vendors where user_id = ?", Integer.class, USER))
                .isEqualTo(1);
        assertThat(favoriteService.getVendorIds(USER, null).vendorIds()).containsExactly(VENDOR_ID);
    }

    /**
     * 두 번째 요청의 INSERT가 잠금 대기에 들어갈 때까지 기다린다.
     * pg_stat_activity는 한 트랜잭션 안에서 처음 읽은 값으로 고정되므로 트랜잭션 밖(이 테스트 스레드)에서 읽는다.
     */
    private void waitUntilInsertWaits(Future<?> request) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (request.isDone()) {
                throw new AssertionError("두 번째 요청이 첫 요청을 기다리지 않고 끝났습니다.");
            }
            Integer waiting = jdbc.queryForObject(
                    "select count(*) from pg_stat_activity "
                            + "where datname = current_database() and wait_event_type = 'Lock' "
                            + "and query ilike '%insert into public.user_favorite_vendors%'",
                    Integer.class);
            if (waiting != null && waiting >= 1) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("두 번째 요청이 잠금 대기에 들어가지 않았습니다.");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("대기 시간 초과");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** 테스트 회원 · 업체와 관심 업체 행을 지운다(FK 순서대로). */
    private void cleanUp() {
        jdbc.update("delete from user_favorite_vendors where user_id = ? or vendor_id = ?", USER, VENDOR_ID);
        jdbc.update("delete from vendors where id = ?", VENDOR_ID);
        jdbc.update("delete from source_rows where id = ?", SOURCE_ROW_ID);
        jdbc.update("delete from source_files where id = ?", SOURCE_FILE_ID);
        jdbc.update("delete from users where id = ?", USER);
    }
}
