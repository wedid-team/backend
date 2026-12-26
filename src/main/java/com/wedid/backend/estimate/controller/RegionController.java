package com.wedid.backend.estimate.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.wedid.backend.estimate.region.Region;
import com.wedid.backend.estimate.region.RegionRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 선택 가능한 결혼 지역. DB regions 테이블에 있는 지역만 sort_order 순으로 돌려준다.
 * (견적·계획 저장은 regions에서 지역을 찾으므로, 목록도 같은 곳에서 읽어야 고른 지역이 항상 저장된다)
 */
@Tag(name = "지역")
@RestController
@RequestMapping("/api/v1")
public class RegionController {

    public record RegionResponse(String code, String name) {}

    private final RegionRepository regionRepository;

    public RegionController(RegionRepository regionRepository) {
        this.regionRepository = regionRepository;
    }

    @Operation(summary = "지역 선택지 조회", description = "선택 가능한 지역의 코드와 이름 반환")
    @GetMapping("/regions")
    public List<RegionResponse> getRegions() {
        return regionRepository.findAllByOrderBySortOrderAsc().stream()
                .map(region -> new RegionResponse(region.getCode(), region.getName()))
                .toList();
    }
}
