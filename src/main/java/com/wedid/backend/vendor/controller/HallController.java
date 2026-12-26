package com.wedid.backend.vendor.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.wedid.backend.vendor.dto.HallListResponse;
import com.wedid.backend.vendor.service.HallService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

import java.util.Set;
import com.wedid.backend.vendor.dto.HallDetailResponse;

import com.wedid.backend.vendor.dto.HallCompareResponse;
import java.util.List;
import com.wedid.backend.vendor.dto.MarketPriceResponse;

@Tag(name = "예식장")
@RestController
@RequestMapping("/api/v1/halls")
public class HallController {

    private final HallService hallService;

    public HallController(HallService hallService) {
        this.hallService = hallService;
    }

    @Operation(summary = "예식장 목록 조회", description = "조건에 맞는 예식장 목록 반환. 정보 부족 업체는 별도 목록으로 구분. 로그인 필요")
    @GetMapping
    public HallListResponse getHalls(
            @RequestParam String regionCode,
            @RequestParam int minGuests,
            @RequestParam int maxGuests,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate weddingDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(required = false) Long userBudget,
            @RequestParam(required = false) Set<String> preferredMoods,
            @RequestParam(required = false) Set<String> moodFilters,
            @RequestParam(defaultValue = "ALL") String priceVisibility



    ) {



        return hallService.getHalls(
                regionCode,
                minGuests,
                maxGuests,
                weddingDate,
                page,
                size,
                sort,
                userBudget,
                preferredMoods,
                moodFilters,
                priceVisibility
        );



    }
    @Operation(summary = "예식장 상세 조회", description = "예식장 한 곳의 기본 정보, 주소(지도 표시용), 예상 비용 반환. 로그인 필요")
    @GetMapping("/{id}")
    public HallDetailResponse getHallDetail(
            @PathVariable Long id,
            @RequestParam int minGuests,
            @RequestParam int maxGuests,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate weddingDate
    ) {
        return hallService.getHallDetail(
                id, minGuests, maxGuests, weddingDate
        );
    }

    @Operation(summary = "예식장 비교", description = "선택한 예식장 최대 3곳의 정보 반환. 로그인 필요")
    @GetMapping("/compare")
    public HallCompareResponse compareHalls(
            @RequestParam List<Long> hallIds,
            @RequestParam int minGuests,
            @RequestParam int maxGuests,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate weddingDate
    ) {
        return hallService.compareHalls(
                hallIds,
                minGuests,
                maxGuests,
                weddingDate
        );
    }

    @Operation(summary = "지역 예식장 시세 조회", description = "같은 지역, 하객 수 기준 시세 범위와 중앙값 반환. 로그인 필요")
    @GetMapping("/market-price")
    public MarketPriceResponse getMarketPrice(
            @RequestParam String regionCode,
            @RequestParam int minGuests,
            @RequestParam int maxGuests,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate weddingDate
    ) {
        return hallService.getMarketPrice(
                regionCode,
                minGuests,
                maxGuests,
                weddingDate
        );
    }


}
