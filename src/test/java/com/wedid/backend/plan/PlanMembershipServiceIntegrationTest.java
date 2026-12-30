package com.wedid.backend.plan;

import com.wedid.backend.estimate.dto.EstimateRequest.WeddingDateType;
import com.wedid.backend.estimate.dto.HallCostEstimate;
import com.wedid.backend.estimate.service.EstimateService;
import com.wedid.backend.invitation.dto.InvitationAcceptResponse;
import com.wedid.backend.invitation.dto.InvitationPreviewResponse.Status;
import com.wedid.backend.invitation.service.InvitationConflictException;
import com.wedid.backend.invitation.service.InvitationExpiredException;
import com.wedid.backend.invitation.service.InvitationPlanSummaryReader;
import com.wedid.backend.invitation.service.InvitationService;
import com.wedid.backend.invitation.service.PlanReplacer;
import com.wedid.backend.plan.dto.PlanRequest;
import com.wedid.backend.plan.dto.PlanResponse;
import com.wedid.backend.plan.service.PlanEstimateRecorder;
import com.wedid.backend.plan.service.PlanMembershipService;
import com.wedid.backend.plan.service.PlanNotFoundException;
import com.wedid.backend.plan.service.PlanPolicyResolver;
import com.wedid.backend.plan.service.PlanService;
import com.wedid.backend.roadmap.dto.ContractVendorRequest;
import com.wedid.backend.roadmap.dto.ContractVendorResponse;
import com.wedid.backend.roadmap.dto.TodoCreateRequest;
import com.wedid.backend.roadmap.dto.TodoResponse;
import com.wedid.backend.roadmap.dto.TodoUpdateRequest;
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
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 로컬 PostgreSQL(docker compose)에 대해 계획 삭제와 짝꿍 연결 해제(P-10)를 검증한다.
 * 짝꿍 연결 · 재초대는 실제 초대 발급 · 합류(InvitationService)로 만든다. 각 테스트는 끝나면 롤백된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlanMembershipService.class, PlanReplacer.class, InvitationService.class, InvitationPlanSummaryReader.class,
        PlanService.class, RoadmapService.class, PlanPolicyResolver.class, PlanEstimateRecorder.class,
        SdmEstimateCalculator.class, SdmBasePriceRepository.class,
        PlanMembershipServiceIntegrationTest.TestConfig.class})
@Sql({"/sql/draft-policy-only.sql", "/sql/plan-fixture.sql"})
class PlanMembershipServiceIntegrationTest {

    static final UUID GROOM = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID BRIDE = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-0000000000a3");

    static final Instant NOW = Instant.parse("2026-11-24T03:00:00Z");

    /** 해제 전후 수정 시각이 그대로인지 보려고 시각을 옮길 수 있게 한다. 테스트마다 NOW로 되돌린다. */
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
    private PlanMembershipService planMembershipService;

    @Autowired
    private InvitationService invitationService;

    @Autowired
    private PlanService planService;

    @Autowired
    private RoadmapService roadmapService;

    @Autowired
    private MutableClock clock;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private EstimateService estimateService;

    private PlanResponse groomPlan;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        when(estimateService.calculateHallCostEstimate(any())).thenReturn(Optional.of(new HallCostEstimate(
                new BigDecimal("20000000"), new BigDecimal("30000000"), "HALL_DATA", null, null, null, 12)));
        groomPlan = planService.create(GROOM, request());
        flushAndClear();
    }

    // ---- 계획 삭제 ----

    @Test
    void 혼자_쓰는_계획을_지우면_행은_보관하고_조회할_수_없고_바로_새_계획을_만들_수_있다() {
        int stepCount = countByPlan("plan_steps");
        int todoCount = todoRows(groomPlan.planId()).size();

        clock.set(NOW.plusSeconds(60));
        planMembershipService.deleteMine(GROOM);
        flushAndClear();

        // 행은 지우지 않는다: 계획은 REPLACED, 멤버십만 삭제, 단계 · 할 일은 그대로
        assertThat(planStatus(groomPlan.planId())).isEqualTo("REPLACED");
        assertThat(memberCount(groomPlan.planId())).isZero();
        assertThat(countByPlan("plan_steps")).isEqualTo(stepCount).isPositive();
        assertThat(todoRows(groomPlan.planId())).hasSize(todoCount);
        assertThatThrownBy(() -> planService.getMine(GROOM)).isInstanceOf(PlanNotFoundException.class);

        PlanResponse newPlan = planService.create(GROOM, request());
        flushAndClear();
        assertThat(newPlan.planId()).isNotEqualTo(groomPlan.planId());
        assertThat(planService.getMine(GROOM).planId()).isEqualTo(newPlan.planId());
        assertThat(planService.getMine(GROOM).role()).isEqualTo("OWNER");
        assertThat(planStatus(groomPlan.planId())).isEqualTo("REPLACED");
    }

    @Test
    void 계획을_지우면_남은_초대_링크는_쓸_수_없다() {
        String token = invitationService.create(GROOM).token();
        flushAndClear();

        planMembershipService.deleteMine(GROOM);
        flushAndClear();

        assertThat(jdbc.queryForObject(
                "select count(*) from plan_invitations where plan_id = ? and revoked_at is null",
                Integer.class, groomPlan.planId())).isZero();
        assertThat(invitationService.preview(token, BRIDE).status()).isEqualTo(Status.EXPIRED);
        assertThatThrownBy(() -> invitationService.accept(token, BRIDE, false))
                .isInstanceOf(InvitationExpiredException.class);
        flushAndClear();
        assertThat(memberCount(groomPlan.planId())).isZero();
        assertThatThrownBy(() -> planService.getMine(BRIDE)).isInstanceOf(PlanNotFoundException.class);
    }

    @Test
    void 짝꿍과_연결된_계획은_누가_지워도_409이고_그대로_남는다() {
        connectBride();

        for (UUID caller : List.of(GROOM, BRIDE)) {
            assertThatThrownBy(() -> planMembershipService.deleteMine(caller))
                    .isInstanceOf(InvitationConflictException.class)
                    .hasMessage("짝꿍 연결을 해제한 뒤에 새 계획을 시작할 수 있어요.")
                    .extracting(e -> ((InvitationConflictException) e).getCode())
                    .isEqualTo("PARTNER_CONNECTED");
        }
        flushAndClear();

        assertThat(planStatus(groomPlan.planId())).isEqualTo("ACTIVE");
        assertThat(memberCount(groomPlan.planId())).isEqualTo(2);
    }

    @Test
    void 계획이_없으면_지우거나_연결을_해제할_때_404다() {
        assertThatThrownBy(() -> planMembershipService.deleteMine(STRANGER)).isInstanceOf(PlanNotFoundException.class);
        assertThatThrownBy(() -> planMembershipService.disconnectPartner(STRANGER))
                .isInstanceOf(PlanNotFoundException.class);

        // 이미 지운 계획도 없는 계획이다
        planMembershipService.deleteMine(GROOM);
        flushAndClear();
        assertThatThrownBy(() -> planMembershipService.deleteMine(GROOM)).isInstanceOf(PlanNotFoundException.class);
        assertThatThrownBy(() -> planMembershipService.disconnectPartner(GROOM))
                .isInstanceOf(PlanNotFoundException.class);
    }

    // ---- 짝꿍 연결 해제 ----

    @Test
    void 계획을_만든_사람이_연결을_해제하면_짝꿍만_계획에서_나간다() {
        connectBride();

        planMembershipService.disconnectPartner(GROOM);
        flushAndClear();

        assertOnlyOwnerRemains();
    }

    @Test
    void 짝꿍이_연결을_해제해도_계획은_만든_사람에게_남고_짝꿍은_새_계획을_만들_수_있다() {
        connectBride();

        planMembershipService.disconnectPartner(BRIDE);
        flushAndClear();

        assertOnlyOwnerRemains();
        PlanResponse bridePlan = planService.create(BRIDE, request());
        flushAndClear();
        assertThat(planService.getMine(BRIDE).planId()).isEqualTo(bridePlan.planId()).isNotEqualTo(groomPlan.planId());
    }

    @Test
    void 연결을_해제하면_짝꿍_함께_담당은_만든_사람에게_넘기고_담당_없음과_기록은_그대로다() {
        connectBride();
        UUID venue = stepOf("VENUE_CONTRACT");
        // 짝꿍 담당 · 완료한 할 일 (신랑이 신부에게 맡기고 신부가 체크)
        UUID partnerDone = todoOf("VENUE_CONTRACT");
        roadmapService.updateTodo(GROOM, partnerDone, new TodoUpdateRequest(null, "PARTNER"));
        clock.set(NOW.plusSeconds(10));
        roadmapService.updateTodo(BRIDE, partnerDone, new TodoUpdateRequest(true, null));
        // 신부가 자기에게 맡긴 할 일 · 함께 · 담당 없음 · 신랑 담당
        UUID partnerOpen = createTodo(BRIDE, "VENUE_CONTRACT", "신부 담당", "ME");
        UUID both = createTodo(BRIDE, "VENUE_CONTRACT", "함께 할 일", "BOTH");
        UUID bothDone = createTodo(GROOM, "SDM_CONTRACT", "함께 끝낸 일", "BOTH");
        roadmapService.updateTodo(BRIDE, bothDone, new TodoUpdateRequest(true, null));
        UUID unassigned = createTodo(GROOM, "VENUE_CONTRACT", "담당 없는 일", "UNASSIGNED");
        UUID owners = createTodo(BRIDE, "VENUE_CONTRACT", "신랑 담당", "PARTNER");
        // 완료 기록 · 계약 금액
        roadmapService.recordContractAmount(BRIDE, venue, 25_000_000L);
        roadmapService.updateStepCompletion(BRIDE, stepOf("BUDGET_AGREEMENT"), true);
        flushAndClear();
        Map<UUID, Map<String, Object>> todosBefore = todoRows(groomPlan.planId());
        Map<UUID, Map<String, Object>> stepsBefore = stepRows();

        clock.set(NOW.plusSeconds(3600));
        planMembershipService.disconnectPartner(BRIDE);
        flushAndClear();

        Map<UUID, Map<String, Object>> todosAfter = todoRows(groomPlan.planId());
        assertThat(todosAfter.keySet()).isEqualTo(todosBefore.keySet());
        // 짝꿍 · 함께 → 신랑 (완료한 할 일 포함)
        for (UUID id : List.of(partnerDone, partnerOpen, both, bothDone)) {
            assertThat(todosAfter.get(id))
                    .containsEntry("assignment_kind", "USER")
                    .containsEntry("assigned_user_id", GROOM);
        }
        // 담당 없음 · 원래 신랑 담당은 그대로
        assertThat(todosAfter.get(unassigned))
                .containsEntry("assignment_kind", "UNASSIGNED").containsEntry("assigned_user_id", null);
        assertThat(todosAfter.get(owners)).containsEntry("assignment_kind", "USER").containsEntry("assigned_user_id", GROOM);
        // 담당 말고는 그대로: 완료 여부 · 완료 시각 · 마지막 수정자 · 수정 시각 · 제목
        todosAfter.forEach((id, after) -> {
            Map<String, Object> before = todosBefore.get(id);
            for (String column : List.of("is_completed", "completed_at", "updated_by", "updated_at", "title_snapshot")) {
                assertThat(after.get(column)).as("%s %s", id, column).isEqualTo(before.get(column));
            }
        });
        assertThat(todosAfter.get(partnerDone)).containsEntry("is_completed", true).containsEntry("updated_by", BRIDE);
        // 단계 완료 기록 · 계약 금액도 그대로
        assertThat(stepRows()).isEqualTo(stepsBefore);
        assertThat(stepsBefore.get(venue)).containsEntry("actual_amount", new BigDecimal("25000000"));
        assertThat(stepsBefore.get(stepOf("BUDGET_AGREEMENT")).get("completed_by")).isEqualTo(BRIDE);

        // 신랑이 보면 넘겨받은 할 일은 "나"
        Map<UUID, TodoResponse> groomView = roadmapService.getRoadmap(GROOM).steps().stream()
                .flatMap(step -> step.todos().stream())
                .collect(Collectors.toMap(TodoResponse::taskId, todo -> todo));
        for (UUID id : List.of(partnerDone, partnerOpen, both, bothDone, owners)) {
            assertThat(groomView.get(id).assignee()).isEqualTo("ME");
        }
        assertThat(groomView.get(unassigned).assignee()).isEqualTo("UNASSIGNED");
    }

    @Test
    void 짝꿍이_없으면_연결을_해제할_수_없다() {
        assertThatThrownBy(() -> planMembershipService.disconnectPartner(GROOM))
                .isInstanceOf(InvitationConflictException.class)
                .hasMessage("연결된 짝꿍이 없어요.")
                .extracting(e -> ((InvitationConflictException) e).getCode())
                .isEqualTo("PARTNER_NOT_CONNECTED");

        // 이미 해제했으면 만든 사람은 409, 나간 짝꿍은 계획이 없어 404
        connectBride();
        planMembershipService.disconnectPartner(GROOM);
        flushAndClear();
        assertThatThrownBy(() -> planMembershipService.disconnectPartner(GROOM))
                .isInstanceOf(InvitationConflictException.class)
                .hasMessage("연결된 짝꿍이 없어요.");
        assertThatThrownBy(() -> planMembershipService.disconnectPartner(BRIDE))
                .isInstanceOf(PlanNotFoundException.class);
        flushAndClear();
        assertThat(memberCount(groomPlan.planId())).isEqualTo(1);
    }

    @Test
    void 연결을_해제한_뒤_다시_초대해_연결할_수_있다() {
        String first = invitationService.create(GROOM).token();
        invitationService.accept(first, BRIDE, false);
        flushAndClear();

        planMembershipService.disconnectPartner(GROOM);
        flushAndClear();
        // 이미 쓴 링크로는 다시 들어올 수 없다
        assertThat(invitationService.preview(first, BRIDE).status()).isEqualTo(Status.EXPIRED);

        String second = invitationService.create(GROOM).token();
        flushAndClear();
        InvitationAcceptResponse rejoined = invitationService.accept(second, BRIDE, false);
        flushAndClear();

        assertThat(rejoined.planId()).isEqualTo(groomPlan.planId());
        assertThat(rejoined.role()).isEqualTo("PARTNER");
        assertThat(planService.getMine(BRIDE).planId()).isEqualTo(groomPlan.planId());
        assertThat(memberCount(groomPlan.planId())).isEqualTo(2);
    }

    // ---- 계약 업체(sql/041)가 있어도 정리가 막히지 않는다 ----

    @Test
    void 계약_업체를_저장한_계획도_지우면_업체는_보관되고_바로_새_계획을_만들_수_있다() {
        roadmapService.saveContractVendor(GROOM, stepOf("VENUE_CONTRACT"), "VENUE",
                new ContractVendorRequest(null, "테스트 웨딩홀", 25_000_000L, null));
        roadmapService.saveContractVendor(GROOM, stepOf("SDM_CONTRACT"), "STUDIO",
                new ContractVendorRequest(null, "테스트 스튜디오", null, "https://example.com"));
        flushAndClear();

        planMembershipService.deleteMine(GROOM);
        flushAndClear();

        assertThat(planStatus(groomPlan.planId())).isEqualTo("REPLACED");
        assertThat(contractVendorCount(groomPlan.planId())).isEqualTo(2);

        PlanResponse newPlan = planService.create(GROOM, request());
        flushAndClear();
        assertThat(contractVendorCount(newPlan.planId())).isZero();
        assertThat(roadmapService.getRoadmap(GROOM).steps())
                .allSatisfy(step -> assertThat(step.contractVendors()).isEmpty());
    }

    @Test
    void 짝꿍이_저장한_계약_업체는_연결을_해제해도_수정_기록과_함께_남는다() {
        connectBride();
        roadmapService.saveContractVendor(BRIDE, stepOf("SDM_CONTRACT"), "DRESS",
                new ContractVendorRequest(null, "테스트 드레스", 3_000_000L, null));
        flushAndClear();

        planMembershipService.disconnectPartner(BRIDE);
        flushAndClear();

        assertOnlyOwnerRemains();
        assertThat(jdbc.queryForMap("select * from plan_contract_vendors where plan_step_id = ?", stepOf("SDM_CONTRACT")))
                .containsEntry("slot", "DRESS")
                .containsEntry("updated_by", BRIDE);
        assertThat(roadmapService.getRoadmap(GROOM).steps().stream()
                .filter(step -> step.code().equals("SDM_CONTRACT")).findFirst().orElseThrow()
                .contractVendors())
                .extracting(ContractVendorResponse::name).containsExactly("테스트 드레스");
        // 짝꿍은 바로 새 계획을 만들 수 있다
        planService.create(BRIDE, request());
        flushAndClear();
    }

    @Test
    void 계약_업체가_있는_혼자_쓰던_계획을_교체하며_합류해도_오류가_나지_않는다() {
        PlanResponse bridePlan = planService.create(BRIDE, request());
        UUID brideVenue = bridePlan.steps().stream()
                .filter(s -> s.code().equals("VENUE_CONTRACT")).findFirst().orElseThrow().stepId();
        roadmapService.saveContractVendor(BRIDE, brideVenue, "VENUE",
                new ContractVendorRequest(null, "신부가 본 웨딩홀", 20_000_000L, null));
        flushAndClear();

        invitationService.accept(invitationService.create(GROOM).token(), BRIDE, true);
        flushAndClear();

        assertThat(planStatus(bridePlan.planId())).isEqualTo("REPLACED");
        assertThat(contractVendorCount(bridePlan.planId())).isEqualTo(1);
        assertThat(planService.getMine(BRIDE).planId()).isEqualTo(groomPlan.planId());
    }

    private int contractVendorCount(UUID planId) {
        return jdbc.queryForObject("""
                select count(*) from plan_contract_vendors v join plan_steps s on s.id = v.plan_step_id
                where s.plan_id = ?""", Integer.class, planId);
    }

    private void assertOnlyOwnerRemains() {
        assertThatThrownBy(() -> planService.getMine(BRIDE)).isInstanceOf(PlanNotFoundException.class);
        PlanResponse mine = planService.getMine(GROOM);
        assertThat(mine.planId()).isEqualTo(groomPlan.planId());
        assertThat(mine.role()).isEqualTo("OWNER");
        assertThat(planStatus(groomPlan.planId())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForList("select user_id from plan_members where plan_id = ?", UUID.class, groomPlan.planId()))
                .containsExactly(GROOM);
    }

    private void connectBride() {
        invitationService.accept(invitationService.create(GROOM).token(), BRIDE, false);
        flushAndClear();
    }

    private UUID createTodo(UUID userId, String stepCode, String title, String assignee) {
        return roadmapService.createTodo(userId, new TodoCreateRequest(stepOf(stepCode), title, assignee)).taskId();
    }

    private UUID stepOf(String code) {
        return groomPlan.steps().stream().filter(s -> s.code().equals(code)).findFirst().orElseThrow().stepId();
    }

    /** 단계의 기본 할 일 하나 */
    private UUID todoOf(String stepCode) {
        return jdbc.queryForObject(
                "select id from plan_todos where plan_step_id = ? and todo_template_id is not null"
                        + " order by title_snapshot limit 1",
                UUID.class, stepOf(stepCode));
    }

    private Map<UUID, Map<String, Object>> todoRows(UUID planId) {
        return jdbc.queryForList("""
                        select t.* from plan_todos t join plan_steps s on s.id = t.plan_step_id
                        where s.plan_id = ?""", planId).stream()
                .collect(Collectors.toMap(row -> (UUID) row.get("id"), row -> row));
    }

    private Map<UUID, Map<String, Object>> stepRows() {
        return jdbc.queryForList("select * from plan_steps where plan_id = ?", groomPlan.planId()).stream()
                .collect(Collectors.toMap(row -> (UUID) row.get("id"), row -> row));
    }

    private int countByPlan(String table) {
        return jdbc.queryForObject("select count(*) from " + table + " where plan_id = ?", Integer.class,
                groomPlan.planId());
    }

    private int memberCount(UUID planId) {
        return jdbc.queryForObject("select count(*) from plan_members where plan_id = ?", Integer.class, planId);
    }

    private String planStatus(UUID planId) {
        return jdbc.queryForObject("select status from plans where id = ?", String.class, planId);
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
