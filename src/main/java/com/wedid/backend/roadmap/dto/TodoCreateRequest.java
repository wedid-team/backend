package com.wedid.backend.roadmap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * 할 일 직접 추가.
 *
 * @param stepId   할 일을 넣을 단계 (로드맵 조회 응답의 stepId)
 * @param title    할 일 제목. 앞뒤 공백을 지운 뒤 1~30자
 * @param assignee 담당(P-07), 요청한 사람 기준: ME(나) / PARTNER(짝꿍) / BOTH(함께) / UNASSIGNED(담당 없음).
 *                 생략하면 ME
 */
// 요청 전체 예시: stepId는 로드맵 조회 응답의 단계 ID로 바꿔 보낸다
@Schema(example = """
        {
          "stepId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
          "title": "웨딩홀 투어 일정 잡기",
          "assignee": "ME"
        }
        """)
public record TodoCreateRequest(
        @NotNull(message = "할 일을 넣을 단계를 선택해주세요.")
        UUID stepId,

        String title,

        @Pattern(regexp = "ME|PARTNER|BOTH|UNASSIGNED", message = "올바른 담당을 선택해주세요.")
        String assignee
) {

    public static final int TITLE_MAX_LENGTH = 30;

    /** 앞뒤 공백을 지운 뒤 1~30자. 글자 수는 문자(코드 포인트) 기준으로 센다. */
    @Schema(hidden = true)
    @AssertTrue(message = "할 일은 1~30자로 입력해주세요.")
    public boolean isValidTitle() {
        if (title == null) {
            return false;
        }
        String stripped = title.strip();
        int length = stripped.codePointCount(0, stripped.length());
        return length >= 1 && length <= TITLE_MAX_LENGTH;
    }

    /** 저장할 제목 (앞뒤 공백 제거) */
    public String normalizedTitle() {
        return title.strip();
    }
}
