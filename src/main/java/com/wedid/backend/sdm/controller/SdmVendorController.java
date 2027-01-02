package com.wedid.backend.sdm.controller;

import com.wedid.backend.auth.web.LoginUser;
import com.wedid.backend.sdm.dto.SdmVendorCompareResponse;
import com.wedid.backend.sdm.dto.SdmVendorDetailResponse;
import com.wedid.backend.sdm.dto.SdmVendorListResponse;
import com.wedid.backend.sdm.service.SdmVendorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 스드메 업체 목록 · 상세 · 비교. 모두 로그인 필요(SecurityConfig의 나머지 API 인증 규칙).
 * <ul>
 *   <li>GET /api/v1/sdm/vendors: 유형별 업체 목록. 가격 없는 업체는 insufficientVendors로 따로</li>
 *   <li>GET /api/v1/sdm/vendors/{vendorId}: 업체 상세 · 비슷한 업체</li>
 *   <li>GET /api/v1/sdm/vendors/compare?vendorIds=: 같은 유형 1~3곳 비교</li>
 * </ul>
 */
@Tag(name = "스드메")
@RestController
@RequestMapping("/api/v1/sdm/vendors")
public class SdmVendorController {

    private final SdmVendorService sdmVendorService;

    public SdmVendorController(SdmVendorService sdmVendorService) {
        this.sdmVendorService = sdmVendorService;
    }

    @Operation(summary = "스드메 업체 목록 조회", description = "유형별 업체와 최저 단품가, 단품가 범위, 추천 조합 유형, 관심 업체 여부 반환. "
            + "예산대로 업체를 거르지 않고 추천순 정렬에만 사용. 가격 없는 업체는 같은 지역 시세와 함께 별도 목록. 로그인 필요")
    @GetMapping
    public SdmVendorListResponse getVendors(
            @AuthenticationPrincipal LoginUser loginUser,
            @Parameter(description = "업체 유형", example = "STUDIO",
                    schema = @Schema(allowableValues = {"STUDIO", "DRESS", "MAKEUP"}))
            @RequestParam String category,
            @Parameter(description = "지역 코드. 생략하면 전체 지역", example = "SEOUL_GANGNAM")
            @RequestParam(required = false) String regionCode,
            @Parameter(description = "예산대 코드. 생략하면 내 계획의 예산대, 계획이 없으면 기본값", example = "STANDARD",
                    schema = @Schema(allowableValues = {"BASIC", "STANDARD", "PREMIUM", "LUXURY"}))
            @RequestParam(required = false) String tier,
            @Parameter(description = "가격 공개 필터. PUBLISHED면 가격 없는 업체 목록을 비움", example = "ALL",
                    schema = @Schema(allowableValues = {"ALL", "PUBLISHED"}))
            @RequestParam(defaultValue = "ALL") String priceVisibility,
            @Parameter(description = "true면 내 관심 업체만 (가격 없는 업체 목록 포함). 개수와 페이지도 거른 결과 기준, "
                    + "시세와 추천 조합 유형은 전체 업체 기준", example = "false")
            @RequestParam(defaultValue = "false") boolean favoriteOnly,
            @Parameter(description = "정렬. RECOMMENDED는 추천 조합 업체 먼저, 나머지는 기본가 낮은 순", example = "RECOMMENDED",
                    schema = @Schema(allowableValues = {"RECOMMENDED", "PRICE_ASC", "PRICE_DESC"}))
            @RequestParam(defaultValue = "RECOMMENDED") String sort,
            @Parameter(description = "페이지 (0부터)", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "페이지 크기 (1~100)", example = "10")
            @RequestParam(defaultValue = "10") int size
    ) {
        return sdmVendorService.getVendors(
                loginUser.id(), category, regionCode, tier, priceVisibility, favoriteOnly, sort, page, size);
    }

    @Operation(summary = "스드메 업체 비교", description = "같은 유형 업체 1~3곳의 상세 정보와 관심 업체 여부를 요청한 순서대로 반환. "
            + "3곳 초과 · 유형 혼합은 400. 로그인 필요")
    @GetMapping("/compare")
    public SdmVendorCompareResponse compare(
            @AuthenticationPrincipal LoginUser loginUser,
            @Parameter(description = "비교할 업체 ID 1~3개 (쉼표로 구분)", example = "12,34,56")
            @RequestParam List<Long> vendorIds,
            @Parameter(description = "예산대 코드 (추천 조합 유형 표시용). 생략하면 내 계획의 예산대", example = "STANDARD")
            @RequestParam(required = false) String tier
    ) {
        return sdmVendorService.compare(loginUser.id(), vendorIds, tier);
    }

    @Operation(summary = "스드메 업체 상세 조회", description = "업체 정보, 연락처, 가격 출처, 관심 업체 여부, 같은 지역의 비슷한 업체 최대 3곳 반환. "
            + "없는 업체나 예식장이면 404. 로그인 필요")
    @GetMapping("/{vendorId}")
    public SdmVendorDetailResponse getVendor(
            @AuthenticationPrincipal LoginUser loginUser,
            @Parameter(description = "스드메 업체 ID", example = "12")
            @PathVariable long vendorId,
            @Parameter(description = "예산대 코드 (추천 조합 유형 표시용). 생략하면 내 계획의 예산대", example = "STANDARD")
            @RequestParam(required = false) String tier
    ) {
        return sdmVendorService.getVendor(loginUser.id(), vendorId, tier);
    }
}
