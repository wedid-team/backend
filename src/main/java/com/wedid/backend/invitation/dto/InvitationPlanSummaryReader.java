package com.wedid.backend.invitation.service;

import com.wedid.backend.estimate.entity.EstimateRun;
import com.wedid.backend.estimate.region.Region;
import com.wedid.backend.estimate.region.RegionRepository;
import com.wedid.backend.estimate.repository.EstimateRunRepository;
import com.wedid.backend.invitation.dto.InvitationPreviewResponse.PlanSummary;
import com.wedid.backend.plan.entity.Plan;
import com.wedid.backend.plan.entity.PlanSchedule;
import com.wedid.backend.roadmap.entity.PlanStep;
import com.wedid.backend.roadmap.entity.RoadmapStepTemplate;
import com.wedid.backend.roadmap.repository.PlanStepRepository;
import com.wedid.backend.roadmap.repository.PlanTodoRepository;
import com.wedid.backend.roadmap.repository.RoadmapStepTemplateRepository;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 초대 화면에 보여줄 계획 요약(지역 · 시기 · 총비용 · 다음 할 일)을 읽는다. */
@Component
public class InvitationPlanSummaryReader {

    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    private final RegionRepository regionRepository;
    private final EstimateRunRepository estimateRunRepository;
    private final PlanStepRepository planStepRepository;
    private final PlanTodoRepository planTodoRepository;
    private final RoadmapStepTemplateRepository stepTemplateRepository;
    private final Clock clock;

    public InvitationPlanSummaryReader(
            RegionRepository regionRepository,
            EstimateRunRepository estimateRunRepository,
            PlanStepRepository planStepRepository,
            PlanTodoRepository planTodoRepository,
            RoadmapStepTemplateRepository stepTemplateRepository,
            Clock clock
    ) {
        this.regionRepository = regionRepository;
        this.estimateRunRepository = estimateRunRepository;
        this.planStepRepository = planStepRepository;
        this.planTodoRepository = planTodoRepository;
        this.stepTemplateRepository = stepTemplateRepository;
        this.clock = clock;
    }

    public PlanSummary read(Plan plan) {
        PlanSchedule schedule = plan.schedule();
        LocalDate month = schedule.weddingMonth();
        LocalDate today = LocalDate.now(clock.withZone(SERVICE_ZONE));

        String regionName = regionRepository.findById(plan.getRegionId())
                .map(Region::getName)
                .orElse(null);

        EstimateRun.Range total = EstimateRun.Range.UNKNOWN;
        if (plan.getCurrentEstimateId() != null) {
            total = estimateRunRepository.findById(plan.getCurrentEstimateId())
                    .map(EstimateRun::getTotal)
                    .orElse(EstimateRun.Range.UNKNOWN);
        }

        // 다음 할 단계 = 로드맵 순서에서 가장 앞선 미완료 단계
        Map<Short, PlanStep> stepByTemplate = planStepRepository.findByPlanId(plan.getId()).stream()
                .collect(Collectors.toMap(PlanStep::getStepTemplateId, Function.identity()));
        String nextStepTitle = null;
        int remainingTodoCount = 0;
        for (RoadmapStepTemplate template : stepTemplateRepository.findAllByOrderBySortOrderAsc()) {
            PlanStep step = stepByTemplate.get(template.getId());
            if (step != null && !step.isCompleted()) {
                nextStepTitle = template.getTitle();
                remainingTodoCount = (int) planTodoRepository.findByPlanStepIdIn(List.of(step.getId())).stream()
                        .filter(todo -> !todo.isCompleted())
                        .count();
                break;
            }
        }

        return new PlanSummary(
                regionName,
                schedule.weddingDate(),
                month == null ? null : month.getYear(),
                month == null ? null : month.getMonthValue(),
                ChronoUnit.DAYS.between(today, schedule.effectiveWeddingDate()),
                schedule.isEstimatedDate(),
                total.min(),
                total.max(),
                nextStepTitle,
                remainingTodoCount
        );
    }
}