package com.wedid.backend.sdm.dto;

import com.wedid.backend.sdm.dto.SdmCombinationsResponse.PriceRange;
import com.wedid.backend.sdm.dto.SdmCombinationsResponse.Source;
import com.wedid.backend.sdm.dto.SdmVendorSummary.MarketPrice;

import java.math.BigDecimal;
import java.util.List;

/**
 * 스드메 업체 상세. 목록 항목({@link SdmVendorSummary})과 같은 값에 연락처 · 메모 · 가격 출처 · 비슷한 업체를 더한다.
 *
 * @param favorite       내 관심 업체인지 (짝꿍 것은 포함하지 않는다)
 * @param phone          전화번호. 수집 데이터에 없으면 null
 * @param notes          원본 메모. 없으면 null
 * @param sources        단품가 출처 (대행사 · 참가격 게시판 URL · 자료 기준). 가격이 없으면 빈 목록
 * @param similarVendors 같은 유형 · 같은 지역에서 최저 단품가가 가까운 업체 최대 3곳.
 *                       이 업체의 가격이나 지역을 모르면 빈 목록
 */
public record SdmVendorDetailResponse(
        long vendorId,
        String category,
        String name,
        String sigungu,
        String address,
        String regionCode,
        String productType,
        BigDecimal basePrice,
        BigDecimal minPrice,
        PriceRange priceRange,
        Integer publicAgencyCount,
        String officialUrl,
        boolean pricePublished,
        List<String> recommendedTypes,
        String imageUrl,
        MarketPrice marketPrice,
        boolean favorite,
        String phone,
        String notes,
        List<Source> sources,
        List<SdmVendorSummary> similarVendors
) {
}
