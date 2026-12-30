package com.wedid.backend.sdm.service;

import java.util.Set;

/**
 * 스드메 업체 지역. 스드메 원본에는 권역 열이 없어 vendors.region_id가 비어 있으므로 시도 · 시군구 원문으로 나눈다.
 * <ul>
 *   <li>서울(강남) SEOUL_GANGNAM: 서울 강남구 · 서초구 · 송파구. 예식장 데이터의 "강남" 권역과 같은 범위다.</li>
 *   <li>서울(강남외) SEOUL_OTHER: 그 밖의 서울 구</li>
 *   <li>경기도 GYEONGGI: 경기</li>
 *   <li>시도가 없거나, 서울인데 구가 없거나, 세 권역 밖(인천 · 강원 등)이면 지역을 알 수 없다(null). 추측하지 않는다.</li>
 * </ul>
 */
final class SdmVendorRegions {

    static final String SEOUL_GANGNAM = "SEOUL_GANGNAM";
    static final String SEOUL_OTHER = "SEOUL_OTHER";
    static final String GYEONGGI = "GYEONGGI";

    private static final Set<String> GANGNAM_DISTRICTS = Set.of("강남구", "서초구", "송파구");

    private SdmVendorRegions() {
    }

    static String codeOf(String sido, String sigungu) {
        String province = blankToNull(sido);
        if (province == null) {
            return null;
        }
        if (province.startsWith("서울")) {
            String district = blankToNull(sigungu);
            if (district == null) {
                return null;
            }
            return GANGNAM_DISTRICTS.contains(district) ? SEOUL_GANGNAM : SEOUL_OTHER;
        }
        if (province.startsWith("경기")) {
            return GYEONGGI;
        }
        return null;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
