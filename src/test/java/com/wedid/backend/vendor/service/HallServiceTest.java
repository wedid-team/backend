
package com.wedid.backend.vendor.service;

import com.wedid.backend.estimate.region.RegionRepository;
import com.wedid.backend.recommendation.repository.RecommendationRepository;
import com.wedid.backend.recommendation.service.RecommendationService;
import com.wedid.backend.vendor.entity.Hall;
import com.wedid.backend.vendor.entity.HallPriceDetail;
import com.wedid.backend.vendor.entity.PriceRecord;
import com.wedid.backend.vendor.entity.Vendor;
import com.wedid.backend.vendor.repository.HallPriceDetailRepository;
import com.wedid.backend.vendor.repository.HallRepository;
import com.wedid.backend.vendor.repository.PriceRecordRepository;
import com.wedid.backend.vendor.repository.VendorRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.wedid.backend.estimate.region.Region;
import java.util.Optional;

class HallServiceTest {

    @Test
    void incompletePriceRecordsShouldHaveReason() {
        HallRepository hallRepository = mock(HallRepository.class);
        VendorRepository vendorRepository = mock(VendorRepository.class);
        RecommendationRepository recommendationRepository =
                mock(RecommendationRepository.class);
        RecommendationService recommendationService =
                mock(RecommendationService.class);
        PriceRecordRepository priceRecordRepository =
                mock(PriceRecordRepository.class);
        HallPriceDetailRepository detailRepository =
                mock(HallPriceDetailRepository.class);
        RegionRepository regionRepository = mock(RegionRepository.class);

        HallService service = new HallService(
                hallRepository,
                vendorRepository,
                recommendationRepository,
                recommendationService,
                priceRecordRepository,
                detailRepository,
                regionRepository
        );

        Hall hall = mock(Hall.class);
        Vendor vendor = mock(Vendor.class);

        when(hall.getId()).thenReturn(1L);
        when(hall.getVendorId()).thenReturn(10L);
        when(vendor.getId()).thenReturn(10L);
        when(vendor.getName()).thenReturn("테스트 예식장");

        when(recommendationService.findHallPrices(
                eq("SEOUL_GANGNAM"), eq(100), eq(150), isNull()
        )).thenReturn(List.of());

        when(recommendationRepository
                .findInformationInsufficientHallIds("SEOUL_GANGNAM", 150))
                .thenReturn(List.of(1L));

        when(recommendationRepository
                .findPricePublishedHallIds("SEOUL_GANGNAM"))
                .thenReturn(List.of());

        when(hallRepository.findAllById(any()))
                .thenReturn(List.of(hall));

        when(vendorRepository.findAllById(any()))
                .thenReturn(List.of(vendor));

        PriceRecord recordA = mock(PriceRecord.class);
        PriceRecord recordB = mock(PriceRecord.class);

        when(recordA.getId()).thenReturn(101L);
        when(recordB.getId()).thenReturn(102L);

        when(priceRecordRepository.findByHallId(1L))
                .thenReturn(List.of(recordA, recordB));

        HallPriceDetail detailA = mock(HallPriceDetail.class);
        HallPriceDetail detailB = mock(HallPriceDetail.class);

        when(detailA.getPriceRecordId()).thenReturn(101L);
        when(detailB.getPriceRecordId()).thenReturn(102L);

        when(detailA.getCapacityMax()).thenReturn(200);
        when(detailB.getCapacityMax()).thenReturn(200);

        when(detailA.getGuaranteedGuests()).thenReturn(100);
        when(detailB.getGuaranteedGuests()).thenReturn(100);

        // 기록 A: 대관료만 존재
        when(detailA.getRentalMin())
                .thenReturn(BigDecimal.valueOf(3_000_000));
        when(detailA.getRentalMax())
                .thenReturn(BigDecimal.valueOf(3_000_000));

        // 기록 B: 식대만 존재
        when(detailB.getMealMin())
                .thenReturn(BigDecimal.valueOf(80_000));
        when(detailB.getMealMax())
                .thenReturn(BigDecimal.valueOf(80_000));

        when(recordA.getVatStatus()).thenReturn("INCLUDED");
        when(recordB.getVatStatus()).thenReturn("INCLUDED");

        when(detailRepository.findByPriceRecordIdIn(anyList()))
                .thenReturn(List.of(detailA, detailB));

        var result = service.getHalls(
                "SEOUL_GANGNAM",
                100,
                150,
                null,
                0,
                10,
                "recommended",
                null,
                Set.of(),
                "ALL",
                null
        );

        assertEquals(0, result.totalCount());
        assertEquals(1, result.insufficientCount());

        var insufficientHall = result.insufficientHalls().get(0);

        assertEquals("INSUFFICIENT",
                insufficientHall.informationStatus());

        assertTrue(insufficientHall.insufficientReasons()
                .contains("PRICE_INFORMATION_INCOMPLETE"));
    }
    @Test
    void shouldFilterHallsByHallTypeAndMood() {
        HallRepository hallRepository = mock(HallRepository.class);
        VendorRepository vendorRepository = mock(VendorRepository.class);
        RecommendationRepository recommendationRepository =
                mock(RecommendationRepository.class);
        RecommendationService recommendationService =
                mock(RecommendationService.class);
        PriceRecordRepository priceRecordRepository =
                mock(PriceRecordRepository.class);
        HallPriceDetailRepository detailRepository =
                mock(HallPriceDetailRepository.class);
        RegionRepository regionRepository = mock(RegionRepository.class);

        HallService service = new HallService(
                hallRepository,
                vendorRepository,
                recommendationRepository,
                recommendationService,
                priceRecordRepository,
                detailRepository,
                regionRepository
        );

        // 예식장 A: 호텔, 단독홀, 화사한
        Hall hallA = mock(Hall.class);
        Vendor vendorA = mock(Vendor.class);

        when(hallA.getId()).thenReturn(1L);
        when(hallA.getVendorId()).thenReturn(10L);
        when(vendorA.getId()).thenReturn(10L);
        when(vendorA.getName()).thenReturn("호텔 예식장");
        when(vendorA.getConceptTagsRaw())
                .thenReturn("호텔, 단독홀, 밝은홀");
        when(vendorA.getMoodTagsRaw()).thenReturn("화사한");

        // 예식장 B: 컨벤션, 웅장한
        Hall hallB = mock(Hall.class);
        Vendor vendorB = mock(Vendor.class);

        when(hallB.getId()).thenReturn(2L);
        when(hallB.getVendorId()).thenReturn(20L);
        when(vendorB.getId()).thenReturn(20L);
        when(vendorB.getName()).thenReturn("컨벤션 예식장");
        when(vendorB.getConceptTagsRaw())
                .thenReturn("컨벤션, 어두운홀");
        when(vendorB.getMoodTagsRaw()).thenReturn("웅장한");

        when(recommendationService.findHallPrices(
                eq("SEOUL_GANGNAM"), eq(100), eq(150), isNull()
        )).thenReturn(List.of());

        when(recommendationRepository
                .findInformationInsufficientHallIds("SEOUL_GANGNAM", 150))
                .thenReturn(List.of(1L, 2L));

        when(recommendationRepository
                .findPricePublishedHallIds("SEOUL_GANGNAM"))
                .thenReturn(List.of());

        when(hallRepository.findAllById(any()))
                .thenReturn(List.of(hallA, hallB));

        when(vendorRepository.findAllById(any()))
                .thenReturn(List.of(vendorA, vendorB));

        when(priceRecordRepository.findByHallId(anyLong()))
                .thenReturn(List.of());

        // 1. 홀 유형 미선택: 전체 조회
        var allResult = service.getHalls(
                "SEOUL_GANGNAM", 100, 150, null,
                0, 10, "recommended", null,
                Set.of(), "ALL", null
        );

        assertEquals(2, allResult.insufficientCount());

        // 2. 호텔 유형 필터
        var hotelResult = service.getHalls(
                "SEOUL_GANGNAM", 100, 150, null,
                0, 10, "recommended", null,
                Set.of(), "ALL", "호텔"
        );

        assertEquals(1, hotelResult.insufficientCount());

        var hotel = hotelResult.insufficientHalls().get(0);

        assertEquals(1L, hotel.hallId());
        assertEquals(List.of("호텔", "단독홀"), hotel.hallTypes());

        // 3. 한글 분위기 필터
        var moodResult = service.getHalls(
                "SEOUL_GANGNAM", 100, 150, null,
                0, 10, "recommended", null,
                Set.of("웅장한"), "ALL", null
        );

        assertEquals(1, moodResult.insufficientCount());
        assertEquals(2L,
                moodResult.insufficientHalls().get(0).hallId());

        // 4. 상관없어요 선택: 분위기 제한 없음
        var anyMoodResult = service.getHalls(
                "SEOUL_GANGNAM", 100, 150, null,
                0, 10, "recommended", null,
                Set.of("상관없어요"), "ALL", null
        );

        assertEquals(2, anyMoodResult.insufficientCount());

        // 5. 홀 유형과 분위기 동시 필터
        var combinedResult = service.getHalls(
                "SEOUL_GANGNAM", 100, 150, null,
                0, 10, "recommended", null,
                Set.of("화사한"), "ALL", "호텔"
        );

        assertEquals(1, combinedResult.insufficientCount());
        assertEquals(1L,
                combinedResult.insufficientHalls().get(0).hallId());

        // 6. 서로 일치하지 않는 필터
        var noMatchResult = service.getHalls(
                "SEOUL_GANGNAM", 100, 150, null,
                0, 10, "recommended", null,
                Set.of("웅장한"), "ALL", "호텔"
        );

        assertEquals(0, noMatchResult.insufficientCount());

        // 7. 지원하지 않는 홀 유형
        assertThrows(IllegalArgumentException.class, () ->
                service.getHalls(
                        "SEOUL_GANGNAM", 100, 150, null,
                        0, 10, "recommended", null,
                        Set.of(), "ALL", "기타"
                )
        );
    }
    @Test
    void shouldReturnPriceDetailsInDetailAndCompare() {
        HallRepository hallRepository = mock(HallRepository.class);
        VendorRepository vendorRepository = mock(VendorRepository.class);
        RecommendationRepository recommendationRepository =
                mock(RecommendationRepository.class);
        RecommendationService recommendationService =
                mock(RecommendationService.class);
        PriceRecordRepository priceRecordRepository =
                mock(PriceRecordRepository.class);
        HallPriceDetailRepository detailRepository =
                mock(HallPriceDetailRepository.class);
        RegionRepository regionRepository = mock(RegionRepository.class);

        HallService service = new HallService(
                hallRepository,
                vendorRepository,
                recommendationRepository,
                recommendationService,
                priceRecordRepository,
                detailRepository,
                regionRepository
        );

        // 예식장 기본 정보
        Hall hall = mock(Hall.class);
        Vendor vendor = mock(Vendor.class);
        Region region = mock(Region.class);

        when(hall.getId()).thenReturn(1L);
        when(hall.getVendorId()).thenReturn(10L);
        when(hall.getSourceHallName()).thenReturn("그랜드홀");

        when(vendor.getId()).thenReturn(10L);
        when(vendor.getName()).thenReturn("테스트 호텔");
        when(vendor.getRegionId()).thenReturn((short) 1);
        when(vendor.getConceptTagsRaw())
                .thenReturn("호텔, 단독홀, 밝은홀");
        when(vendor.getMoodTagsRaw()).thenReturn("화사한");

        when(region.getCode()).thenReturn("SEOUL_GANGNAM");

        when(hallRepository.findById(1L))
                .thenReturn(Optional.of(hall));
        when(vendorRepository.findById(10L))
                .thenReturn(Optional.of(vendor));
        when(regionRepository.findById((short) 1))
                .thenReturn(Optional.of(region));

        // 실제 계산에 사용된 가격 기록
        PriceRecord record = mock(PriceRecord.class);
        when(record.getId()).thenReturn(101L);
        when(record.getSourceDataset())
                .thenReturn("wedding_hall_prices");

        // 계산에 사용되지 않은 가격 기록
        PriceRecord unusedRecord = mock(PriceRecord.class);
        when(unusedRecord.getId()).thenReturn(102L);

        when(priceRecordRepository.findByHallId(1L))
                .thenReturn(List.of(record, unusedRecord));

        HallPriceDetail detail = mock(HallPriceDetail.class);

        when(detail.getPriceRecordId()).thenReturn(101L);
        when(detail.getCapacityMin()).thenReturn(100);
        when(detail.getCapacityMax()).thenReturn(300);
        when(detail.getGuaranteedGuests()).thenReturn(150);

        when(detail.getRentalMin())
                .thenReturn(BigDecimal.valueOf(3_000_000));
        when(detail.getRentalMax())
                .thenReturn(BigDecimal.valueOf(5_000_000));
        when(detail.getMealMin())
                .thenReturn(BigDecimal.valueOf(80_000));
        when(detail.getMealMax())
                .thenReturn(BigDecimal.valueOf(100_000));

        // 선택되지 않은 가격이 응답에 섞이지 않는지 검증
        HallPriceDetail unusedDetail = mock(HallPriceDetail.class);

        when(unusedDetail.getPriceRecordId()).thenReturn(102L);
        when(unusedDetail.getGuaranteedGuests()).thenReturn(250);
        when(unusedDetail.getRentalMin())
                .thenReturn(BigDecimal.valueOf(1_000_000));
        when(unusedDetail.getRentalMax())
                .thenReturn(BigDecimal.valueOf(10_000_000));
        when(unusedDetail.getMealMin())
                .thenReturn(BigDecimal.valueOf(50_000));
        when(unusedDetail.getMealMax())
                .thenReturn(BigDecimal.valueOf(200_000));

        when(detailRepository.findByPriceRecordIdIn(anyList()))
                .thenReturn(List.of(detail, unusedDetail));

        // 기존 예상 비용 계산 결과
        var hallPrice = new RecommendationService.HallPriceResult(
                1L,
                BigDecimal.valueOf(15_000_000),
                BigDecimal.valueOf(20_000_000),
                150,
                150,
                false,
                150,
                List.of(101L)
        );

        when(recommendationService.findHallPrices(
                eq("SEOUL_GANGNAM"),
                eq(100),
                eq(150),
                isNull()
        )).thenReturn(List.of(hallPrice));

        // 1. 상세 API 검증
        var result = service.getHallDetail(
                1L, 100, 150, null
        );

        assertEquals(3_000_000L, result.rentalMinPrice());
        assertEquals(5_000_000L, result.rentalMaxPrice());

        assertEquals(80_000L, result.mealMinPrice());
        assertEquals(100_000L, result.mealMaxPrice());

        assertEquals(150, result.guaranteedGuests());

        assertEquals(
                List.of("호텔", "단독홀"),
                result.hallTypes()
        );

        assertEquals(15_000_000L, result.estimatedMinPrice());
        assertEquals(20_000_000L, result.estimatedMaxPrice());

        assertEquals(1, result.priceSources().size());
        assertEquals(101L,
                result.priceSources().get(0).priceRecordId());

        // 2. 비교 API 검증
        var compareResult = service.compareHalls(
                List.of(1L), 100, 150, null
        );

        assertEquals(1, compareResult.selectedCount());
        assertEquals(3, compareResult.maxSelectable());

        var comparedHall = compareResult.halls().get(0);

        assertEquals(3_000_000L, comparedHall.rentalMinPrice());
        assertEquals(5_000_000L, comparedHall.rentalMaxPrice());

        assertEquals(80_000L, comparedHall.mealMinPrice());
        assertEquals(100_000L, comparedHall.mealMaxPrice());

        assertEquals(150, comparedHall.guaranteedGuests());
        assertEquals(List.of("호텔", "단독홀"),
                comparedHall.hallTypes());
    }
}
