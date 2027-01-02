package com.wedid.backend.roadmap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.regex.Pattern;

/**
 * 계약 업체 추가 · 수정. 칸의 업체 정보를 통째로 덮어쓴다(보내지 않은 금액 · 링크는 지운다).
 *
 * @param vendorId 우리 DB 업체 ID(예식장 목록의 vendorId, 스드메 업체 목록의 vendorId). 직접 입력하면 생략
 * @param name     업체 이름. vendorId가 없으면 필수, 앞뒤 공백을 지운 뒤 1~50자. vendorId가 있으면 무시하고 DB 이름을 저장
 * @param amount   계약 금액(원 단위). 생략 가능. 1만 원 이상, 만 원 단위 9자리까지(실제 계약 금액과 같은 한도)
 * @param link     업체 링크. 생략 가능. http:// 또는 https:// 주소, 앞뒤 공백을 지운 뒤 500자까지. 빈 문자열은 생략과 같다
 */
// 요청 전체 예시: 직접 입력한 업체. 우리 DB 업체를 고르면 vendorId만 보내도 된다
@Schema(example = """
        {
          "vendorId": null,
          "name": "하늘스튜디오",
          "amount": 3500000,
          "link": "https://www.instagram.com/example_studio"
        }
        """)
public record ContractVendorRequest(
        Long vendorId,

        String name,

        @Min(value = ContractAmountRequest.AMOUNT_MIN, message = "1만 원 이상으로 입력해 주세요")
        @Max(value = ContractAmountRequest.AMOUNT_MAX, message = "금액은 9자리까지 입력해 주세요")
        Long amount,

        String link
) {

    public static final int NAME_MAX_LENGTH = 50;
    public static final int LINK_MAX_LENGTH = 500;

    /** http(s)://뒤에 호스트가 있고 공백이 없는 주소 */
    private static final Pattern HTTP_URL = Pattern.compile("(?i)https?://[^\\s/?#]+\\S*");

    /** vendorId가 없으면 앞뒤 공백을 지운 뒤 1~50자. 글자 수는 문자(코드 포인트) 기준으로 센다. */
    @Schema(hidden = true)
    @AssertTrue(message = "업체 이름은 1~50자로 입력해주세요.")
    public boolean isValidName() {
        if (vendorId != null) {
            return true;
        }
        if (name == null) {
            return false;
        }
        int length = codePoints(name.strip());
        return length >= 1 && length <= NAME_MAX_LENGTH;
    }

    @Schema(hidden = true)
    @AssertTrue(message = "링크는 500자까지 입력해주세요.")
    public boolean isValidLinkLength() {
        String normalized = normalizedLink();
        return normalized == null || codePoints(normalized) <= LINK_MAX_LENGTH;
    }

    @Schema(hidden = true)
    @AssertTrue(message = "링크는 http:// 또는 https://로 시작하는 주소로 입력해주세요.")
    public boolean isValidLinkFormat() {
        String normalized = normalizedLink();
        return normalized == null || HTTP_URL.matcher(normalized).matches();
    }

    /** 직접 입력한 이름 (앞뒤 공백 제거). vendorId가 있으면 쓰지 않는다 */
    public String normalizedName() {
        return name == null ? null : name.strip();
    }

    /** 저장할 링크 (앞뒤 공백 제거). 비어 있으면 null */
    public String normalizedLink() {
        if (link == null || link.isBlank()) {
            return null;
        }
        return link.strip();
    }

    private static int codePoints(String value) {
        return value.codePointCount(0, value.length());
    }
}
