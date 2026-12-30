package com.wedid.backend.plan.service;

import com.wedid.backend.invitation.service.InvitationConflictException;
import com.wedid.backend.invitation.service.PlanReplacer;
import com.wedid.backend.plan.entity.Plan;
import com.wedid.backend.plan.entity.PlanMember;
import com.wedid.backend.plan.repository.PlanMemberRepository;
import com.wedid.backend.plan.repository.PlanRepository;
import com.wedid.backend.roadmap.entity.PlanStep;
import com.wedid.backend.roadmap.entity.PlanTodo;
import com.wedid.backend.roadmap.entity.PlanTodo.AssignmentKind;
import com.wedid.backend.roadmap.repository.PlanStepRepository;
import com.wedid.backend.roadmap.repository.PlanTodoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 계획 삭제와 짝꿍 연결 해제(P-10, db.md 5.2).
 * <ul>
 *   <li>초대 합류와 같은 계획 행 잠금을 걸고, 잠근 뒤에 멤버를 읽는다. 합류와 동시에 일어나도 한쪽이 끝난 상태를 본다.</li>
 *   <li>계획 삭제: 혼자 쓰는 계획만 지울 수 있다. 행은 지우지 않고 초대 합류의 계획 교체와 같이 처리한다({@link PlanReplacer}).</li>
 *   <li>연결 해제: 둘 중 누가 해도 PARTNER 멤버십만 지우고 계획은 처음 만든 사람(OWNER)에게 남긴다.
 *       완료 기록 · 계약 금액 · 계약 업체 · 할 일은 그대로 두고, 짝꿍 · 함께 담당인 할 일만 OWNER 담당으로 넘긴다.
 *       짝꿍이 저장한 계약 업체도 수정 기록(updated_by)과 함께 남는다(회원 행은 지우지 않는다).</li>
 * </ul>
 */
@Service
public class PlanMembershipService {

    private final PlanRepository planRepository;
    private final PlanMemberRepository planMemberRepository;
    private final PlanStepRepository planStepRepository;
    private final PlanTodoRepository planTodoRepository;
    private final PlanReplacer planReplacer;
    private final Clock clock;

    public PlanMembershipService(
            PlanRepository planRepository,
            PlanMemberRepository planMemberRepository,
            PlanStepRepository planStepRepository,
            PlanTodoRepository planTodoRepository,
            PlanReplacer planReplacer,
            Clock clock
    ) {
        this.planRepository = planRepository;
        this.planMemberRepository = planMemberRepository;
        this.planStepRepository = planStepRepository;
        this.planTodoRepository = planTodoRepository;
        this.planReplacer = planReplacer;
        this.clock = clock;
    }

    /** 계획 삭제. 짝꿍이 연결돼 있으면 409. 지운 뒤에는 바로 새 계획을 저장할 수 있다. */
    @Transactional
    public void deleteMine(UUID userId) {
        LockedPlan locked = lockMyPlan(userId);
        if (locked.partner() != null) {
            throw InvitationConflictException.partnerConnected();
        }
        planReplacer.replace(locked.plan(), locked.members(), OffsetDateTime.now(clock));
    }

    /** 짝꿍 연결 해제. 짝꿍이 없으면 409. 해제한 뒤 다시 초대해 연결할 수 있다. */
    @Transactional
    public void disconnectPartner(UUID userId) {
        LockedPlan locked = lockMyPlan(userId);
        PlanMember partner = locked.partner();
        if (partner == null) {
            throw InvitationConflictException.partnerNotConnected();
        }
        UUID ownerId = locked.plan().getOwnerUserId();

        List<UUID> stepIds = planStepRepository.findByPlanId(locked.plan().getId()).stream()
                .map(PlanStep::getId)
                .toList();
        planTodoRepository.findByPlanStepIdIn(stepIds).stream()
                .filter(todo -> isPartnerOrBoth(todo, partner.getUserId()))
                .forEach(todo -> todo.handOverTo(ownerId));
        planMemberRepository.delete(partner);
    }

    /** 내 계획을 잠그고, 잠근 뒤의 멤버를 읽는다. 잠그는 사이 계획에서 빠졌으면 404. */
    private LockedPlan lockMyPlan(UUID userId) {
        PlanMember member = planMemberRepository.findByUserId(userId)
                .orElseThrow(PlanNotFoundException::new);
        Plan plan = planRepository.findByIdAndStatusForUpdate(member.getPlanId(), Plan.Status.ACTIVE)
                .orElseThrow(PlanNotFoundException::new);
        List<PlanMember> members = planMemberRepository.findByPlanId(plan.getId());
        if (members.stream().noneMatch(m -> m.getUserId().equals(userId))) {
            throw new PlanNotFoundException();
        }
        PlanMember partner = members.stream()
                .filter(m -> m.getRole() == PlanMember.Role.PARTNER)
                .findFirst()
                .orElse(null);
        return new LockedPlan(plan, members, partner);
    }

    private static boolean isPartnerOrBoth(PlanTodo todo, UUID partnerId) {
        return todo.getAssignmentKind() == AssignmentKind.BOTH
                || (todo.getAssignmentKind() == AssignmentKind.USER && partnerId.equals(todo.getAssignedUserId()));
    }

    private record LockedPlan(Plan plan, List<PlanMember> members, PlanMember partner) {
    }
}
