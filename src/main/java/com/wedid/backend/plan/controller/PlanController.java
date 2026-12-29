package com.wedid.backend.plan.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.wedid.backend.auth.web.LoginUser;
import com.wedid.backend.plan.dto.PlanRequest;
import com.wedid.backend.plan.dto.PlanResponse;
import com.wedid.backend.plan.service.PlanMembershipService;
import com.wedid.backend.plan.service.PlanService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * 계획 저장 · 조회 · 덮어쓰기 · 삭제와 짝꿍 연결 해제. 모두 로그인 필요(C-02, SecurityConfig의 나머지 API 인증 규칙).
 * <ul>
 *   <li>POST /api/v1/plans: 첫 계획 저장 (로그인 후 비회원 입력값 이전 포함, C-05). 이미 있으면 409 (C-10)</li>
 *   <li>GET /api/v1/plans/me: 내 계획 조회. 없으면 404</li>
 *   <li>PUT /api/v1/plans/me: 조건 덮어쓰기 · 스드메 예산대 변경</li>
 *   <li>DELETE /api/v1/plans/me: 계획 삭제. 짝꿍이 연결돼 있으면 409</li>
 *   <li>DELETE /api/v1/plans/me/partner: 짝꿍 연결 해제 (P-10). 짝꿍이 없으면 409</li>
 * </ul>
 */
@Tag(name = "계획")
@RestController
@RequestMapping("/api/v1/plans")
public class PlanController {

    private final PlanService planService;
    private final PlanMembershipService planMembershipService;

    public PlanController(PlanService planService, PlanMembershipService planMembershipService) {
        this.planService = planService;
        this.planMembershipService = planMembershipService;
    }

    @Operation(summary = "계획 저장", description = "첫 계획과 로드맵 6단계 생성. 이미 계획이 있으면 409. 로그인 필요")
    @PostMapping
    public ResponseEntity<PlanResponse> create(
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody PlanRequest request
    ) {
        PlanResponse response = planService.create(loginUser.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/plans/me")).body(response);
    }

    @Operation(summary = "내 계획 조회", description = "저장된 조건, 예상 비용, 단계 요약 반환. 계획이 없으면 404. 로그인 필요")
    @GetMapping("/me")
    public PlanResponse getMine(@AuthenticationPrincipal LoginUser loginUser) {
        return planService.getMine(loginUser.id());
    }

    @Operation(summary = "계획 조건 수정", description = "바뀐 조건으로 예상 비용 재계산. 완료 기록과 계약 금액은 유지. 로그인 필요")
    @PutMapping("/me")
    public PlanResponse overwriteMine(
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody PlanRequest request
    ) {
        return planService.overwriteMine(loginUser.id(), request);
    }

    @Operation(summary = "계획 삭제", description = "내 계획 삭제. 짝꿍이 연결돼 있으면 409. 삭제한 계획은 조회 불가, 남은 초대 링크는 폐기. 삭제 후 새 계획 저장 가능. 계획이 없으면 404. 로그인 필요")
    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMine(@AuthenticationPrincipal LoginUser loginUser) {
        planMembershipService.deleteMine(loginUser.id());
    }

    @Operation(summary = "짝꿍 연결 해제", description = "짝꿍 멤버십 삭제. 둘 중 누구나 호출 가능, 계획은 처음 만든 사람에게 유지. 짝꿍 · 함께 담당 할 일은 처음 만든 사람 담당으로 변경. 짝꿍이 없으면 409. 로그인 필요")
    @DeleteMapping("/me/partner")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnectPartner(@AuthenticationPrincipal LoginUser loginUser) {
        planMembershipService.disconnectPartner(loginUser.id());
    }
}
