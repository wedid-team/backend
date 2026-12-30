package com.wedid.backend.roadmap.dto;

import com.wedid.backend.roadmap.entity.PlanContractVendor;

import java.math.BigDecimal;

/**
 * 단계에 저장한 계약 업체. 금액은 원 단위.
 *
 * @param slot     VENUE(예식장 단계) / STUDIO · DRESS · MAKEUP(스드메 단계)
 * @param vendorId 우리 DB 업체를 고른 경우만. 직접 입력한 업체는 null
 * @param name     업체 이름. vendorId가 있으면 저장할 때의 DB 업체 이름
 * @param amount   계약 금액. 입력하지 않았으면 null
 * @param link     업체 링크. 입력하지 않았으면 null
 */
public record ContractVendorResponse(
        String slot,
        Long vendorId,
        String name,
        BigDecimal amount,
        String link
) {

    public static ContractVendorResponse from(PlanContractVendor vendor) {
        return new ContractVendorResponse(
                vendor.getSlot().name(),
                vendor.getVendorId(),
                vendor.getName(),
                vendor.getAmount(),
                vendor.getLink());
    }
}
