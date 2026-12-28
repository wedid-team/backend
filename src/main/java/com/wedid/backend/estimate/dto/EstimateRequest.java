
package com.wedid.backend.estimate.dto;

import com.wedid.backend.estimate.region.KnownRegion;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;
import java.util.Set;

// 요청 전체 예시: MONTH일 때 weddingDate를 같이 보내면 400이라 넣지 않는다
@Schema(example = """
        {
          "regionCode": "SEOUL_GANGNAM",
          "guestRangeCode": "FROM_150_TO_200",
          "weddingDateType": "MONTH",
          "weddingYear": 2027,
          "weddingMonth": 10,
          "budget": 30000000
        }
        """)
public record EstimateRequest(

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

        @PositiveOrZero
        Long budget
) {

    public enum WeddingDateType {
        EXACT, MONTH, UNDECIDED
    }

    private static final Set<String> GUEST_RANGES = Set.of(
            "UNDER_100", "FROM_100_TO_150",
            "FROM_150_TO_200", "FROM_200_TO_250",
            "FROM_250_TO_300", "OVER_300",
            "UNDECIDED"
    );

    @Schema(hidden = true)
    @AssertTrue(message = "올바른 하객 수를 선택해주세요.")
    public boolean isValidGuestRange() {
        return guestRangeCode == null
                || GUEST_RANGES.contains(guestRangeCode);
    }

    @Schema(hidden = true)
    @AssertTrue(message = "예식 시기 입력을 확인해주세요.")
    public boolean isValidWeddingDate() {
        if (weddingDateType == null) return true;

        return switch (weddingDateType) {
            case EXACT ->
                    weddingDate != null
                            && weddingYear == null
                            && weddingMonth == null;

            case MONTH ->
                    weddingDate == null
                            && weddingYear != null
                            && weddingMonth != null
                            && weddingMonth >= 1
                            && weddingMonth <= 12;

            case UNDECIDED ->
                    weddingDate == null
                            && weddingYear == null
                            && weddingMonth == null;
        };
    }
}
