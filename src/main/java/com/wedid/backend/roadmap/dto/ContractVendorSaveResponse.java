package com.wedid.backend.roadmap.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * 계약 업체 저장 결과. 금액은 원 단위.
 *
 * @param actualAmount   저장 후 단계의 실제 계약 금액. 업체 금액이 바뀌면 업체 금액 합계로 다시 맞춘 값이고,
 *                       이름 · 링크만 바꿨으면 그대로다. 없으면 null
 * @param contractVendor 저장한 계약 업체
 */
public record ContractVendorSaveResponse(
        UUID stepId,
        BigDecimal actualAmount,
        ContractVendorResponse contractVendor
) {
}
