package com.wedid.backend.plan.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.wedid.backend.auth.web.LoginUser;
import com.wedid.backend.plan.dto.PlanRequest;
import com.wedid.backend.plan.dto.PlanResponse;
import com.wedid.backend.plan.service.PlanService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * 계획 저장 · 조회 · 덮어쓰기. 모두 로그인 필요(C-02, SecurityConfig의 나머지 API 인증 규칙).
 * <ul>
 *   <li>POST /api/v1/plans: 첫 계획 저장 (로그인 후 비회원 입력값 이전 포함, C-05). 이미 있으면 409 (C-10)</li>
 *   <li>GET /api/v1/plans/me: 내 계획 조회. 없으면 404</li>
 *   <li>PUT /api/v1/plans/me: 조건 덮어쓰기 · 스드메 예산대 변경</li>
 * </ul>
 */
@Tag(name = "계획")
@RestController
@RequestMapping("/api/v1/plans")
public class PlanController {

    private final PlanService planService;

    public PlanController(PlanService planService) {
        this.planService = planService;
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
}
