package com.wedid.backend.favorite.controller;

import com.wedid.backend.auth.web.LoginUser;
import com.wedid.backend.favorite.dto.FavoriteVendorsResponse;
import com.wedid.backend.favorite.service.FavoriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관심 업체(하트). 모두 로그인 필요(SecurityConfig의 나머지 API 인증 규칙).
 * 회원별로 저장하며 짝꿍과 공유하지 않는다. 계획이 없어도 되고, 계획 삭제 · 짝꿍 연결 해제 후에도 남는다.
 * <ul>
 *   <li>PUT /api/v1/favorites/{vendorId}: 관심 업체 저장</li>
 *   <li>DELETE /api/v1/favorites/{vendorId}: 관심 업체 해제</li>
 *   <li>GET /api/v1/favorites: 내 관심 업체 ID 목록</li>
 * </ul>
 */
@Tag(name = "관심 업체")
@RestController
@RequestMapping("/api/v1/favorites")
public class FavoriteController {

    private final FavoriteService favoriteService;

    public FavoriteController(FavoriteService favoriteService) {
        this.favoriteService = favoriteService;
    }

    @Operation(summary = "관심 업체 저장", description = "업체를 내 관심 업체로 저장. 이미 저장한 업체여도 204. "
            + "예식장, 스튜디오, 드레스, 메이크업 업체만 가능, 없는 업체면 404. "
            + "짝꿍과 공유하지 않고 계획 없이도 저장 가능. 로그인 필요")
    @PutMapping("/{vendorId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(
            @AuthenticationPrincipal LoginUser loginUser,
            @Parameter(description = "업체 ID. 예식장이면 hallId가 아니라 vendorId", example = "12")
            @PathVariable long vendorId
    ) {
        favoriteService.save(loginUser.id(), vendorId);
    }

    @Operation(summary = "관심 업체 해제", description = "내 관심 업체에서 삭제. 저장하지 않은 업체여도 204. 로그인 필요")
    @DeleteMapping("/{vendorId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal LoginUser loginUser,
            @Parameter(description = "업체 ID. 예식장이면 hallId가 아니라 vendorId", example = "12")
            @PathVariable long vendorId
    ) {
        favoriteService.delete(loginUser.id(), vendorId);
    }

    @Operation(summary = "관심 업체 목록 조회", description = "내 관심 업체 ID를 최근 저장한 순으로 반환. "
            + "예식장도 hallId가 아니라 vendorId. 없으면 빈 목록. "
            + "유형 지정 시 해당 유형만, 잘못된 유형은 400. 로그인 필요")
    @GetMapping
    public FavoriteVendorsResponse getFavorites(
            @AuthenticationPrincipal LoginUser loginUser,
            @Parameter(description = "업체 유형. 생략하면 전체", example = "STUDIO",
                    schema = @Schema(allowableValues = {"WEDDING_HALL", "STUDIO", "DRESS", "MAKEUP"}))
            @RequestParam(required = false) String category
    ) {
        return favoriteService.getVendorIds(loginUser.id(), category);
    }
}
