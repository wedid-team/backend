package com.wedid.backend.sdm.dto;

import java.util.List;

/**
 * 스드메 업체 목록 (HallListResponse와 같은 구조).
 *
 * @param tier              RECOMMENDED 정렬 · 추천 조합 유형에 쓴 예산대
 * @param vendors           가격이 있는 업체. 정렬 · 페이지 적용
 * @param insufficientVendors 가격이 없는 업체. 이름순, 페이지 없이 전부. priceVisibility=PUBLISHED면 빈 목록
 * @param totalCount        가격이 있는 업체 수 (페이지 전)
 * @param insufficientCount 가격이 없는 업체 수
 *                          (favoriteOnly=true면 목록 · 개수 · 페이지 모두 내 관심 업체로 거른 결과 기준)
 */
public record SdmVendorListResponse(
        String tier,
        List<SdmVendorSummary> vendors,
        List<SdmVendorSummary> insufficientVendors,
        int totalCount,
        int insufficientCount,
        int page,
        int size,
        int totalPages,
        boolean hasNext
) {
}
