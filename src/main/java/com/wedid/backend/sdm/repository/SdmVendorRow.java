package com.wedid.backend.sdm.repository;

/**
 * 스드메 업체 원본 정보 한 줄 (vendors, source_dataset = 'sdm_vendors'). 데이터에 없는 값은 null.
 *
 * @param sido              시도 원문 (예: 서울)
 * @param sigungu           시군구 원문 (예: 강남구)
 * @param sourceAgencyCount 원본의 공개 대행사 수
 */
public record SdmVendorRow(
        long id,
        String name,
        String category,
        String sido,
        String sigungu,
        String address,
        String phone,
        String notes,
        String officialUrl,
        Integer sourceAgencyCount
) {
}
