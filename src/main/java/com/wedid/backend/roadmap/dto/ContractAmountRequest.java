package com.wedid.backend.roadmap.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 실제 계약 금액 입력 · 수정(원 단위). 1만 원 이상, 만 원 단위로 9자리까지.
 * 완료한 단계도 고칠 수 있다(R-04).
 */
public record ContractAmountRequest(
        @NotNull(message = "실제 계약 금액을 입력해주세요.")
        @Min(value = ContractAmountRequest.AMOUNT_MIN, message = "1만 원 이상으로 입력해 주세요")
        @Max(value = ContractAmountRequest.AMOUNT_MAX, message = "금액은 9자리까지 입력해 주세요")
        Long actualAmount
) {

    public static final long AMOUNT_MIN = 10_000L;
    /** 999,999,999만 원 */
    public static final long AMOUNT_MAX = 9_999_999_990_000L;
}