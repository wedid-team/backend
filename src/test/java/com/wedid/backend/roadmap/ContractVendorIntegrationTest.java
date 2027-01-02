package com.wedid.backend.roadmap;

import com.wedid.backend.estimate.dto.EstimateRequest.WeddingDateType;
import com.wedid.backend.estimate.dto.HallCostEstimate;
import com.wedid.backend.estimate.service.EstimateService;
import com.wedid.backend.plan.dto.PlanRequest;
import com.wedid.backend.plan.dto.PlanResponse;
import com.wedid.backend.plan.service.PlanEstimateRecorder;
import com.wedid.backend.plan.service.PlanNotFoundException;
import com.wedid.backend.plan.service.PlanPolicyResolver;
import com.wedid.backend.plan.service.PlanService;
import com.wedid.backend.roadmap.dto.ContractAmountRequest;
import com.wedid.backend.roadmap.dto.ContractVendorRequest;
import com.wedid.backend.roadmap.dto.ContractVendorResponse;
import com.wedid.backend.roadmap.dto.ContractVendorSaveResponse;
import com.wedid.backend.roadmap.dto.RoadmapResponse;
import com.wedid.backend.roadmap.service.RoadmapItemNotFoundException;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 로컬 PostgreSQL(docker compose)에 대해 계약 업체 저장 · 삭제와 실제 계약 금액 자동 합계를 검증한다(sql/041).
 * 우리 DB 업체는 contract-vendor-fixture.sql의 테스트 업체만 쓴다. 각 테스트는 끝나면 롤백된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({RoadmapService.class, PlanService.class, PlanPolicyResolver.class, PlanEstimateRecorder.class,
        SdmEstimateCalculator.class, SdmBasePriceRepository.class,
        ContractVendorIntegrationTest.TestConfig.class})
@Sql({"/sql/draft-policy-only.sql", "/sql/plan-fixture.sql", "/sql/contract-vendor-fixture.sql"})
class ContractVendorIntegrationTest {

    static final UUID GROOM = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID BRIDE = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-0000000000a3");

    static final long HALL_VENDOR = 991101L;
    static final long STUDIO_VENDOR = 991102L;
    static final long DRESS_VENDOR = 991103L;
    static final long MAKEUP_VENDOR = 991104L;

    static final Instant NOW = Instant.parse("2026-11-24T03:00:00Z");

    /** 같은 내용으로 다시 저장할 때 수정 기록이 그대로인지 보려고 시각을 옮길 수 있게 한다. 테스트마다 NOW로 되돌린다. */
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
    private RoadmapService roadmapService;

    @Autowired
    private PlanService planService;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @MockitoBean
    private EstimateService estimateService;

    private PlanResponse plan;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        when(estimateService.calculateHallCostEstimate(any())).thenReturn(Optional.of(new HallCostEstimate(
                new BigDecimal("20000000"), new BigDecimal("30000000"), "HALL_DATA", null, null, null, 12)));
        plan = planService.create(GROOM, request());
        flushAndClear();
    }

    // ---- 저장 ----

    @Test
    void 우리_DB_업체를_고르면_DB_이름을_저장하고_보낸_이름은_쓰지_않는다() {
        UUID venue = stepOf("VENUE_CONTRACT");

        ContractVendorSaveResponse saved = roadmapService.saveContractVendor(GROOM, venue, "VENUE",
                new ContractVendorRequest(HALL_VENDOR, "보낸 이름", 25_000_000L, "https://example.com/hall"));
        flushAndClear();

        assertThat(saved.stepId()).isEqualTo(venue);
        assertThat(saved.contractVendor()).isEqualTo(new ContractVendorResponse(
                "VENUE", HALL_VENDOR, "테스트 웨딩홀", BigDecimal.valueOf(25_000_000L), "https://example.com/hall"));
        assertThat(vendorRow(venue, "VENUE"))
                .containsEntry("vendor_id", HALL_VENDOR)
                .containsEntry("name", "테스트 웨딩홀")
                .containsEntry("link", "https://example.com/hall")
                .containsEntry("updated_by", GROOM);
        assertThat((BigDecimal) vendorRow(venue, "VENUE").get("amount")).isEqualByComparingTo("25000000");
        assertThat(((java.sql.Timestamp) vendorRow(venue, "VENUE").get("updated_at")).toInstant()).isEqualTo(NOW);
    }

    @Test
    void 직접_입력한_업체는_vendorId_없이_앞뒤_공백을_뺀_이름과_링크를_저장한다() {
        UUID sdm = stepOf("SDM_CONTRACT");

        ContractVendorSaveResponse saved = roadmapService.saveContractVendor(GROOM, sdm, "STUDIO",
                new ContractVendorRequest(null, "  하늘 스튜디오  ", null, "  https://example.com/studio  "));
        flushAndClear();

        assertThat(saved.contractVendor()).isEqualTo(new ContractVendorResponse(
                "STUDIO", null, "하늘 스튜디오", null, "https://example.com/studio"));
        assertThat(vendorRow(sdm, "STUDIO"))
                .containsEntry("vendor_id", null)
                .containsEntry("name", "하늘 스튜디오")
                .containsEntry("amount", null);

        // 빈 링크는 생략과 같다
        roadmapService.saveContractVendor(GROOM, sdm, "DRESS", new ContractVendorRequest(null, "드레스", null, ""));
        flushAndClear();
        assertThat(vendorRow(sdm, "DRESS")).containsEntry("link", null);
    }

    @Test
    void 스드메_칸마다_같은_유형의_우리_DB_업체를_저장한다() {
        UUID sdm = stepOf("SDM_CONTRACT");

        roadmapService.saveContractVendor(GROOM, sdm, "STUDIO", new ContractVendorRequest(STUDIO_VENDOR, null, null, null));
        roadmapService.saveContractVendor(GROOM, sdm, "DRESS", new ContractVendorRequest(DRESS_VENDOR, null, null, null));
        roadmapService.saveContractVendor(GROOM, sdm, "MAKEUP", new ContractVendorRequest(MAKEUP_VENDOR, null, null, null));
        flushAndClear();

        assertThat(contractVendors(GROOM, "SDM_CONTRACT")).extracting(ContractVendorResponse::name)
                .containsExactly("테스트 스튜디오", "테스트 드레스", "테스트 메이크업");
    }

    @Test
    void 없는_업체이거나_칸과_유형이_다른_업체면_400이고_저장하지_않는다() {
        UUID venue = stepOf("VENUE_CONTRACT");
        UUID sdm = stepOf("SDM_CONTRACT");

        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, venue, "VENUE",
                new ContractVendorRequest(999_999_999L, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("선택한 업체를 찾을 수 없어요.");
        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, venue, "VENUE",
                new ContractVendorRequest(STUDIO_VENDOR, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("선택한 업체는 VENUE 업체가 아니에요.");
        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, sdm, "STUDIO",
                new ContractVendorRequest(DRESS_VENDOR, null, 3_000_000L, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("선택한 업체는 STUDIO 업체가 아니에요.");
        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, sdm, "MAKEUP",
                new ContractVendorRequest(HALL_VENDOR, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("선택한 업체는 MAKEUP 업체가 아니에요.");
        flushAndClear();

        assertThat(contractVendorCount()).isZero();
        assertThat(stepRow(sdm).get("actual_amount")).isNull();
    }

    @Test
    void 예식장_단계는_VENUE만_스드메_단계는_STUDIO_DRESS_MAKEUP만_받고_다른_단계는_400이다() {
        UUID venue = stepOf("VENUE_CONTRACT");
        UUID sdm = stepOf("SDM_CONTRACT");
        UUID agreement = stepOf("BUDGET_AGREEMENT");
        ContractVendorRequest request = new ContractVendorRequest(null, "업체", 1_000_000L, null);
        String mismatch = "예식장 단계에는 VENUE, 스드메 단계에는 STUDIO · DRESS · MAKEUP 업체만 저장할 수 있어요.";

        for (String slot : List.of("STUDIO", "DRESS", "MAKEUP")) {
            assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, venue, slot, request))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(mismatch);
        }
        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, sdm, "VENUE", request))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(mismatch);
        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, agreement, "VENUE", request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("계약 업체는 예식장 · 스드메 단계에만 저장할 수 있어요.");
        for (String slot : List.of("SNAP", "studio", "")) {
            assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, sdm, slot, request))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("계약 업체 유형은 VENUE, STUDIO, DRESS, MAKEUP 중 하나여야 해요: " + slot);
        }
        // 삭제도 같은 칸 규칙을 쓴다
        assertThatThrownBy(() -> roadmapService.deleteContractVendor(GROOM, sdm, "VENUE"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(mismatch);
        assertThatThrownBy(() -> roadmapService.deleteContractVendor(GROOM, agreement, "VENUE"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("계약 업체는 예식장 · 스드메 단계에만 저장할 수 있어요.");
        flushAndClear();

        assertThat(contractVendorCount()).isZero();
        assertThat(stepRow(venue).get("actual_amount")).isNull();
    }

    @Test
    void 내_계획의_단계가_아니면_404고_계획이_없으면_404다() {
        PlanResponse strangerPlan = planService.create(STRANGER, request());
        UUID strangerVenue = strangerPlan.steps().stream()
                .filter(s -> s.code().equals("VENUE_CONTRACT")).findFirst().orElseThrow().stepId();
        flushAndClear();
        ContractVendorRequest request = new ContractVendorRequest(null, "업체", null, null);

        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, strangerVenue, "VENUE", request))
                .isInstanceOf(RoadmapItemNotFoundException.class)
                .hasMessage("로드맵 단계를 찾을 수 없어요.");
        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, UUID.randomUUID(), "VENUE", request))
                .isInstanceOf(RoadmapItemNotFoundException.class);
        assertThatThrownBy(() -> roadmapService.deleteContractVendor(GROOM, strangerVenue, "VENUE"))
                .isInstanceOf(RoadmapItemNotFoundException.class)
                .hasMessage("로드맵 단계를 찾을 수 없어요.");
        assertThatThrownBy(() -> roadmapService.saveContractVendor(BRIDE, stepOf("VENUE_CONTRACT"), "VENUE", request))
                .isInstanceOf(PlanNotFoundException.class);
    }

    @Test
    void 한_단계에_칸마다_하나만_두고_다시_저장하면_보내지_않은_금액_링크까지_덮어쓴다() {
        UUID sdm = stepOf("SDM_CONTRACT");
        roadmapService.saveContractVendor(GROOM, sdm, "STUDIO",
                new ContractVendorRequest(STUDIO_VENDOR, null, 3_000_000L, "https://example.com/a"));
        flushAndClear();

        ContractVendorSaveResponse saved = roadmapService.saveContractVendor(GROOM, sdm, "STUDIO",
                new ContractVendorRequest(null, "바꾼 스튜디오", null, null));
        flushAndClear();

        assertThat(saved.contractVendor())
                .isEqualTo(new ContractVendorResponse("STUDIO", null, "바꾼 스튜디오", null, null));
        assertThat(jdbc.queryForObject("select count(*) from plan_contract_vendors where plan_step_id = ?",
                Integer.class, sdm)).isEqualTo(1);
        assertThat(vendorRow(sdm, "STUDIO")).containsEntry("vendor_id", null).containsEntry("link", null);
    }

    @Test
    void 짝꿍도_계약_업체를_저장하고_지울_수_있고_마지막_수정자가_남는다() {
        joinBride();
        UUID sdm = stepOf("SDM_CONTRACT");
        roadmapService.saveContractVendor(GROOM, sdm, "STUDIO", new ContractVendorRequest(null, "스튜디오", 3_000_000L, null));
        flushAndClear();

        clock.set(NOW.plusSeconds(60));
        roadmapService.saveContractVendor(BRIDE, sdm, "STUDIO", new ContractVendorRequest(null, "스튜디오", 3_500_000L, null));
        roadmapService.saveContractVendor(BRIDE, sdm, "DRESS", new ContractVendorRequest(null, "드레스", null, null));
        flushAndClear();

        assertThat(vendorRow(sdm, "STUDIO")).containsEntry("updated_by", BRIDE);
        assertThat(stepRow(sdm)).containsEntry("updated_by", BRIDE);
        assertThat(contractVendors(GROOM, "SDM_CONTRACT")).extracting(ContractVendorResponse::slot)
                .containsExactly("STUDIO", "DRESS");

        roadmapService.deleteContractVendor(BRIDE, sdm, "DRESS");
        flushAndClear();
        assertThat(contractVendors(GROOM, "SDM_CONTRACT")).extracting(ContractVendorResponse::slot)
                .containsExactly("STUDIO");
    }

    @Test
    void 같은_내용으로_다시_저장하면_수정_기록을_바꾸지_않는다() {
        joinBride();
        UUID sdm = stepOf("SDM_CONTRACT");
        roadmapService.saveContractVendor(GROOM, sdm, "STUDIO",
                new ContractVendorRequest(STUDIO_VENDOR, null, 3_000_000L, "https://example.com"));
        flushAndClear();

        clock.set(NOW.plusSeconds(60));
        roadmapService.saveContractVendor(BRIDE, sdm, "STUDIO",
                new ContractVendorRequest(STUDIO_VENDOR, "무시되는 이름", 3_000_000L, " https://example.com "));
        flushAndClear();

        assertThat(vendorRow(sdm, "STUDIO")).containsEntry("updated_by", GROOM);
        assertThat(((java.sql.Timestamp) vendorRow(sdm, "STUDIO").get("updated_at")).toInstant()).isEqualTo(NOW);
        assertThat(stepRow(sdm)).containsEntry("updated_by", GROOM);
    }

    // ---- 삭제 ----

    @Test
    void 비어_있는_칸을_지우면_404다() {
        UUID sdm = stepOf("SDM_CONTRACT");
        roadmapService.saveContractVendor(GROOM, sdm, "STUDIO", new ContractVendorRequest(null, "스튜디오", null, null));
        flushAndClear();

        assertThatThrownBy(() -> roadmapService.deleteContractVendor(GROOM, sdm, "DRESS"))
                .isInstanceOf(RoadmapItemNotFoundException.class)
                .hasMessage("저장된 계약 업체가 없어요.");
        assertThatThrownBy(() -> roadmapService.deleteContractVendor(GROOM, stepOf("VENUE_CONTRACT"), "VENUE"))
                .isInstanceOf(RoadmapItemNotFoundException.class)
                .hasMessage("저장된 계약 업체가 없어요.");

        roadmapService.deleteContractVendor(GROOM, sdm, "STUDIO");
        flushAndClear();
        assertThat(contractVendorCount()).isZero();
        assertThatThrownBy(() -> roadmapService.deleteContractVendor(GROOM, sdm, "STUDIO"))
                .isInstanceOf(RoadmapItemNotFoundException.class);
    }

    // ---- 실제 계약 금액 자동 합계 ----

    @Test
    void 업체_금액을_저장하면_금액이_있는_업체만_더해_실제_계약_금액에_넣는다() {
        UUID sdm = stepOf("SDM_CONTRACT");

        assertThat(save(sdm, "STUDIO", 3_000_000L).actualAmount()).isEqualByComparingTo("3000000");
        assertThat(save(sdm, "DRESS", null).actualAmount()).isEqualByComparingTo("3000000");
        assertThat(save(sdm, "MAKEUP", 1_500_000L).actualAmount()).isEqualByComparingTo("4500000");
        flushAndClear();

        assertThat((BigDecimal) stepRow(sdm).get("actual_amount")).isEqualByComparingTo("4500000");
        assertThat(roadmapStep(GROOM, "SDM_CONTRACT").actualAmount()).isEqualByComparingTo("4500000");
        // 예식장 단계는 따로 계산한다
        assertThat(stepRow(stepOf("VENUE_CONTRACT")).get("actual_amount")).isNull();
    }

    @Test
    void 업체를_지우면_남은_업체_금액_합계로_다시_맞추고_금액이_없어지면_완료_전_단계는_비운다() {
        UUID sdm = stepOf("SDM_CONTRACT");
        save(sdm, "STUDIO", 3_000_000L);
        save(sdm, "MAKEUP", 1_500_000L);
        save(sdm, "DRESS", null);
        flushAndClear();

        roadmapService.deleteContractVendor(GROOM, sdm, "MAKEUP");
        flushAndClear();
        assertThat((BigDecimal) stepRow(sdm).get("actual_amount")).isEqualByComparingTo("3000000");

        roadmapService.deleteContractVendor(GROOM, sdm, "STUDIO");
        flushAndClear();
        // 금액 없는 업체(DRESS)만 남았다
        assertThat(stepRow(sdm).get("actual_amount")).isNull();
    }

    @Test
    void 금액을_지워_금액이_있는_업체가_없어지면_완료_전_단계는_비운다() {
        UUID venue = stepOf("VENUE_CONTRACT");
        save(venue, "VENUE", 25_000_000L);
        flushAndClear();

        ContractVendorSaveResponse cleared = save(venue, "VENUE", null);
        flushAndClear();

        assertThat(cleared.actualAmount()).isNull();
        assertThat(stepRow(venue).get("actual_amount")).isNull();
    }

    @Test
    void 완료한_단계는_금액이_있는_업체가_없어져도_기존_금액을_유지한다() {
        UUID venue = stepOf("VENUE_CONTRACT");
        save(venue, "VENUE", 25_000_000L);
        roadmapService.updateStepCompletion(GROOM, venue, true);
        flushAndClear();

        ContractVendorSaveResponse cleared = save(venue, "VENUE", null);
        flushAndClear();
        assertThat(cleared.actualAmount()).isEqualByComparingTo("25000000");

        roadmapService.deleteContractVendor(GROOM, venue, "VENUE");
        flushAndClear();
        assertThat((BigDecimal) stepRow(venue).get("actual_amount")).isEqualByComparingTo("25000000");
        assertThat(roadmapStep(GROOM, "VENUE_CONTRACT").completed()).isTrue();

        // 완료한 단계도 업체 금액을 다시 넣으면 합계로 바꾼다(R-04)
        assertThat(save(venue, "VENUE", 23_000_000L).actualAmount()).isEqualByComparingTo("23000000");
    }

    @Test
    void 합계가_9자리_만_원_한도를_넘으면_400이고_업체도_실제_계약_금액도_저장하지_않는다() {
        UUID sdm = stepOf("SDM_CONTRACT");
        long nearMax = ContractAmountRequest.AMOUNT_MAX - 10_000L;
        save(sdm, "STUDIO", nearMax);
        save(sdm, "DRESS", 10_000L);
        flushAndClear();
        assertThat((BigDecimal) stepRow(sdm).get("actual_amount")).isEqualByComparingTo(String.valueOf(ContractAmountRequest.AMOUNT_MAX));

        String message = "업체 금액 합계가 999,999,999만 원을 넘어 저장할 수 없어요.";
        // 새 업체 추가
        assertThatThrownBy(() -> save(sdm, "MAKEUP", 10_000L))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
        // 기존 업체 금액 수정
        assertThatThrownBy(() -> roadmapService.saveContractVendor(GROOM, sdm, "DRESS",
                new ContractVendorRequest(null, "바꾼 이름", 20_000L, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
        flushAndClear();

        assertThat(jdbc.queryForList("select slot from plan_contract_vendors where plan_step_id = ? order by slot",
                String.class, sdm)).containsExactly("DRESS", "STUDIO");
        assertThat(vendorRow(sdm, "DRESS")).containsEntry("name", "업체 DRESS");
        assertThat((BigDecimal) vendorRow(sdm, "DRESS").get("amount")).isEqualByComparingTo("10000");
        assertThat((BigDecimal) stepRow(sdm).get("actual_amount")).isEqualByComparingTo(String.valueOf(ContractAmountRequest.AMOUNT_MAX));
    }

    @Test
    void 직접_고친_합계는_이름_링크만_바꾸면_유지하고_업체_금액을_바꾸면_합계로_다시_계산한다() {
        UUID sdm = stepOf("SDM_CONTRACT");
        save(sdm, "STUDIO", 3_000_000L);
        save(sdm, "DRESS", 2_000_000L);
        save(sdm, "MAKEUP", null);
        flushAndClear();

        // 패키지 할인으로 합계를 직접 고친다
        assertThat(roadmapService.recordContractAmount(GROOM, sdm, 4_500_000L).actualAmount())
                .isEqualByComparingTo("4500000");
        flushAndClear();

        // 이름 · 링크만 바꾸거나, 금액 없는 업체를 바꾸거나 지우면 직접 고친 합계를 그대로 둔다
        assertThat(roadmapService.saveContractVendor(GROOM, sdm, "STUDIO",
                new ContractVendorRequest(STUDIO_VENDOR, null, 3_000_000L, "https://example.com")).actualAmount())
                .isEqualByComparingTo("4500000");
        assertThat(roadmapService.saveContractVendor(GROOM, sdm, "MAKEUP",
                new ContractVendorRequest(null, "다른 메이크업", null, null)).actualAmount())
                .isEqualByComparingTo("4500000");
        roadmapService.deleteContractVendor(GROOM, sdm, "MAKEUP");
        flushAndClear();
        assertThat((BigDecimal) stepRow(sdm).get("actual_amount")).isEqualByComparingTo("4500000");

        // 업체 금액을 바꾸면 합계로 다시 계산한다
        assertThat(save(sdm, "DRESS", 2_500_000L).actualAmount()).isEqualByComparingTo("5500000");
        flushAndClear();
        assertThat((BigDecimal) stepRow(sdm).get("actual_amount")).isEqualByComparingTo("5500000");
    }

    @Test
    void 이름_링크만_바뀌면_단계의_수정_기록도_그대로다() {
        joinBride();
        UUID sdm = stepOf("SDM_CONTRACT");
        save(sdm, "STUDIO", 3_000_000L);
        flushAndClear();

        clock.set(NOW.plusSeconds(60));
        roadmapService.saveContractVendor(BRIDE, sdm, "STUDIO",
                new ContractVendorRequest(null, "바꾼 이름", 3_000_000L, "https://example.com"));
        flushAndClear();

        assertThat(vendorRow(sdm, "STUDIO")).containsEntry("updated_by", BRIDE);
        assertThat(stepRow(sdm)).containsEntry("updated_by", GROOM);
    }

    @Test
    void 단계_완료_조건은_그대로_실제_계약_금액만_본다() {
        UUID venue = stepOf("VENUE_CONTRACT");
        UUID sdm = stepOf("SDM_CONTRACT");

        // 금액 없는 업체만 있으면 완료할 수 없다
        roadmapService.saveContractVendor(GROOM, venue, "VENUE", new ContractVendorRequest(HALL_VENDOR, null, null, null));
        assertThatThrownBy(() -> roadmapService.updateStepCompletion(GROOM, venue, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("실제 계약 금액을 입력해야 단계를 완료할 수 있어요.");

        // 업체 금액 합계가 들어가면 완료할 수 있고, 업체 없이 금액만 넣어도 완료할 수 있다
        save(venue, "VENUE", 25_000_000L);
        assertThat(roadmapService.updateStepCompletion(GROOM, venue, true).completed()).isTrue();
        roadmapService.recordContractAmount(GROOM, sdm, 5_000_000L);
        assertThat(roadmapService.updateStepCompletion(GROOM, sdm, true).completed()).isTrue();
        flushAndClear();

        assertThat(roadmapService.getBudgetStatus(GROOM).spentAmount()).isEqualByComparingTo("30000000");
    }

    // ---- 로드맵 조회 ----

    @Test
    void 로드맵_단계마다_계약_업체를_칸_순서대로_돌려준다() {
        UUID venue = stepOf("VENUE_CONTRACT");
        UUID sdm = stepOf("SDM_CONTRACT");
        save(sdm, "MAKEUP", 1_000_000L);
        roadmapService.saveContractVendor(GROOM, sdm, "STUDIO",
                new ContractVendorRequest(STUDIO_VENDOR, null, null, "https://example.com/studio"));
        save(sdm, "DRESS", 2_000_000L);
        roadmapService.saveContractVendor(GROOM, venue, "VENUE",
                new ContractVendorRequest(HALL_VENDOR, null, 25_000_000L, null));
        joinBride();
        flushAndClear();

        RoadmapResponse roadmap = roadmapService.getRoadmap(BRIDE);

        assertThat(roadmapStepOf(roadmap, "SDM_CONTRACT").contractVendors()).containsExactly(
                new ContractVendorResponse("STUDIO", STUDIO_VENDOR, "테스트 스튜디오", null, "https://example.com/studio"),
                new ContractVendorResponse("DRESS", null, "업체 DRESS", new BigDecimal("2000000"), null),
                new ContractVendorResponse("MAKEUP", null, "업체 MAKEUP", new BigDecimal("1000000"), null));
        assertThat(roadmapStepOf(roadmap, "VENUE_CONTRACT").contractVendors()).containsExactly(
                new ContractVendorResponse("VENUE", HALL_VENDOR, "테스트 웨딩홀", new BigDecimal("25000000"), null));
        assertThat(roadmap.steps())
                .filteredOn(step -> !step.code().equals("SDM_CONTRACT") && !step.code().equals("VENUE_CONTRACT"))
                .allSatisfy(step -> assertThat(step.contractVendors()).isEmpty());
    }

    /** 직접 입력한 업체("업체 칸이름")를 금액만 바꿔 저장한다 */
    private ContractVendorSaveResponse save(UUID stepId, String slot, Long amount) {
        return roadmapService.saveContractVendor(GROOM, stepId, slot,
                new ContractVendorRequest(null, "업체 " + slot, amount, null));
    }

    private void joinBride() {
        jdbc.update("insert into plan_members (plan_id, user_id, role) values (?, ?, 'PARTNER')", plan.planId(), BRIDE);
    }

    private UUID stepOf(String code) {
        return plan.steps().stream().filter(s -> s.code().equals(code)).findFirst().orElseThrow().stepId();
    }

    private RoadmapResponse.Step roadmapStep(UUID viewer, String code) {
        return roadmapStepOf(roadmapService.getRoadmap(viewer), code);
    }

    private static RoadmapResponse.Step roadmapStepOf(RoadmapResponse roadmap, String code) {
        return roadmap.steps().stream().filter(s -> s.code().equals(code)).findFirst().orElseThrow();
    }

    private List<ContractVendorResponse> contractVendors(UUID viewer, String code) {
        return roadmapStep(viewer, code).contractVendors();
    }

    private Map<String, Object> vendorRow(UUID stepId, String slot) {
        return jdbc.queryForMap("select * from plan_contract_vendors where plan_step_id = ? and slot = ?", stepId, slot);
    }

    private Map<String, Object> stepRow(UUID id) {
        return jdbc.queryForMap("select * from plan_steps where id = ?", id);
    }

    private int contractVendorCount() {
        return jdbc.queryForObject("""
                select count(*) from plan_contract_vendors v join plan_steps s on s.id = v.plan_step_id
                where s.plan_id = ?""", Integer.class, plan.planId());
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
