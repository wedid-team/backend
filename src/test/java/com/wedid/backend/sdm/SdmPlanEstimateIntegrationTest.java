package com.wedid.backend.sdm;

import com.wedid.backend.estimate.dto.EstimateRequest.WeddingDateType;
import com.wedid.backend.estimate.dto.HallCostEstimate;
import com.wedid.backend.estimate.entity.EstimateRun.CalculationStatus;
import com.wedid.backend.estimate.service.EstimateService;
import com.wedid.backend.plan.dto.PlanRequest;
import com.wedid.backend.plan.dto.PlanResponse;
import com.wedid.backend.plan.service.PlanEstimateRecorder;
import com.wedid.backend.plan.service.PlanPolicyResolver;
import com.wedid.backend.plan.service.PlanService;
import com.wedid.backend.roadmap.dto.BudgetStatusResponse;
import com.wedid.backend.roadmap.dto.BudgetStatusResponse.SkipReason;
import com.wedid.backend.roadmap.dto.BudgetStatusResponse.Verdict;
import com.wedid.backend.roadmap.service.RoadmapService;
import com.wedid.backend.sdm.dto.SdmCombinationsResponse;
import com.wedid.backend.sdm.repository.SdmBasePriceRepository;
import com.wedid.backend.sdm.service.SdmEstimateCalculator;
import com.wedid.backend.sdm.service.SdmService;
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
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 최종 디자인 예산대 경계(sql/040 시드 그대로: 250만 이하 · 350만 이하 · 450만 미만 · 450만 이상)로
 * 계획의 스드메 예상 비용과 남은 예산 판정을 확인한다. 이전 정책(sql/035)으로 저장한 계획이 계속 동작하는지도 본다.
 * 예식장 예상 비용은 2,000만~3,000만 원 고정, 예산 3,000만 원. 조합 기대값은 같은 규칙을 SQL로 따로 계산했다. 각 테스트는 롤백된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlanService.class, PlanPolicyResolver.class, PlanEstimateRecorder.class, RoadmapService.class,
        SdmEstimateCalculator.class, SdmBasePriceRepository.class, SdmService.class,
        SdmPlanEstimateIntegrationTest.TestConfig.class})
@Sql({"/sql/plan-fixture.sql", "file:sql/040_update_sdm_bands_to_final_design.sql"})
class SdmPlanEstimateIntegrationTest {

    static final UUID GROOM = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    @TestConfiguration
    static class TestConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-11-24T03:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired
    private PlanService planService;

    @Autowired
    private RoadmapService roadmapService;

    @Autowired
    private SdmService sdmService;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private EstimateService estimateService;

    @BeforeEach
    void setUp() {
        when(estimateService.calculateHallCostEstimate(any())).thenReturn(Optional.of(new HallCostEstimate(
                new BigDecimal("20000000"), new BigDecimal("30000000"), "HALL_DATA", null, null, null, 12)));
    }

    @Test
    void 스드메_데이터가_없으면_예산대_경계값으로_채우고_남은_예산을_판정한다() {
        PlanResponse plan = create("STANDARD");

        assertThat(plan.sdmBand().lowerAmount()).isEqualByComparingTo("2500000");
        assertThat(plan.sdmBand().upperAmount()).isEqualByComparingTo("3500000");
        assertThat(plan.estimate().sdm().min()).isEqualByComparingTo("2500000");
        assertThat(plan.estimate().sdm().max()).isEqualByComparingTo("3500000");
        assertThat(plan.estimate().sdm().sourceType()).isEqualTo("BAND_BOUNDARY");
        assertThat(plan.estimate().total().min()).isEqualByComparingTo("22500000");
        assertThat(plan.estimate().total().max()).isEqualByComparingTo("33500000");
        assertThat(plan.estimate().calculationStatus()).isEqualTo(CalculationStatus.COMPLETE);
        flushAndClear();
        assertThat(estimatePolicyVersion(plan)).isEqualTo("2027-01-active-1");

        // GET /plans/me도 같은 값
        PlanResponse mine = planService.getMine(GROOM);
        assertThat(mine.estimate().sdm().min()).isEqualByComparingTo("2500000");
        assertThat(mine.estimate().sdm().sourceType()).isEqualTo("BAND_BOUNDARY");

        // 남은 예산 3,000만 vs 남은 예상 비용(예식장 + 스드메) 2,250만~3,350만 → 빠듯
        BudgetStatusResponse status = roadmapService.getBudgetStatus(GROOM);
        assertThat(status.remainingEstimate().min()).isEqualByComparingTo("22500000");
        assertThat(status.remainingEstimate().max()).isEqualByComparingTo("33500000");
        assertThat(status.verdict()).isEqualTo(Verdict.TIGHT);
        assertThat(status.verdictSkipReason()).isNull();
    }

    @Test
    void 상한이_없는_럭셔리를_경계값으로_대신할_때는_미정이라_판정하지_않는다() {
        PlanResponse plan = create("LUXURY");

        assertThat(plan.estimate().sdm().min()).isNull();
        assertThat(plan.estimate().sdm().max()).isNull();
        assertThat(plan.estimate().sdm().sourceType()).isEqualTo("BAND_BOUNDARY");
        assertThat(plan.estimate().sdm().pendingReason()).isEqualTo("OPEN_ENDED_TIER");
        assertThat(plan.estimate().calculationStatus()).isEqualTo(CalculationStatus.PARTIAL);
        flushAndClear();

        assertThat(roadmapService.getBudgetStatus(GROOM).verdictSkipReason()).isEqualTo(SkipReason.ESTIMATE_PENDING);
    }

    @Test
    @Sql({"/sql/plan-fixture.sql", "file:sql/040_update_sdm_bands_to_final_design.sql", "/sql/sdm-fixture.sql"})
    void 스드메_데이터가_있으면_예산대_안_조합_합계의_25_75퍼센트_지점으로_채운다() {
        PlanResponse plan = create("STANDARD");

        // sdm-fixture 조합 125개 중 250만 초과 ~ 350만 이하 16개의 하위 25% · 75% 지점
        assertThat(plan.estimate().sdm().min()).isEqualByComparingTo("3215000");
        assertThat(plan.estimate().sdm().max()).isEqualByComparingTo("3402500");
        assertThat(plan.estimate().sdm().sourceType()).isEqualTo("COMBINATION_DATA");
        assertThat(plan.steps().stream().filter(s -> s.code().equals("SDM_CONTRACT")).findFirst().orElseThrow()
                .estimated().min()).isEqualByComparingTo("3215000");
        flushAndClear();

        // 남은 예산 3,000만 vs 2,321.5만~3,340.25만 → 빠듯
        BudgetStatusResponse status = roadmapService.getBudgetStatus(GROOM);
        assertThat(status.remainingEstimate().min()).isEqualByComparingTo("23215000");
        assertThat(status.remainingEstimate().max()).isEqualByComparingTo("33402500");
        assertThat(status.verdict()).isEqualTo(Verdict.TIGHT);
    }

    @Test
    @Sql({"/sql/plan-fixture.sql", "file:sql/040_update_sdm_bands_to_final_design.sql", "/sql/sdm-fixture.sql"})
    void 예산대를_바꾸면_스드메_예상_비용과_판정이_새_예산대로_바뀐다() {
        create("STANDARD");
        flushAndClear();

        // 350만 초과 ~ 450만 미만 53개 (합계가 정확히 450만인 조합은 LUXURY라 빠진다)
        PlanResponse premium = planService.overwriteMine(GROOM, request("PREMIUM", 40_000_000L));
        assertThat(premium.estimate().sdm().min()).isEqualByComparingTo("3717500");
        assertThat(premium.estimate().sdm().max()).isEqualByComparingTo("4215000");
        flushAndClear();

        // 남은 예산 4,000만 vs 2,371.75만~3,421.5만 → 여유
        BudgetStatusResponse status = roadmapService.getBudgetStatus(GROOM);
        assertThat(status.remainingEstimate().max()).isEqualByComparingTo("34215000");
        assertThat(status.verdict()).isEqualTo(Verdict.ENOUGH);
    }

    // ---- 이전 정책(sql/035)으로 저장한 계획 ----

    @Test
    @Sql({"/sql/plan-fixture.sql", "file:sql/035_seed_active_policy_sdm_bands.sql",
            "file:sql/040_update_sdm_bands_to_final_design.sql", "/sql/sdm-fixture.sql"})
    void 이전_정책으로_저장한_계획도_조회_조건_수정_조합_조회가_된다() {
        // 040을 적용하기 전: 2026-11-active-1(360 · 420 · 530만)로 계획을 저장한다
        activate("2026-11-active-1");
        PlanResponse saved = create("STANDARD");
        assertThat(saved.sdmBand().lowerAmount()).isEqualByComparingTo("3600000");
        assertThat(saved.sdmBand().upperAmount()).isEqualByComparingTo("4200000");
        // sdm-fixture 조합 중 [360만, 420만) 33개의 하위 25% · 75% 지점
        assertThat(saved.estimate().sdm().min()).isEqualByComparingTo("3750000");
        assertThat(saved.estimate().sdm().max()).isEqualByComparingTo("4027500");
        flushAndClear();
        assertThat(estimatePolicyVersion(saved)).isEqualTo("2026-11-active-1");

        // 040 적용 후 (ACTIVE가 2027-01-active-1로 바뀐 상태)
        activate("2027-01-active-1");

        // 조회: 저장 당시 예산대 · 예상 비용을 그대로 보여 준다
        PlanResponse mine = planService.getMine(GROOM);
        assertThat(mine.planId()).isEqualTo(saved.planId());
        assertThat(mine.sdmBand().code()).isEqualTo("STANDARD");
        assertThat(mine.sdmBand().lowerAmount()).isEqualByComparingTo("3600000");
        assertThat(mine.sdmBand().upperAmount()).isEqualByComparingTo("4200000");
        assertThat(mine.estimate().estimateId()).isEqualTo(saved.estimate().estimateId());
        assertThat(mine.estimate().sdm().min()).isEqualByComparingTo("3750000");
        assertThat(mine.estimate().sdm().max()).isEqualByComparingTo("4027500");
        // 남은 예산 판정도 저장된 예상 비용으로 된다 (3,000만 vs 2,375만~3,402.75만 → 빠듯)
        BudgetStatusResponse status = roadmapService.getBudgetStatus(GROOM);
        assertThat(status.remainingEstimate().min()).isEqualByComparingTo("23750000");
        assertThat(status.verdict()).isEqualTo(Verdict.TIGHT);

        // 조합 조회: 계획의 예산대 코드(STANDARD)로 새 정책의 250만 초과 ~ 350만 이하 조합을 준다
        SdmCombinationsResponse combinations = sdmService.getCombinations(GROOM, null);
        assertThat(combinations.basis().policyVersion()).isEqualTo("2027-01-active-1");
        assertThat(combinations.tier().code()).isEqualTo("STANDARD");
        assertThat(combinations.tier().lowerAmount()).isEqualByComparingTo("2500000");
        assertThat(combinations.tier().lowerInclusive()).isFalse();
        assertThat(combinations.tier().upperAmount()).isEqualByComparingTo("3500000");
        assertThat(combinations.tier().upperInclusive()).isTrue();
        assertThat(combinations.basis().combinationCountInTier()).isEqualTo(16);
        assertThat(combinations.combinations()).extracting(c -> c.totalBasePrice().longValueExact())
                .containsExactly(3_215_000L, 3_395_000L);

        // 조건 수정(예산대 생략 = 기존 코드 유지): 새 정책의 같은 코드 예산대로 다시 계산한다
        PlanResponse updated = planService.overwriteMine(GROOM, request(null, 30_000_000L));
        assertThat(updated.sdmBand().code()).isEqualTo("STANDARD");
        assertThat(updated.sdmBand().lowerAmount()).isEqualByComparingTo("2500000");
        assertThat(updated.sdmBand().upperAmount()).isEqualByComparingTo("3500000");
        assertThat(updated.estimate().estimateId()).isNotEqualTo(saved.estimate().estimateId());
        assertThat(updated.estimate().sdm().min()).isEqualByComparingTo("3215000");
        assertThat(updated.estimate().sdm().max()).isEqualByComparingTo("3402500");
        flushAndClear();
        assertThat(estimatePolicyVersion(updated)).isEqualTo("2027-01-active-1");
        assertThat(planService.getMine(GROOM).sdmBand().upperAmount()).isEqualByComparingTo("3500000");
    }

    @Test
    @Sql({"/sql/plan-fixture.sql", "file:sql/035_seed_active_policy_sdm_bands.sql",
            "file:sql/040_update_sdm_bands_to_final_design.sql", "/sql/sdm-fixture.sql"})
    void 이전_정책으로_저장한_계획의_예산대를_바꾸면_새_정책_예산대로_계산한다() {
        activate("2026-11-active-1");
        create("STANDARD");
        flushAndClear();
        activate("2027-01-active-1");

        PlanResponse luxury = planService.overwriteMine(GROOM, request("LUXURY", 30_000_000L));

        assertThat(luxury.sdmBand().code()).isEqualTo("LUXURY");
        assertThat(luxury.sdmBand().lowerAmount()).isEqualByComparingTo("4500000");
        assertThat(luxury.sdmBand().upperAmount()).isNull();
        // 450만 이상 56개(합계가 정확히 450만인 조합 포함)의 하위 25% · 75% 지점
        assertThat(luxury.estimate().sdm().min()).isEqualByComparingTo("4810000");
        assertThat(luxury.estimate().sdm().max()).isEqualByComparingTo("5960000");
        flushAndClear();
        assertThat(estimatePolicyVersion(luxury)).isEqualTo("2027-01-active-1");
    }

    /** 정책 하나만 ACTIVE로 둔다(040 적용 전후 상태를 만든다). ACTIVE는 하나만 가능하므로 먼저 모두 물린다. */
    private void activate(String version) {
        flushAndClear();
        jdbc.update("update calculation_policies set status = 'RETIRED' where status = 'ACTIVE'");
        assertThat(jdbc.update("update calculation_policies set status = 'ACTIVE' where version = ?", version)).isEqualTo(1);
    }

    private String estimatePolicyVersion(PlanResponse plan) {
        return jdbc.queryForObject(
                "select p.version from estimate_runs e join calculation_policies p on p.id = e.policy_id where e.id = ?",
                String.class, plan.estimate().estimateId());
    }

    private PlanResponse create(String bandCode) {
        return planService.create(GROOM, request(bandCode, 30_000_000L));
    }

    private static PlanRequest request(String bandCode, Long budget) {
        return new PlanRequest("PLAN_TEST_REGION", "FROM_150_TO_200", WeddingDateType.EXACT,
                LocalDate.of(2027, 10, 9), null, null, budget, bandCode);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
