package com.wedid.backend.invitation.service;

import com.wedid.backend.invitation.repository.PlanInvitationRepository;
import com.wedid.backend.plan.entity.Plan;
import com.wedid.backend.plan.entity.PlanMember;
import com.wedid.backend.plan.repository.PlanMemberRepository;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 계획 정리(db.md 5.2). 초대 합류 때 혼자 쓰던 계획을 교체할 때와 계획 삭제(DELETE /api/v1/plans/me)가 함께 쓴다.
 * 행은 지우지 않는다: 계획은 REPLACED로 보관하고, 남은 초대 링크는 폐기하고, 멤버십만 지운다.
 * 계획에 딸린 단계 · 할 일 · 계약 업체(plan_contract_vendors)도 그대로 남아 외래 키에 걸리지 않는다.
 * 호출하는 쪽이 계획 행을 잠근 뒤 읽은 멤버를 넘겨야 한다.
 */
@Component
public class PlanReplacer {

    private final PlanInvitationRepository invitationRepository;
    private final PlanMemberRepository planMemberRepository;

    public PlanReplacer(PlanInvitationRepository invitationRepository, PlanMemberRepository planMemberRepository) {
        this.invitationRepository = invitationRepository;
        this.planMemberRepository = planMemberRepository;
    }

    /** 계획을 REPLACED로 두고 멤버십을 지운다. 그 계획의 남은 링크도 폐기한다. */
    public UUID replace(Plan plan, List<PlanMember> members, OffsetDateTime now) {
        plan.replace(now);
        revokePending(plan.getId(), now);
        planMemberRepository.deleteAll(members);
        // 새 멤버십을 넣기 전에 지워야 plan_members(user_id) UNIQUE에 걸리지 않는다
        planMemberRepository.flush();
        return plan.getId();
    }

    /** 아직 수락 · 폐기되지 않은 링크를 모두 쓸 수 없게 한다. */
    public void revokePending(UUID planId, OffsetDateTime now) {
        invitationRepository.findPendingByPlanId(planId).forEach(invitation -> invitation.revoke(now));
    }
}
