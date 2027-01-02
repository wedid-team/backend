
package com.wedid.backend.estimate.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "분위기")
@RestController
@RequestMapping("/api/v1")
public class MoodController {

    public record MoodResponse(
            String code,
            String name
    ) {}

    @Operation(summary = "분위기 선택지 조회", description = "예식장 필터에 쓰는 분위기 코드와 이름 반환")
    @GetMapping("/moods")
    public List<MoodResponse> getMoods() {
        return List.of(
                new MoodResponse("화사한", "화사한"),
                new MoodResponse("웅장한", "웅장한"),
                new MoodResponse("클래식", "클래식"),
                new MoodResponse("그리너리", "그리너리"),
                new MoodResponse("럭셔리", "럭셔리"),
                new MoodResponse("상관없어요", "상관없어요")
        );
    }
}
