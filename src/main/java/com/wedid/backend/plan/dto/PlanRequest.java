package com.wedid.backend.plan.dto;

import com.wedid.backend.estimate.dto.EstimateRequest;
import com.wedid.backend.estimate.dto.EstimateRequest.WeddingDateType;
import com.wedid.backend.estimate.region.KnownRegion;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.Set;

/**
 * 계획 저장 · 덮어쓰기 요청.
 * 조건 필드는 예상 비용 계산 요청(EstimateRequest)과 같은 코드를 쓴다.
 *
 * @param budget      예식장 + 스드메 예산, 원 단위. 미입력은 null (E-05 · E-06)
 * @param sdmBandCode 스드메 예산대. 생략하면 새 계획은 정책 기본값,
 *                    기존 계획은 지금 예산대를 유지
 */
// 요청 전체 예시: MONTH일 때 weddingDate를 같이 보내면 400이라 넣지 않는다
@Schema(example = """
        {
          "regionCode": "SEOUL_GANGNAM",
          "guestRangeCode": "FROM_150_TO_200",
          "weddingDateType": "MONTH",
          "weddingYear": 2027,
          "weddingMonth": 10,
          "budget": 30000000,
          "sdmBandCode": "STANDARD"
        }
        """)
public record PlanRequest(
        @NotBlank
        @KnownRegion
        String regionCode,

        @NotBlank
        String guestRangeCode,

        @NotNull
        WeddingDateType weddingDateType,

        LocalDate weddingDate,
        Integer weddingYear,
        Integer weddingMonth,

        Long budget,

        String sdmBandCode
) {

    public static final long BUDGET_MIN = 1_000_000L;
    public static final long BUDGET_MAX = 9_999_999_990_000L;
    public static final long BUDGET_UNIT = 10_000L;

    private static final Set<String> SDM_BAND_CODES =
            Set.of("BASIC", "STANDARD", "PREMIUM", "LUXURY");

    /** 지역 · 하객 수 · 예식 시기 검증은 예상 비용 계산과 같은 규칙을 쓴다. */
    public EstimateRequest toEstimateConditions() {
        return new EstimateRequest(
                regionCode, guestRangeCode, weddingDateType,
                weddingDate, weddingYear, weddingMonth,
                budget
        );
    }

    @Schema(hidden = true)
    @AssertTrue(message = "올바른 하객 수를 선택해주세요.")
    public boolean isValidGuestRange() {
        return toEstimateConditions().isValidGuestRange();
    }

    @Schema(hidden = true)
    @AssertTrue(message = "예식 시기 입력을 확인해주세요.")
    public boolean isValidWeddingDate() {
        return toEstimateConditions().isValidWeddingDate();
    }

    @Schema(hidden = true)
    @AssertTrue(message = "예산은 100만 원 이상, 만 원 단위로 9자리까지 입력해 주세요")
    public boolean isValidBudget() {
        return budget == null
                || (budget >= BUDGET_MIN
                && budget <= BUDGET_MAX
                && budget % BUDGET_UNIT == 0);
    }

    @Schema(hidden = true)
    @AssertTrue(message = "올바른 스드메 예산대를 선택해주세요.")
    public boolean isValidSdmBandCode() {
        return sdmBandCode == null
                || SDM_BAND_CODES.contains(sdmBandCode);
    }
}
