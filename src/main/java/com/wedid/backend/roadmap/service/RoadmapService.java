package com.wedid.backend.roadmap.service;

import com.wedid.backend.estimate.entity.EstimateRun;
import com.wedid.backend.estimate.repository.EstimateRunRepository;
import com.wedid.backend.plan.entity.Plan;
import com.wedid.backend.plan.entity.PlanMember;
import com.wedid.backend.plan.repository.PlanMemberRepository;
import com.wedid.backend.plan.repository.PlanRepository;
import com.wedid.backend.plan.service.PlanNotFoundException;
import com.wedid.backend.roadmap.dto.BudgetStatusResponse;
import com.wedid.backend.plan.entity.PlanSchedule;
import com.wedid.backend.roadmap.dto.ContractAmountRequest;
import com.wedid.backend.roadmap.dto.ContractVendorRequest;
import com.wedid.backend.roadmap.dto.ContractVendorResponse;
import com.wedid.backend.roadmap.dto.ContractVendorSaveResponse;
import com.wedid.backend.roadmap.dto.RoadmapResponse;
import com.wedid.backend.roadmap.dto.RoadmapStepResponse;
import com.wedid.backend.roadmap.entity.TodoTemplate;
import com.wedid.backend.roadmap.repository.TodoTemplateRepository;
import com.wedid.backend.user.entity.OAuthAccount;
import com.wedid.backend.user.entity.OAuthProvider;
import com.wedid.backend.user.entity.User;
import com.wedid.backend.user.repository.OAuthAccountRepository;
import com.wedid.backend.user.repository.UserRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.wedid.backend.roadmap.dto.TodoCreateRequest;
import com.wedid.backend.roadmap.dto.TodoResponse;
import com.wedid.backend.roadmap.dto.TodoUpdateRequest;
import com.wedid.backend.roadmap.entity.PlanContractVendor;
import com.wedid.backend.roadmap.entity.PlanContractVendor.Slot;
import com.wedid.backend.roadmap.entity.PlanStep;
import com.wedid.backend.roadmap.entity.PlanTodo;
import com.wedid.backend.roadmap.entity.PlanTodo.AssignmentKind;
import com.wedid.backend.roadmap.entity.RoadmapStepTemplate;
import com.wedid.backend.roadmap.repository.PlanContractVendorRepository;
import com.wedid.backend.roadmap.repository.PlanStepRepository;
import com.wedid.backend.roadmap.repository.PlanTodoRepository;
import com.wedid.backend.roadmap.repository.RoadmapStepTemplateRepository;
import com.wedid.backend.vendor.entity.Vendor;
import com.wedid.backend.vendor.repository.VendorRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 로드맵 진행: 할 일 추가 · 삭제 · 체크 · 담당, 실제 계약 금액, 계약 업체, 단계 완료, 남은 예산 판정.
 * <ul>
 *   <li>계획을 만든 사람과 합류한 짝꿍 모두 같은 계획을 고친다. 내 계획에 없는 단계 · 할 일은 404.</li>
 *   <li>고칠 때는 계획 행을 잠가 저장한 순서대로 마지막 수정이 남게 한다(P-04). 충돌 안내는 없다.</li>
 *   <li>단계 · 할 일마다 마지막 수정자 · 수정 시각(updated_by · updated_at)을 남긴다.</li>
 * </ul>
 */
@Service
public class RoadmapService {

    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    private final PlanRepository planRepository;
    private final PlanMemberRepository planMemberRepository;
    private final PlanStepRepository planStepRepository;
    private final PlanTodoRepository planTodoRepository;
    private final PlanContractVendorRepository contractVendorRepository;
    private final RoadmapStepTemplateRepository stepTemplateRepository;
    private final EstimateRunRepository estimateRunRepository;
    private final TodoTemplateRepository todoTemplateRepository;
    private final VendorRepository vendorRepository;
    private final UserRepository userRepository;
    private final OAuthAccountRepository oauthAccountRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public RoadmapService(
            PlanRepository planRepository,
            PlanMemberRepository planMemberRepository,
            PlanStepRepository planStepRepository,
            PlanTodoRepository planTodoRepository,
            PlanContractVendorRepository contractVendorRepository,
            RoadmapStepTemplateRepository stepTemplateRepository,
            EstimateRunRepository estimateRunRepository,
            TodoTemplateRepository todoTemplateRepository,
            VendorRepository vendorRepository,
            UserRepository userRepository,
            OAuthAccountRepository oauthAccountRepository,
            JsonMapper jsonMapper,
            Clock clock
    ) {
        this.planRepository = planRepository;
        this.planMemberRepository = planMemberRepository;
        this.planStepRepository = planStepRepository;
        this.planTodoRepository = planTodoRepository;
        this.contractVendorRepository = contractVendorRepository;
        this.stepTemplateRepository = stepTemplateRepository;
        this.estimateRunRepository = estimateRunRepository;
        this.todoTemplateRepository = todoTemplateRepository;
        this.vendorRepository = vendorRepository;
        this.userRepository = userRepository;
        this.oauthAccountRepository = oauthAccountRepository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /**
     * 준비 로드맵 전체: 6단계와 단계별 할 일, D-day, 다음 단계, 멤버.
     * 담당(나 / 짝꿍)은 조회한 사람 기준으로 돌려준다.
     */
    @Transactional(readOnly = true)
    public RoadmapResponse getRoadmap(UUID userId) {
        Plan plan = myPlan(userId, false);
        LocalDate today = LocalDate.now(clock.withZone(SERVICE_ZONE));
        PlanSchedule schedule = plan.schedule();
        List<PlanMember> members = planMemberRepository.findByPlanId(plan.getId());

        Map<Short, RoadmapStepTemplate> templateById = stepTemplateRepository.findAll().stream()
                .collect(Collectors.toMap(RoadmapStepTemplate::getId, Function.identity()));
        List<PlanStep> steps = planStepRepository.findByPlanId(plan.getId()).stream()
                .filter(step -> templateById.containsKey(step.getStepTemplateId()))
                .sorted(Comparator.comparing(step -> templateById.get(step.getStepTemplateId()).getSortOrder()))
                .toList();
        Map<UUID, List<TodoResponse>> todosByStep = todosByStep(steps, userId, members);
        Map<UUID, List<ContractVendorResponse>> contractVendorsByStep = contractVendorsByStep(steps);

        List<RoadmapResponse.Step> stepResponses = steps.stream()
                .map(step -> toRoadmapStep(step, templateById.get(step.getStepTemplateId()), plan, today,
                        todosByStep.getOrDefault(step.getId(), List.of()),
                        contractVendorsByStep.getOrDefault(step.getId(), List.of())))
                .toList();
        UUID nextStepId = steps.stream()
                .filter(step -> !step.isCompleted())
                .map(PlanStep::getId)
                .findFirst()
                .orElse(null);
        int completedCount = (int) steps.stream().filter(PlanStep::isCompleted).count();

        Map<UUID, RoadmapResponse.Member> memberById = toMembers(members);
        RoadmapResponse.Member partner = members.stream()
                .filter(member -> !member.getUserId().equals(userId))
                .map(member -> memberById.get(member.getUserId()))
                .findFirst()
                .orElse(null);

        return new RoadmapResponse(
                plan.getId(),
                new RoadmapResponse.Wedding(
                        schedule.datePrecision().toWeddingDateType(),
                        schedule.effectiveWeddingDate(),
                        schedule.isEstimatedDate(),
                        ChronoUnit.DAYS.between(today, schedule.effectiveWeddingDate())),
                nextStepId,
                completedCount,
                stepResponses,
                memberById.get(userId),
                partner,
                plan.getScheduleUpdatedAt()
        );
    }

    /**
     * 단계별 할 일. 기본 할 일(템플릿 순서)을 먼저, 직접 추가한 할 일은 그 뒤에 추가한 순서대로 둔다.
     * 직접 추가한 할 일은 템플릿이 없어(todo_template_id NULL) 템플릿 조회에서 뺀다.
     */
    private Map<UUID, List<TodoResponse>> todosByStep(List<PlanStep> steps, UUID viewerId, List<PlanMember> members) {
        List<PlanTodo> todos = planTodoRepository.findByPlanStepIdIn(steps.stream().map(PlanStep::getId).toList());
        Map<Long, Integer> sortOrderByTemplate = todoTemplateRepository
                .findAllById(todos.stream().map(PlanTodo::getTodoTemplateId).filter(Objects::nonNull).distinct().toList())
                .stream()
                .collect(Collectors.toMap(TodoTemplate::getId, TodoTemplate::getSortOrder));

        Comparator<PlanTodo> templateOrder = Comparator
                .comparing((PlanTodo todo) -> sortOrderByTemplate.getOrDefault(todo.getTodoTemplateId(), Integer.MAX_VALUE))
                .thenComparing(PlanTodo::getTitleSnapshot);
        Comparator<PlanTodo> addedOrder = Comparator
                .comparing(PlanTodo::getCreatedAt)
                .thenComparing(PlanTodo::getId);

        return todos.stream()
                .sorted(Comparator
                        .comparing(PlanTodo::isCustom)
                        .thenComparing((a, b) -> a.isCustom() ? addedOrder.compare(a, b) : templateOrder.compare(a, b)))
                .collect(Collectors.groupingBy(
                        PlanTodo::getPlanStepId,
                        Collectors.mapping(todo -> toTodoResponse(todo, viewerId, members), Collectors.toList())));
    }

    /** 단계별 계약 업체. 한 번에 읽어 칸 순서(VENUE, STUDIO, DRESS, MAKEUP)대로 둔다. */
    private Map<UUID, List<ContractVendorResponse>> contractVendorsByStep(List<PlanStep> steps) {
        return contractVendorRepository.findByPlanStepIdIn(steps.stream().map(PlanStep::getId).toList()).stream()
                .sorted(Comparator.comparing(PlanContractVendor::getSlot))
                .collect(Collectors.groupingBy(
                        PlanContractVendor::getPlanStepId,
                        Collectors.mapping(ContractVendorResponse::from, Collectors.toList())));
    }

    private RoadmapResponse.Step toRoadmapStep(
            PlanStep step,
            RoadmapStepTemplate template,
            Plan plan,
            LocalDate today,
            List<TodoResponse> todos,
            List<ContractVendorResponse> contractVendors
    ) {
        boolean overdue = !step.isCompleted() && step.getRecommendedEndDate().isBefore(today);
        OffsetDateTime reviewedFor = step.getOverdueReviewedFor();
        boolean overdueReviewed = reviewedFor != null && !reviewedFor.isBefore(plan.getScheduleUpdatedAt());

        return new RoadmapResponse.Step(
                step.getId(),
                template.getCode(),
                template.getTitle(),
                null,
                template.getSortOrder(),
                template.getCostKind().name(),
                template.getDaysBeforeStart(),
                template.getDaysBeforeEnd(),
                step.getRecommendedStartDate(),
                step.getRecommendedEndDate(),
                template.hasCost() ? new RoadmapResponse.Amount(step.getEstimatedMin(), step.getEstimatedMax()) : null,
                step.getActualAmount(),
                step.isCompleted(),
                step.getCompletedAt(),
                step.getCompletedBy(),
                overdue,
                overdueReviewed,
                textItems(template.getDecisionItems()),
                textItems(template.getGuidanceItems()),
                null,
                todos,
                contractVendors,
                step.getUpdatedBy(),
                step.getUpdatedAt()
        );
    }

    /** 템플릿 JSON 배열의 문자열 항목. 비어 있거나 읽을 수 없으면 빈 목록. */
    private List<String> textItems(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        for (JsonNode node : jsonMapper.readTree(json)) {
            if (node.isString()) {
                items.add(node.asString());
            }
        }
        return List.copyOf(items);
    }

    private Map<UUID, RoadmapResponse.Member> toMembers(List<PlanMember> members) {
        List<UUID> userIds = members.stream().map(PlanMember::getUserId).toList();
        Map<UUID, User> userById = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<UUID, OAuthProvider> providerByUser = oauthAccountRepository.findByUserIdIn(userIds).stream()
                .sorted(Comparator.comparing(OAuthAccount::getProvider))
                .collect(Collectors.toMap(OAuthAccount::getUserId, OAuthAccount::getProvider, (first, second) -> first));

        Map<UUID, RoadmapResponse.Member> result = new HashMap<>();
        for (PlanMember member : members) {
            User user = userById.get(member.getUserId());
            OAuthProvider provider = providerByUser.get(member.getUserId());
            result.put(member.getUserId(), new RoadmapResponse.Member(
                    member.getUserId(),
                    user == null ? null : user.getDisplayName(),
                    member.getRole().name(),
                    provider == null ? null : provider.name(),
                    member.getJoinedAt()));
        }
        return result;
    }

    /** 할 일 완료 · 미완료, 담당 변경(P-07). 보낸 항목만 바꾼다. */
    @Transactional
    public TodoResponse updateTodo(UUID userId, UUID taskId, TodoUpdateRequest request) {
        Plan plan = myPlan(userId, true);
        PlanTodo todo = planTodoRepository.findByIdAndPlanId(taskId, plan.getId())
                .orElseThrow(RoadmapItemNotFoundException::todo);
        List<PlanMember> members = planMemberRepository.findByPlanId(plan.getId());
        OffsetDateTime now = OffsetDateTime.now(clock);

        if (request.assignee() != null) {
            assign(todo, request.assignee(), userId, members, now);
        }
        if (request.completed() != null) {
            todo.markCompleted(request.completed(), userId, now);
        }
        return toTodoResponse(todo, userId, members);
    }

    /** 할 일 직접 추가. 담당을 보내지 않으면 추가한 사람(ME)이 맡는다. 담당 규칙은 updateTodo와 같다. */
    @Transactional
    public TodoResponse createTodo(UUID userId, TodoCreateRequest request) {
        Plan plan = myPlan(userId, true);
        PlanStep step = myStep(plan, request.stepId());
        List<PlanMember> members = planMemberRepository.findByPlanId(plan.getId());
        OffsetDateTime now = OffsetDateTime.now(clock);

        PlanTodo todo = PlanTodo.createCustom(step.getId(), request.normalizedTitle(), userId, now);
        assign(todo, request.assignee() == null ? "ME" : request.assignee(), userId, members, now);
        planTodoRepository.save(todo);
        return toTodoResponse(todo, userId, members);
    }

    /** 할 일 삭제. 기본 할 일과 직접 추가한 할 일 모두 지울 수 있다. */
    @Transactional
    public void deleteTodo(UUID userId, UUID taskId) {
        Plan plan = myPlan(userId, true);
        PlanTodo todo = planTodoRepository.findByIdAndPlanId(taskId, plan.getId())
                .orElseThrow(RoadmapItemNotFoundException::todo);
        planTodoRepository.delete(todo);
    }

    /**
     * 단계 완료 · 완료 취소.
     * <ul>
     *   <li>완료하면 그 단계의 남은 할 일도 모두 완료한다(02-01-E). 이미 완료한 할 일의 완료 시각 · 수정 기록과 담당은 그대로 둔다.
     *       단계 완료가 실패하면(계약 금액이 없는 금액 단계 등) 할 일도 바꾸지 않는다.</li>
     *   <li>완료를 취소하면 단계만 되돌리고 할 일은 완료된 채로 둔다. 실제 계약 금액은 남기고,
     *       예상 비용은 계획의 현재 계산 결과로 맞춘다(다시 미완료 단계가 되므로).</li>
     * </ul>
     */
    @Transactional
    public RoadmapStepResponse updateStepCompletion(UUID userId, UUID stepId, boolean completed) {
        Plan plan = myPlan(userId, true);
        PlanStep step = myStep(plan, stepId);
        RoadmapStepTemplate template = template(step);
        OffsetDateTime now = OffsetDateTime.now(clock);

        if (completed) {
            // 단계 완료 검증이 먼저다. 실패하면 할 일까지 오지 않는다
            step.complete(template, userId, now);
            planTodoRepository.findByPlanStepIdIn(List.of(step.getId()))
                    .forEach(todo -> todo.markCompleted(true, userId, now));
        } else {
            EstimateRun currentEstimate = Optional.ofNullable(plan.getCurrentEstimateId())
                    .flatMap(estimateRunRepository::findById)
                    .orElse(null);
            step.reopen(template, currentEstimate, userId, now);
        }
        return toStepResponse(step, template);
    }

    /** 예식장 · 스드메 실제 계약 금액 입력 · 수정(R-04). 단계 완료는 따로 한다. */
    @Transactional
    public RoadmapStepResponse recordContractAmount(UUID userId, UUID stepId, long actualAmount) {
        Plan plan = myPlan(userId, true);
        PlanStep step = myStep(plan, stepId);
        RoadmapStepTemplate template = template(step);

        step.recordActualAmount(template, BigDecimal.valueOf(actualAmount), userId, OffsetDateTime.now(clock));
        return toStepResponse(step, template);
    }

    /**
     * 계약 업체 추가 · 수정. 칸의 업체 정보를 통째로 덮어쓴다.
     * <ul>
     *   <li>예식장 단계는 VENUE, 스드메 단계는 STUDIO · DRESS · MAKEUP 칸만 쓴다. 다른 단계 · 칸이면 400, 내 계획의 단계가 아니면 404.</li>
     *   <li>vendorId가 있으면 우리 DB 업체이고 칸과 유형이 맞아야 한다(아니면 400). 이름은 DB 업체 이름을 저장한다.</li>
     *   <li>업체 금액이 바뀌면 실제 계약 금액을 업체 금액 합계로 다시 맞춘다({@link PlanStep#applyContractVendorTotal}).
     *       이름 · 링크만 바뀌면 실제 계약 금액(직접 고친 합계 포함)을 그대로 둔다.</li>
     *   <li>합계가 9자리 만 원 한도를 넘으면 400이고 아무것도 바꾸지 않는다.</li>
     * </ul>
     */
    @Transactional
    public ContractVendorSaveResponse saveContractVendor(
            UUID userId,
            UUID stepId,
            String slotName,
            ContractVendorRequest request
    ) {
        Slot slot = Slot.from(slotName);
        Plan plan = myPlan(userId, true);
        PlanStep step = myStep(plan, stepId);
        RoadmapStepTemplate template = template(step);
        requireSlotOf(template, slot);
        String name = request.vendorId() == null ? request.normalizedName() : vendorName(request.vendorId(), slot);
        BigDecimal amount = request.amount() == null ? null : BigDecimal.valueOf(request.amount());
        String link = request.normalizedLink();
        OffsetDateTime now = OffsetDateTime.now(clock);

        List<PlanContractVendor> stepVendors = contractVendorRepository.findByPlanStepId(step.getId());
        PlanContractVendor current = stepVendors.stream()
                .filter(vendor -> vendor.getSlot() == slot)
                .findFirst()
                .orElse(null);
        boolean amountChanged = !PlanContractVendor.sameAmount(current == null ? null : current.getAmount(), amount);
        // 바꾸기 전에 합계 한도를 확인한다. 넘으면 업체도 실제 계약 금액도 저장하지 않는다
        BigDecimal total = null;
        if (amountChanged) {
            List<BigDecimal> amounts = new ArrayList<>(stepVendors.stream()
                    .filter(vendor -> vendor.getSlot() != slot)
                    .map(PlanContractVendor::getAmount)
                    .toList());
            amounts.add(amount);
            total = contractVendorTotal(amounts);
        }

        if (current == null) {
            current = contractVendorRepository.save(
                    PlanContractVendor.create(step.getId(), slot, request.vendorId(), name, amount, link, userId, now));
        } else {
            current.update(request.vendorId(), name, amount, link, userId, now);
        }
        if (amountChanged) {
            step.applyContractVendorTotal(template, total, userId, now);
        }
        return new ContractVendorSaveResponse(step.getId(), step.getActualAmount(), ContractVendorResponse.from(current));
    }

    /**
     * 계약 업체 삭제. 칸이 비어 있으면 404. 칸 규칙은 저장과 같다(다른 단계 · 칸이면 400).
     * 지운 업체에 금액이 있었으면 실제 계약 금액을 남은 업체 금액 합계로 다시 맞춘다.
     */
    @Transactional
    public void deleteContractVendor(UUID userId, UUID stepId, String slotName) {
        Slot slot = Slot.from(slotName);
        Plan plan = myPlan(userId, true);
        PlanStep step = myStep(plan, stepId);
        RoadmapStepTemplate template = template(step);
        requireSlotOf(template, slot);

        List<PlanContractVendor> stepVendors = contractVendorRepository.findByPlanStepId(step.getId());
        PlanContractVendor target = stepVendors.stream()
                .filter(vendor -> vendor.getSlot() == slot)
                .findFirst()
                .orElseThrow(RoadmapItemNotFoundException::contractVendor);
        contractVendorRepository.delete(target);
        if (target.getAmount() != null) {
            BigDecimal total = contractVendorTotal(stepVendors.stream()
                    .filter(vendor -> vendor != target)
                    .map(PlanContractVendor::getAmount)
                    .toList());
            step.applyContractVendorTotal(template, total, userId, OffsetDateTime.now(clock));
        }
    }

    /** 예식장 단계는 VENUE, 스드메 단계는 STUDIO · DRESS · MAKEUP 칸만 쓴다. */
    private static void requireSlotOf(RoadmapStepTemplate template, Slot slot) {
        if (!template.hasCost()) {
            throw new IllegalArgumentException("계약 업체는 예식장 · 스드메 단계에만 저장할 수 있어요.");
        }
        if (template.getCostKind() != slot.costKind()) {
            throw new IllegalArgumentException(
                    "예식장 단계에는 VENUE, 스드메 단계에는 STUDIO · DRESS · MAKEUP 업체만 저장할 수 있어요.");
        }
    }

    /** 고른 우리 DB 업체의 이름. 없는 업체이거나 칸과 유형이 다르면 400. */
    private String vendorName(long vendorId, Slot slot) {
        Vendor vendor = vendorRepository.findById(vendorId)
                .orElseThrow(() -> new IllegalArgumentException("선택한 업체를 찾을 수 없어요."));
        if (!slot.vendorCategory().equals(vendor.getCategory())) {
            throw new IllegalArgumentException("선택한 업체는 " + slot.name() + " 업체가 아니에요.");
        }
        return vendor.getName();
    }

    /** 금액이 있는 업체의 합계. 금액이 있는 업체가 없으면 null. 9자리 만 원 한도를 넘으면 400. */
    private static BigDecimal contractVendorTotal(List<BigDecimal> amounts) {
        List<BigDecimal> known = amounts.stream().filter(Objects::nonNull).toList();
        if (known.isEmpty()) {
            return null;
        }
        BigDecimal total = known.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.compareTo(BigDecimal.valueOf(ContractAmountRequest.AMOUNT_MAX)) > 0) {
            throw new IllegalArgumentException("업체 금액 합계가 999,999,999만 원을 넘어 저장할 수 없어요.");
        }
        return total;
    }

    /** 남은 예산 판정(R-03 · R-06 · R-09 · R-10). */
    @Transactional(readOnly = true)
    public BudgetStatusResponse getBudgetStatus(UUID userId) {
        Plan plan = myPlan(userId, false);
        Map<Short, RoadmapStepTemplate> templateById = stepTemplateRepository.findAll().stream()
                .collect(Collectors.toMap(RoadmapStepTemplate::getId, Function.identity()));
        List<PlanStep> steps = planStepRepository.findByPlanId(plan.getId());

        List<BudgetStatusCalculator.AmountStep> amountSteps = steps.stream()
                .filter(step -> {
                    RoadmapStepTemplate template = templateById.get(step.getStepTemplateId());
                    return template != null && template.hasCost();
                })
                .sorted(Comparator.comparing(step -> templateById.get(step.getStepTemplateId()).getSortOrder()))
                .map(step -> {
                    RoadmapStepTemplate template = templateById.get(step.getStepTemplateId());
                    return new BudgetStatusCalculator.AmountStep(
                            step.getId(), template.getCode(), template.getCostKind().name(),
                            step.isCompleted(), step.getActualAmount(), step.getEstimatedMin(), step.getEstimatedMax());
                })
                .toList();
        // 템플릿마다 계획 단계가 하나씩 있어야 한다. 빠진 단계가 있으면 완료로 보지 않는다
        Set<Short> planTemplateIds = steps.stream().map(PlanStep::getStepTemplateId).collect(Collectors.toSet());
        boolean amountStepsMissing = templateById.values().stream()
                .anyMatch(template -> template.hasCost() && !planTemplateIds.contains(template.getId()));
        boolean allStepsCompleted = planTemplateIds.containsAll(templateById.keySet())
                && steps.stream().allMatch(PlanStep::isCompleted);

        return BudgetStatusCalculator.calculate(plan.getBudgetAmount(), amountSteps, amountStepsMissing, allStepsCompleted);
    }

    private void assign(PlanTodo todo, String assignee, UUID userId, List<PlanMember> members, OffsetDateTime now) {
        switch (assignee) {
            case "ME" -> todo.assign(AssignmentKind.USER, userId, userId, now);
            case "PARTNER" -> {
                UUID partnerId = otherMember(members, userId)
                        .orElseThrow(() -> new IllegalArgumentException("연결된 짝꿍이 없어요. 짝꿍을 초대한 뒤 맡길 수 있어요."));
                todo.assign(AssignmentKind.USER, partnerId, userId, now);
            }
            case "BOTH" -> todo.assign(AssignmentKind.BOTH, null, userId, now);
            case "UNASSIGNED" -> todo.assign(AssignmentKind.UNASSIGNED, null, userId, now);
            default -> throw new IllegalArgumentException("올바른 담당을 선택해주세요.");
        }
    }

    /** 내 계획. 고칠 때는 계획 행을 잠근다(P-04, PlanService.overwriteMine과 같은 잠금). */
    private Plan myPlan(UUID userId, boolean forUpdate) {
        PlanMember member = planMemberRepository.findByUserId(userId)
                .orElseThrow(PlanNotFoundException::new);
        Optional<Plan> plan = forUpdate
                ? planRepository.findByIdAndStatusForUpdate(member.getPlanId(), Plan.Status.ACTIVE)
                : planRepository.findByIdAndStatus(member.getPlanId(), Plan.Status.ACTIVE);
        return plan.orElseThrow(PlanNotFoundException::new);
    }

    private PlanStep myStep(Plan plan, UUID stepId) {
        return planStepRepository.findByIdAndPlanId(stepId, plan.getId())
                .orElseThrow(RoadmapItemNotFoundException::step);
    }

    private RoadmapStepTemplate template(PlanStep step) {
        return stepTemplateRepository.findById(step.getStepTemplateId())
                .orElseThrow(() -> new IllegalStateException("로드맵 단계 정의를 찾을 수 없습니다."));
    }

    private static Optional<UUID> otherMember(List<PlanMember> members, UUID userId) {
        return members.stream()
                .map(PlanMember::getUserId)
                .filter(id -> !id.equals(userId))
                .findFirst();
    }

    private static TodoResponse toTodoResponse(PlanTodo todo, UUID viewerId, List<PlanMember> members) {
        return new TodoResponse(
                todo.getId(),
                todo.getPlanStepId(),
                todo.getTitleSnapshot(),
                todo.isCompleted(),
                todo.getCompletedAt(),
                assigneeFor(todo, viewerId, members),
                todo.getAssignedUserId(),
                todo.getUpdatedBy(),
                todo.getUpdatedAt()
        );
    }

    /** 담당을 보는 사람 기준으로 바꾼다. 계획을 떠난 회원은 지금 짝꿍으로 표시하지 않는다(db.md 4.30). */
    static String assigneeFor(PlanTodo todo, UUID viewerId, List<PlanMember> members) {
        return switch (todo.getAssignmentKind()) {
            case UNASSIGNED -> "UNASSIGNED";
            case BOTH -> "BOTH";
            case USER -> {
                UUID assigned = todo.getAssignedUserId();
                if (assigned.equals(viewerId)) {
                    yield "ME";
                }
                boolean currentMember = members.stream().anyMatch(m -> m.getUserId().equals(assigned));
                yield currentMember ? "PARTNER" : "FORMER_MEMBER";
            }
        };
    }

    private static RoadmapStepResponse toStepResponse(PlanStep step, RoadmapStepTemplate template) {
        return new RoadmapStepResponse(
                step.getId(),
                template.getCode(),
                template.getCostKind().name(),
                template.hasCost() ? new RoadmapStepResponse.Amount(step.getEstimatedMin(), step.getEstimatedMax()) : null,
                step.getActualAmount(),
                step.isCompleted(),
                step.getCompletedAt(),
                step.getCompletedBy(),
                step.getUpdatedBy(),
                step.getUpdatedAt()
        );
    }
}
