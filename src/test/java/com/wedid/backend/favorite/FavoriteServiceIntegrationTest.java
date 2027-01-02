package com.wedid.backend.favorite;

import com.wedid.backend.estimate.dto.EstimateRequest.WeddingDateType;
import com.wedid.backend.estimate.dto.HallCostEstimate;
import com.wedid.backend.estimate.service.EstimateService;
import com.wedid.backend.favorite.repository.FavoriteVendorRepository;
import com.wedid.backend.favorite.service.FavoriteService;
import com.wedid.backend.favorite.service.FavoriteVendorNotFoundException;
import com.wedid.backend.invitation.service.InvitationPlanSummaryReader;
import com.wedid.backend.invitation.service.InvitationService;
import com.wedid.backend.invitation.service.PlanReplacer;
import com.wedid.backend.plan.dto.PlanRequest;
import com.wedid.backend.plan.service.PlanEstimateRecorder;
import com.wedid.backend.plan.service.PlanMembershipService;
import com.wedid.backend.plan.service.PlanNotFoundException;
import com.wedid.backend.plan.service.PlanPolicyResolver;
import com.wedid.backend.plan.service.PlanService;
import com.wedid.backend.roadmap.service.RoadmapService;
import com.wedid.backend.sdm.repository.SdmBasePriceRepository;
import com.wedid.backend.sdm.service.SdmEstimateCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 로컬 PostgreSQL에 대해 관심 업체 저장 · 해제 · 조회를 검증한다.
 * 회원은 plan-fixture.sql, 업체는 favorite-fixture.sql(예식장 · 스튜디오 2 · 드레스 · 메이크업).
 * 짝꿍 연결 · 계획 삭제는 실제 초대 합류 · PlanMembershipService로 만든다. 각 테스트는 끝나면 롤백된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({FavoriteService.class, FavoriteVendorRepository.class,
        PlanMembershipService.class, PlanReplacer.class, InvitationService.class, InvitationPlanSummaryReader.class,
        PlanService.class, RoadmapService.class, PlanPolicyResolver.class, PlanEstimateRecorder.class,
        SdmEstimateCalculator.class, SdmBasePriceRepository.class,
        FavoriteServiceIntegrationTest.TestConfig.class})
@Sql({"/sql/draft-policy-only.sql", "/sql/plan-fixture.sql", "/sql/favorite-fixture.sql"})
class FavoriteServiceIntegrationTest {

    static final UUID GROOM = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID BRIDE = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-0000000000a3");

    static final long HALL = 990621;
    static final long STUDIO = 990622;
    static final long DRESS = 990623;
    static final long MAKEUP = 990624;
    static final long STUDIO_2 = 990625;

    static final Instant NOW = Instant.parse("2026-11-24T03:00:00Z");

    /** 저장 순서를 보려고 시각을 옮길 수 있게 한다. 테스트마다 NOW로 되돌린다. */
    static final class MutableClock extends Clock {
        private Instant instant = NOW;

        void set(Instant instant) {
            this.instant = instant;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return Clock.fixed(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        MutableClock clock() {
            return new MutableClock();
        }

        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired
    private FavoriteService favoriteService;

    @Autowired
    private PlanMembershipService planMembershipService;

    @Autowired
    private InvitationService invitationService;

    @Autowired
    private PlanService planService;

    @Autowired
    private MutableClock clock;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private EstimateService estimateService;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        when(estimateService.calculateHallCostEstimate(any())).thenReturn(Optional.of(new HallCostEstimate(
                new BigDecimal("20000000"), new BigDecimal("30000000"), "HALL_DATA", null, null, null, 12)));
    }

    // ---- 저장 · 해제 ----

    @Test
    void 저장하면_목록에_나오고_이미_저장한_업체를_다시_저장해도_한_번만_남고_처음_저장한_시각도_그대로다() {
        favoriteService.save(GROOM, STUDIO);
        assertThat(favorites(GROOM)).containsExactly(STUDIO);

        clock.set(NOW.plusSeconds(60));
        favoriteService.save(GROOM, STUDIO);

        assertThat(favorites(GROOM)).containsExactly(STUDIO);
        assertThat(rowCount(GROOM)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select created_at from user_favorite_vendors where user_id = ? and vendor_id = ?",
                OffsetDateTime.class, GROOM, STUDIO).toInstant()).isEqualTo(NOW);
    }

    @Test
    void 예식장_스튜디오_드레스_메이크업_업체를_모두_저장할_수_있다() {
        for (long vendorId : List.of(HALL, STUDIO, DRESS, MAKEUP)) {
            favoriteService.save(GROOM, vendorId);
        }

        assertThat(favorites(GROOM)).containsExactlyInAnyOrder(HALL, STUDIO, DRESS, MAKEUP);
    }

    @Test
    void 없는_업체는_404이고_아무것도_저장하지_않는다() {
        assertThatThrownBy(() -> favoriteService.save(GROOM, 999_999_999L))
                .isInstanceOf(FavoriteVendorNotFoundException.class)
                .hasMessage("업체를 찾을 수 없어요.");
        assertThatThrownBy(() -> favoriteService.save(GROOM, -1L))
                .isInstanceOf(FavoriteVendorNotFoundException.class);

        assertThat(rowCount(GROOM)).isZero();
    }

    @Test
    void 해제하면_목록에서_빠지고_저장하지_않은_업체나_없는_업체를_해제해도_오류가_없다() {
        favoriteService.save(GROOM, STUDIO);
        favoriteService.save(GROOM, DRESS);

        favoriteService.delete(GROOM, STUDIO);
        assertThat(favorites(GROOM)).containsExactly(DRESS);

        // 이미 해제한 업체 · 저장한 적 없는 업체 · 없는 업체
        favoriteService.delete(GROOM, STUDIO);
        favoriteService.delete(GROOM, MAKEUP);
        favoriteService.delete(GROOM, 999_999_999L);
        assertThat(favorites(GROOM)).containsExactly(DRESS);
    }

    // ---- 조회 ----

    @Test
    void 최근_저장한_순으로_준다() {
        saveAt(GROOM, DRESS, 0);
        saveAt(GROOM, HALL, 10);
        saveAt(GROOM, STUDIO, 20);
        saveAt(GROOM, MAKEUP, 30);

        assertThat(favorites(GROOM)).containsExactly(MAKEUP, STUDIO, HALL, DRESS);

        // 해제했다가 다시 저장하면 맨 앞으로 온다
        favoriteService.delete(GROOM, DRESS);
        saveAt(GROOM, DRESS, 40);
        assertThat(favorites(GROOM)).containsExactly(DRESS, MAKEUP, STUDIO, HALL);
    }

    @Test
    void 유형을_고르면_그_유형만_최근_저장한_순으로_준다() {
        saveAt(GROOM, STUDIO, 0);
        saveAt(GROOM, HALL, 10);
        saveAt(GROOM, STUDIO_2, 20);
        saveAt(GROOM, DRESS, 30);

        assertThat(favorites(GROOM, "STUDIO")).containsExactly(STUDIO_2, STUDIO);
        assertThat(favorites(GROOM, "WEDDING_HALL")).containsExactly(HALL);
        assertThat(favorites(GROOM, "DRESS")).containsExactly(DRESS);
        assertThat(favorites(GROOM, "MAKEUP")).isEmpty();
        assertThat(favorites(GROOM, null)).containsExactly(DRESS, STUDIO_2, HALL, STUDIO);
    }

    @Test
    void 관심_업체가_없으면_빈_목록이다() {
        assertThat(favorites(GROOM)).isEmpty();
        assertThat(favorites(GROOM, "STUDIO")).isEmpty();
    }

    @Test
    void 정해진_유형이_아니면_400이다() {
        for (String category : List.of("HALL", "studio", "SNAP", "")) {
            assertThatThrownBy(() -> favoriteService.getVendorIds(GROOM, category))
                    .as(category)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("WEDDING_HALL, STUDIO, DRESS, MAKEUP");
        }
    }

    // ---- 회원별 저장 ----

    @Test
    void 다른_회원과_짝꿍의_관심_업체는_섞이지_않는다() {
        planService.create(GROOM, request());
        flushAndClear();
        invitationService.accept(invitationService.create(GROOM).token(), BRIDE, false);
        flushAndClear();
        assertThat(planService.getMine(BRIDE).planId()).isEqualTo(planService.getMine(GROOM).planId());

        favoriteService.save(GROOM, STUDIO);
        favoriteService.save(BRIDE, DRESS);
        favoriteService.save(BRIDE, STUDIO);
        favoriteService.save(STRANGER, HALL);

        assertThat(favorites(GROOM)).containsExactly(STUDIO);
        assertThat(favorites(BRIDE)).containsExactlyInAnyOrder(DRESS, STUDIO);
        assertThat(favorites(STRANGER)).containsExactly(HALL);

        // 한 사람이 해제해도 다른 사람 것은 그대로다
        favoriteService.delete(BRIDE, STUDIO);
        assertThat(favorites(GROOM)).containsExactly(STUDIO);
        assertThat(favorites(BRIDE)).containsExactly(DRESS);
    }

    @Test
    void 계획이_없어도_저장하고_조회할_수_있다() {
        assertThatThrownBy(() -> planService.getMine(STRANGER)).isInstanceOf(PlanNotFoundException.class);

        favoriteService.save(STRANGER, MAKEUP);
        favoriteService.delete(STRANGER, HALL);

        assertThat(favorites(STRANGER)).containsExactly(MAKEUP);
    }

    @Test
    void 계획을_삭제해도_관심_업체는_남는다() {
        planService.create(GROOM, request());
        flushAndClear();
        favoriteService.save(GROOM, HALL);
        favoriteService.save(GROOM, STUDIO);

        planMembershipService.deleteMine(GROOM);
        flushAndClear();

        assertThatThrownBy(() -> planService.getMine(GROOM)).isInstanceOf(PlanNotFoundException.class);
        assertThat(favorites(GROOM)).containsExactlyInAnyOrder(HALL, STUDIO);
    }

    @Test
    void 짝꿍_연결을_해제하거나_계획을_교체하며_합류해도_관심_업체는_남는다() {
        planService.create(GROOM, request());
        planService.create(BRIDE, request());
        flushAndClear();
        favoriteService.save(GROOM, HALL);
        favoriteService.save(BRIDE, DRESS);

        // 신부가 자기 계획을 교체(REPLACED)하며 합류
        invitationService.accept(invitationService.create(GROOM).token(), BRIDE, true);
        flushAndClear();
        assertThat(favorites(BRIDE)).containsExactly(DRESS);

        planMembershipService.disconnectPartner(BRIDE);
        flushAndClear();

        assertThatThrownBy(() -> planService.getMine(BRIDE)).isInstanceOf(PlanNotFoundException.class);
        assertThat(favorites(GROOM)).containsExactly(HALL);
        assertThat(favorites(BRIDE)).containsExactly(DRESS);
    }

    private void saveAt(UUID userId, long vendorId, long secondsAfterNow) {
        clock.set(NOW.plusSeconds(secondsAfterNow));
        favoriteService.save(userId, vendorId);
    }

    private List<Long> favorites(UUID userId) {
        return favorites(userId, null);
    }

    private List<Long> favorites(UUID userId, String category) {
        return favoriteService.getVendorIds(userId, category).vendorIds();
    }

    private int rowCount(UUID userId) {
        return jdbc.queryForObject("select count(*) from user_favorite_vendors where user_id = ?", Integer.class, userId);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static PlanRequest request() {
        return new PlanRequest(
                "PLAN_TEST_REGION", "FROM_150_TO_200", WeddingDateType.EXACT,
                LocalDate.of(2027, 10, 9), null, null,
                30_000_000L, null);
    }
}
