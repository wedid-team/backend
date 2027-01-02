package com.wedid.backend.roadmap.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.wedid.backend.auth.web.LoginUser;
import com.wedid.backend.roadmap.dto.BudgetStatusResponse;
import com.wedid.backend.roadmap.dto.ContractAmountRequest;
import com.wedid.backend.roadmap.dto.ContractVendorRequest;
import com.wedid.backend.roadmap.dto.ContractVendorSaveResponse;
import com.wedid.backend.roadmap.dto.RoadmapResponse;
import com.wedid.backend.roadmap.dto.RoadmapStepResponse;
import com.wedid.backend.roadmap.dto.StepCompletionRequest;
import com.wedid.backend.roadmap.dto.TodoCreateRequest;
import com.wedid.backend.roadmap.dto.TodoResponse;
import com.wedid.backend.roadmap.dto.TodoUpdateRequest;
import com.wedid.backend.roadmap.service.RoadmapService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 로드맵 진행. 모두 로그인 필요(C-02, SecurityConfig의 나머지 API 인증 규칙).
 * <ul>
 *   <li>GET /api/v1/plans/me/roadmap: 준비 로드맵 전체 (단계별 할 일 · taskId 포함)</li>
 *   <li>POST /api/v1/plans/me/tasks: 할 일 직접 추가</li>
 *   <li>DELETE /api/v1/plans/me/tasks/{taskId}: 할 일 삭제 (기본 · 직접 추가 모두)</li>
 *   <li>PATCH /api/v1/plans/me/tasks/{taskId}: 할 일 완료 · 미완료, 담당 변경</li>
 *   <li>PATCH /api/v1/plans/me/roadmap/steps/{stepId}: 단계 완료 · 완료 취소 (완료 시 남은 할 일도 완료)</li>
 *   <li>PUT /api/v1/plans/me/contracts/{stepId}: 예식장 · 스드메 실제 계약 금액 입력 · 수정</li>
 *   <li>PUT /api/v1/plans/me/contracts/{stepId}/vendors/{slot}: 계약 업체 추가 · 수정 (실제 계약 금액을 업체 금액 합계로 맞춤)</li>
 *   <li>DELETE /api/v1/plans/me/contracts/{stepId}/vendors/{slot}: 계약 업체 삭제</li>
 *   <li>GET /api/v1/plans/me/budget-status: 남은 예산 판정</li>
 * </ul>
 */
@Tag(name = "로드맵")
@RestController
@RequestMapping("/api/v1/plans/me")
public class RoadmapController {

    private final RoadmapService roadmapService;

    public RoadmapController(RoadmapService roadmapService) {
        this.roadmapService = roadmapService;
    }

    @Operation(summary = "로드맵 조회", description = "로드맵 6단계와 단계별 할 일, 계약 업체, 멤버 정보 반환. 로그인 필요")
    @GetMapping("/roadmap")
    public RoadmapResponse getRoadmap(@AuthenticationPrincipal LoginUser loginUser) {
        return roadmapService.getRoadmap(loginUser.id());
    }

    @Operation(summary = "할 일 추가", description = "단계에 할 일 직접 추가. 제목은 앞뒤 공백 제거 후 1~30자, 담당 생략 시 나. 내 계획에 없는 단계면 404. 로그인 필요")
    @PostMapping("/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public TodoResponse createTodo(
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody TodoCreateRequest request
    ) {
        return roadmapService.createTodo(loginUser.id(), request);
    }

    @Operation(summary = "할 일 삭제", description = "기본 할 일과 직접 추가한 할 일 삭제. 내 계획에 없는 할 일이면 404. 로그인 필요")
    @DeleteMapping("/tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTodo(
            @AuthenticationPrincipal LoginUser loginUser,
            @PathVariable UUID taskId
    ) {
        roadmapService.deleteTodo(loginUser.id(), taskId);
    }

    @Operation(summary = "할 일 수정", description = "할 일 완료 여부와 담당 변경. 보낸 항목만 반영. 로그인 필요")
    @PatchMapping("/tasks/{taskId}")
    public TodoResponse updateTodo(
            @AuthenticationPrincipal LoginUser loginUser,
            @PathVariable UUID taskId,
            @Valid @RequestBody TodoUpdateRequest request
    ) {
        return roadmapService.updateTodo(loginUser.id(), taskId, request);
    }

    @Operation(summary = "단계 완료 처리", description = "단계 완료 또는 완료 취소. 단계 완료 시 남은 할 일도 모두 완료. 완료 취소 시 할 일은 그대로. 예식장, 스드메는 계약 금액 입력 후 완료 가능. 로그인 필요")
    @PatchMapping("/roadmap/steps/{stepId}")
    public RoadmapStepResponse updateStepCompletion(
            @AuthenticationPrincipal LoginUser loginUser,
            @PathVariable UUID stepId,
            @Valid @RequestBody StepCompletionRequest request
    ) {
        return roadmapService.updateStepCompletion(loginUser.id(), stepId, request.completed());
    }

    @Operation(summary = "실제 계약 금액 저장", description = "예식장, 스드메 단계의 계약 금액 입력 및 수정. "
            + "업체 금액 합계 직접 수정(패키지 할인 등)에도 사용, 이후 업체 금액 변경 시 합계로 다시 계산. 원 단위. 로그인 필요")
    @PutMapping("/contracts/{stepId}")
    public RoadmapStepResponse recordContractAmount(
            @AuthenticationPrincipal LoginUser loginUser,
            @PathVariable UUID stepId,
            @Valid @RequestBody ContractAmountRequest request
    ) {
        return roadmapService.recordContractAmount(loginUser.id(), stepId, request.actualAmount());
    }

    @Operation(summary = "계약 업체 저장", description = "단계의 계약 업체 추가 및 수정. 칸 정보 전체 덮어쓰기. "
            + "예식장 단계는 VENUE, 스드메 단계는 STUDIO · DRESS · MAKEUP만 가능, 다른 단계나 칸이면 400. "
            + "vendorId 지정 시 우리 DB 업체 이름 저장, 없는 업체나 유형이 다른 업체면 400. vendorId 생략 시 이름 필수. "
            + "업체 금액 변경 시 실제 계약 금액을 업체 금액 합계로 다시 계산, 금액 있는 업체가 없으면 완료 전 단계는 비움 · 완료한 단계는 유지. "
            + "이름 · 링크만 바꾸면 실제 계약 금액 유지. 합계가 9자리 만 원 초과면 400. 원 단위. 로그인 필요")
    @PutMapping("/contracts/{stepId}/vendors/{slot}")
    public ContractVendorSaveResponse saveContractVendor(
            @AuthenticationPrincipal LoginUser loginUser,
            @PathVariable UUID stepId,
            @Parameter(description = "계약 업체 칸", example = "STUDIO",
                    schema = @Schema(allowableValues = {"VENUE", "STUDIO", "DRESS", "MAKEUP"}))
            @PathVariable String slot,
            @Valid @RequestBody ContractVendorRequest request
    ) {
        return roadmapService.saveContractVendor(loginUser.id(), stepId, slot, request);
    }

    @Operation(summary = "계약 업체 삭제", description = "단계의 계약 업체 삭제. 칸이 비어 있으면 404. "
            + "금액 있는 업체를 지우면 실제 계약 금액을 남은 업체 금액 합계로 다시 계산. 로그인 필요")
    @DeleteMapping("/contracts/{stepId}/vendors/{slot}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteContractVendor(
            @AuthenticationPrincipal LoginUser loginUser,
            @PathVariable UUID stepId,
            @Parameter(description = "계약 업체 칸", example = "STUDIO",
                    schema = @Schema(allowableValues = {"VENUE", "STUDIO", "DRESS", "MAKEUP"}))
            @PathVariable String slot
    ) {
        roadmapService.deleteContractVendor(loginUser.id(), stepId, slot);
    }

    @Operation(summary = "예산 현황 조회", description = "쓴 금액, 남은 예산, 예산 판정 결과 반환. 로그인 필요")
    @GetMapping("/budget-status")
    public BudgetStatusResponse getBudgetStatus(@AuthenticationPrincipal LoginUser loginUser) {
        return roadmapService.getBudgetStatus(loginUser.id());
    }
}
