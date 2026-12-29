package com.wedid.backend.sdm.dto;

import java.util.List;

/**
 * 스드메 업체 비교 (HallCompareResponse와 같은 구조). 업체는 요청한 순서대로.
 *
 * @param category 비교한 업체의 유형 (같은 유형끼리만 비교한다)
 */
public record SdmVendorCompareResponse(
        int selectedCount,
        int maxSelectable,
        String category,
        List<SdmVendorDetailResponse> vendors
) {
}
