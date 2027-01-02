package com.wedid.backend.sdm.dto;

import com.wedid.backend.sdm.dto.SdmCombinationsResponse.PriceRange;

import java.math.BigDecimal;
import java.util.List;

/**
 * 스드메 업체 목록의 업체 하나. 금액은 원 단위. 데이터에 없는 값은 null.
 *
 * @param sigungu           시군구 원문 (예: 강남구)
 * @param regionCode        시도 · 시군구로 나눈 지역 (SEOUL_GANGNAM · SEOUL_OTHER · GYEONGGI). 알 수 없으면 null
 * @param productType       단품가 기준 대표 구성 (스튜디오 촬영, 드레스 · 메이크업 본식+촬영)
 * @param basePrice         업체 기본가 (조합 합계에 쓰는 값). 가격이 없으면 null
 * @param minPrice          최저 단품가 (대표 구성 가격 행의 최저). 가격이 없으면 null
 * @param priceRange        단품가 범위 (대표 구성 가격 행의 최저 ~ 최고). 가격이 없으면 null
 * @param publicAgencyCount 이 업체 가격을 공개한 대행사 수
 * @param officialUrl       업체 공식 채널. 수집 데이터에 없으면 null
 * @param pricePublished    대표 구성 공개 가격이 있는지
 * @param recommendedTypes  이 업체가 들어간 추천 조합 유형 (VALUE · BALANCED · PREMIUM 순). 없으면 null
 * @param imageUrl          대표 이미지. 수집 데이터가 없어 지금은 null
 * @param marketPrice       가격이 없는 업체에만: 같은 유형 · 같은 지역 공개 업체 최저 단품가의 가운데 50% 범위
 * @param favorite          내 관심 업체인지 (짝꿍 것은 포함하지 않는다)
 */
public record SdmVendorSummary(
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
        boolean favorite
) {

    /**
     * 시세: 같은 유형 · 같은 지역에서 가격을 공개한 업체들의 최저 단품가 하위 25% ~ 75% 지점.
     * 지역을 알 수 없거나 비교할 공개 업체가 없으면 시세 자체가 null이다.
     *
     * @param vendorCount 시세를 낸 공개 업체 수
     */
    public record MarketPrice(BigDecimal min, BigDecimal max, int vendorCount) {
    }
}
