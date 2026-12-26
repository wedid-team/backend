package com.wedid.backend.invitation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.wedid.backend.auth.web.LoginUser;
import com.wedid.backend.invitation.dto.InvitationAcceptRequest;
import com.wedid.backend.invitation.dto.InvitationAcceptResponse;
import com.wedid.backend.invitation.dto.InvitationCreateResponse;
import com.wedid.backend.invitation.dto.InvitationPreviewResponse;
import com.wedid.backend.invitation.service.InvitationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 짝꿍 초대.
 * <ul>
 *   <li>POST /api/v1/invitations: 초대 링크 발급 (로그인 필요, C-02)</li>
 *   <li>GET /api/v1/invitations/{token}: 링크 상태 확인. 로그인 없이 열 수 있고, 로그인했으면 내 계획 상태도 준다</li>
 *   <li>POST /api/v1/invitations/{token}/accept: 합류 (로그인 필요)</li>
 * </ul>
 */
@Tag(name = "짝꿍 초대")
@RestController
@RequestMapping("/api/v1/invitations")
public class InvitationController {

    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @Operation(summary = "초대 링크 생성", description = "짝꿍 초대용 토큰 발급. 7일 동안 유효. 로그인 필요")
    @PostMapping
    public ResponseEntity<InvitationCreateResponse> create(@AuthenticationPrincipal LoginUser loginUser) {
        return ResponseEntity.status(HttpStatus.CREATED).body(invitationService.create(loginUser.id()));
    }

    @Operation(summary = "초대 링크 확인", description = "링크 상태와 초대한 사람 이름 반환. 비로그인 조회 가능")
    @GetMapping("/{token}")
    public InvitationPreviewResponse preview(
            @PathVariable String token,
            @AuthenticationPrincipal LoginUser loginUser
    ) {
        return invitationService.preview(token, loginUser == null ? null : loginUser.id());
    }

    @Operation(summary = "초대 수락", description = "초대받은 계획에 짝꿍으로 합류. 기존 계획이 있으면 삭제 동의 필요. 로그인 필요")
    @PostMapping("/{token}/accept")
    public InvitationAcceptResponse accept(
            @PathVariable String token,
            @AuthenticationPrincipal LoginUser loginUser,
            @RequestBody(required = false) InvitationAcceptRequest request
    ) {
        boolean replaceMyPlan = request != null && request.confirmsReplace();
        return invitationService.accept(token, loginUser.id(), replaceMyPlan);
    }
}
