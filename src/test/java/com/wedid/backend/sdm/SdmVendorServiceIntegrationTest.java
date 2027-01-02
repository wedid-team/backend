package com.wedid.backend.sdm;

import com.wedid.backend.estimate.dto.EstimateRequest.WeddingDateType;
import com.wedid.backend.estimate.dto.HallCostEstimate;
import com.wedid.backend.estimate.service.EstimateService;
import com.wedid.backend.favorite.repository.FavoriteVendorRepository;
import com.wedid.backend.favorite.service.FavoriteService;
import com.wedid.backend.plan.dto.PlanRequest;
import com.wedid.backend.plan.service.PlanEstimateRecorder;
import com.wedid.backend.plan.service.PlanPolicyResolver;
import com.wedid.backend.plan.service.PlanService;
import com.wedid.backend.sdm.dto.SdmCombinationsResponse;
import com.wedid.backend.sdm.dto.SdmVendorCompareResponse;
import com.wedid.backend.sdm.dto.SdmVendorDetailResponse;
import com.wedid.backend.sdm.dto.SdmVendorListResponse;
import com.wedid.backend.sdm.dto.SdmVendorSummary;
import com.wedid.backend.sdm.dto.SdmVendorSummary.MarketPrice;
import com.wedid.backend.sdm.repository.SdmBasePriceRepository;
import com.wedid.backend.sdm.repository.SdmVendorRepository;
import com.wedid.backend.sdm.service.SdmEstimateCalculator;
import com.wedid.backend.sdm.service.SdmService;
import com.wedid.backend.sdm.service.SdmVendorNotFoundException;
import com.wedid.backend.sdm.service.SdmVendorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 로컬 PostgreSQL에 대해 스드메 업체 목록 · 상세 · 비교를 검증한다.
 * 가격은 실제 XLSX에서 옮긴 sdm-fixture.sql, 지역 · 가격 없는 업체 · 예식장은 sdm-vendor-fixture.sql,
 * 예산대 경계는 테스트 전용 250 · 350 · 450만 원(plan-active-policy-fixture.sql). 기대값은 같은 규칙을 SQL로 따로 계산했다.
 * 로컬 DB에 실제 스드메 데이터가 있으면 업체가 섞여 기대값과 달라진다(SdmServiceIntegrationTest와 같다). 각 테스트는 롤백된다.
 * 관심 업체는 FavoriteService로 저장한다(다른 회원 것도 함께 넣어 섞이지 않는지 본다).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SdmVendorService.class, SdmVendorRepository.class, SdmService.class, SdmEstimateCalculator.class,
        SdmBasePriceRepository.class, PlanPolicyResolver.class, PlanService.class, PlanEstimateRecorder.class,
        FavoriteService.class, FavoriteVendorRepository.class,
        SdmVendorServiceIntegrationTest.TestConfig.class})
@Sql({"/sql/plan-fixture.sql", "/sql/plan-active-policy-fixture.sql", "/sql/sdm-fixture.sql", "/sql/sdm-vendor-fixture.sql"})
class SdmVendorServiceIntegrationTest {

    static final UUID GROOM = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-0000000000a3");

    // 스튜디오 (가격 있음): 최저 단품가 · 기본가 · 지역
    static final long LE_AN = 990001;          // 106만 · 125만 · 서울(강남)
    static final long LAURA = 990002;          // 118만 · 139만 · 서울(강남)
    static final long BOUGAINVILLEA = 990003;  // 143만 · 152.75만 · 서울(강남)
    static final long ILD_HANNAM = 990004;     // 165만 · 184.25만 · 서울(강남외) 용산구
    static final long EVE_ROSE = 990005;       // 170만 · 262.5만 · 경기 (sdm-vendor-fixture에서 옮김)
    // 스튜디오 (가격 없음)
    static final long GARAM = 990091;          // 서울(강남) 서초구, 리허설 가격만 있음
    static final long NABI = 990092;           // 지역 모름
    static final long DAON = 990093;           // 경기
    // 드레스
    static final long POLARIS = 990006;
    static final long GANA_DRESS = 990094;     // 가격 없음, 서울(강남)
    // 예식장
    static final long WEDDING_HALL = 990095;

    @TestConfiguration
    static class TestConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-11-24T03:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired
    private SdmVendorService sdmVendorService;

    @Autowired
    private SdmService sdmService;

    @Autowired
    private PlanService planService;

    @Autowired
    private FavoriteService favoriteService;

    @MockitoSpyBean
    private FavoriteVendorRepository favoriteVendorRepository;

    @MockitoBean
    private EstimateService estimateService;

    @BeforeEach
    void setUp() {
        when(estimateService.calculateHallCostEstimate(any())).thenReturn(Optional.of(new HallCostEstimate(
                new BigDecimal("20000000"), new BigDecimal("30000000"), "HALL_DATA", null, null, null, 12)));
    }

    // ---- 정렬 ----

    @Test
    void 추천순은_추천_조합_업체를_실속형_균형형_프리미엄형_순서로_맨_위에_두고_나머지는_기본가_낮은_순이다() {
        SdmVendorListResponse premium = list("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);

        assertThat(premium.tier()).isEqualTo("PREMIUM");
        assertThat(ids(premium.vendors())).containsExactly(ILD_HANNAM, LAURA, LE_AN, BOUGAINVILLEA, EVE_ROSE);
        assertThat(premium.vendors()).extracting(SdmVendorSummary::recommendedTypes)
                .containsExactly(List.of("VALUE"), List.of("BALANCED"), List.of("PREMIUM"), null, null);

        // 예산대가 바뀌면 추천 업체와 순서만 바뀐다 (STANDARD 조합: 실속형 르안, 균형형 로라)
        SdmVendorListResponse standard = list("STUDIO", null, "STANDARD", "ALL", "RECOMMENDED", 0, 10);
        assertThat(ids(standard.vendors())).containsExactly(LE_AN, LAURA, BOUGAINVILLEA, ILD_HANNAM, EVE_ROSE);
    }

    @Test
    void 가격순은_최저_단품가_순이다() {
        SdmVendorListResponse asc = list("STUDIO", null, "PREMIUM", "ALL", "PRICE_ASC", 0, 10);
        SdmVendorListResponse desc = list("STUDIO", null, "PREMIUM", "ALL", "PRICE_DESC", 0, 10);

        assertThat(ids(asc.vendors())).containsExactly(LE_AN, LAURA, BOUGAINVILLEA, ILD_HANNAM, EVE_ROSE);
        assertThat(asc.vendors()).extracting(v -> v.minPrice().longValueExact())
                .containsExactly(1_060_000L, 1_180_000L, 1_430_000L, 1_650_000L, 1_700_000L);
        assertThat(ids(desc.vendors())).containsExactly(EVE_ROSE, ILD_HANNAM, BOUGAINVILLEA, LAURA, LE_AN);
        // 추천 조합 유형은 정렬과 상관없이 표시한다
        assertThat(asc.vendors()).filteredOn(v -> v.vendorId() == ILD_HANNAM).singleElement()
                .extracting(SdmVendorSummary::recommendedTypes).isEqualTo(List.of("VALUE"));
    }

    @Test
    void 업체_항목은_단품가와_범위_공개_대행사_수를_조합과_같은_기준으로_준다() {
        SdmVendorSummary ildHannam = list("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10).vendors().get(0);
        SdmCombinationsResponse.Item inCombination = sdmService.getCombinations(GROOM, "PREMIUM")
                .combinations().get(0).items().get(0);

        assertThat(ildHannam.vendorId()).isEqualTo(inCombination.vendorId());
        assertThat(ildHannam.category()).isEqualTo("STUDIO");
        assertThat(ildHannam.name()).isEqualTo("일드한남");
        assertThat(ildHannam.sigungu()).isEqualTo("용산구");
        assertThat(ildHannam.address()).isEqualTo("서울 용산구 이태원로55길 43-8 1층");
        assertThat(ildHannam.regionCode()).isEqualTo("SEOUL_OTHER");
        assertThat(ildHannam.productType()).isEqualTo("촬영");
        assertThat(ildHannam.basePrice()).isEqualByComparingTo(inCombination.basePrice()).isEqualByComparingTo("1842500");
        assertThat(ildHannam.minPrice()).isEqualByComparingTo("1650000");
        assertThat(ildHannam.priceRange()).isEqualTo(inCombination.priceRange());
        assertThat(ildHannam.publicAgencyCount()).isEqualTo(inCombination.publicAgencyCount()).isEqualTo(5);
        assertThat(ildHannam.officialUrl()).isNull();
        assertThat(ildHannam.pricePublished()).isTrue();
        assertThat(ildHannam.imageUrl()).isNull();
        assertThat(ildHannam.marketPrice()).isNull();
    }

    // ---- 추천 조합 · 예산대 ----

    @Test
    void 추천_업체는_예산대마다_조합_API와_같다() {
        for (String tier : List.of("BASIC", "STANDARD", "PREMIUM", "LUXURY")) {
            Map<Long, List<String>> fromCombinations = new HashMap<>();
            sdmService.getCombinations(GROOM, tier).combinations().forEach(combination ->
                    combination.items().forEach(item -> fromCombinations
                            .computeIfAbsent(item.vendorId(), id -> new java.util.ArrayList<>()).add(combination.type())));

            Map<Long, List<String>> fromList = new HashMap<>();
            for (String category : List.of("STUDIO", "DRESS", "MAKEUP")) {
                list(category, null, tier, "ALL", "RECOMMENDED", 0, 100).vendors().stream()
                        .filter(v -> v.recommendedTypes() != null)
                        .forEach(v -> fromList.put(v.vendorId(), v.recommendedTypes()));
            }
            assertThat(fromList).as(tier).isEqualTo(fromCombinations);
        }
    }

    @Test
    void 예산대로_업체를_거르지_않는다() {
        for (String tier : List.of("BASIC", "STANDARD", "PREMIUM", "LUXURY")) {
            SdmVendorListResponse response = list("STUDIO", null, tier, "ALL", "RECOMMENDED", 0, 10);
            assertThat(response.totalCount()).as(tier).isEqualTo(5);
            assertThat(response.insufficientCount()).as(tier).isEqualTo(3);
        }
        // BASIC은 예산대 안 조합이 없어 추천 업체가 없다
        assertThat(list("STUDIO", null, "BASIC", "ALL", "RECOMMENDED", 0, 10).vendors())
                .extracting(SdmVendorSummary::recommendedTypes).containsOnlyNulls();
    }

    @Test
    void 예산대를_보내지_않으면_계획의_예산대_계획이_없으면_정책_기본값을_쓴다() {
        assertThat(list("STUDIO", null, null, "ALL", "RECOMMENDED", 0, 10).tier()).isEqualTo("STANDARD");

        planService.create(GROOM, new PlanRequest("PLAN_TEST_REGION", "FROM_150_TO_200", WeddingDateType.EXACT,
                LocalDate.of(2027, 10, 9), null, null, 30_000_000L, "PREMIUM"));
        SdmVendorListResponse response = list("STUDIO", null, null, "ALL", "RECOMMENDED", 0, 10);
        assertThat(response.tier()).isEqualTo("PREMIUM");
        assertThat(ids(response.vendors())).startsWith(ILD_HANNAM, LAURA, LE_AN);
    }

    // ---- 필터 ----

    @Test
    void 지역을_고르면_그_지역_업체만_주고_지역에_안_맞는_추천_업체도_빼고_지역을_모르는_업체도_뺀다() {
        SdmVendorListResponse gangnam = list("STUDIO", "SEOUL_GANGNAM", "PREMIUM", "ALL", "RECOMMENDED", 0, 10);
        // 실속형 일드한남(용산구)은 서울(강남외)라 빠진다
        assertThat(ids(gangnam.vendors())).containsExactly(LAURA, LE_AN, BOUGAINVILLEA);
        assertThat(ids(gangnam.insufficientVendors())).containsExactly(GARAM);

        assertThat(ids(list("STUDIO", "SEOUL_OTHER", "PREMIUM", "ALL", "RECOMMENDED", 0, 10).vendors()))
                .containsExactly(ILD_HANNAM);
        SdmVendorListResponse gyeonggi = list("STUDIO", "GYEONGGI", "PREMIUM", "ALL", "RECOMMENDED", 0, 10);
        assertThat(ids(gyeonggi.vendors())).containsExactly(EVE_ROSE);
        assertThat(ids(gyeonggi.insufficientVendors())).containsExactly(DAON);
    }

    @Test
    void 가격_공개_업체만_고르면_가격_없는_업체_목록을_비운다() {
        SdmVendorListResponse published = list("STUDIO", null, "PREMIUM", "PUBLISHED", "RECOMMENDED", 0, 10);

        assertThat(published.totalCount()).isEqualTo(5);
        assertThat(published.vendors()).extracting(SdmVendorSummary::pricePublished).containsOnly(true);
        assertThat(published.insufficientVendors()).isEmpty();
        assertThat(published.insufficientCount()).isZero();
    }

    // ---- 가격 없는 업체 ----

    @Test
    void 가격_없는_업체는_이름순_별도_목록에_같은_유형_같은_지역_시세와_함께_준다() {
        SdmVendorListResponse response = list("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);

        // 리허설 가격만 있는 가람스냅도 대표 구성 가격이 없어 가격 없는 업체다
        assertThat(ids(response.insufficientVendors())).containsExactly(GARAM, NABI, DAON);
        assertThat(response.insufficientCount()).isEqualTo(3);
        assertThat(ids(response.vendors())).doesNotContain(GARAM, NABI, DAON);

        SdmVendorSummary garam = response.insufficientVendors().get(0);
        assertThat(garam.pricePublished()).isFalse();
        assertThat(garam.basePrice()).isNull();
        assertThat(garam.minPrice()).isNull();
        assertThat(garam.priceRange()).isNull();
        assertThat(garam.recommendedTypes()).isNull();
        assertThat(garam.regionCode()).isEqualTo("SEOUL_GANGNAM");
        assertThat(garam.publicAgencyCount()).isEqualTo(1);
        // 서울(강남) 공개 스튜디오 최저 단품가 106만 · 118만 · 143만의 하위 25% ~ 75% 지점
        assertThat(garam.marketPrice()).isEqualTo(new MarketPrice(new BigDecimal("1060000"), new BigDecimal("1180000"), 3));

        // 지역을 모르면 시세도 없다
        SdmVendorSummary nabi = response.insufficientVendors().get(1);
        assertThat(nabi.regionCode()).isNull();
        assertThat(nabi.sigungu()).isNull();
        assertThat(nabi.marketPrice()).isNull();

        // 경기 공개 스튜디오는 이브로제하우스 하나
        assertThat(response.insufficientVendors().get(2).marketPrice())
                .isEqualTo(new MarketPrice(new BigDecimal("1700000"), new BigDecimal("1700000"), 1));

        // 드레스: 서울(강남) 공개 드레스 5곳 (100만 · 118만 · 135만 · 185만 · 300만)
        SdmVendorSummary ganaDress = list("DRESS", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10)
                .insufficientVendors().get(0);
        assertThat(ganaDress.vendorId()).isEqualTo(GANA_DRESS);
        assertThat(ganaDress.marketPrice()).isEqualTo(new MarketPrice(new BigDecimal("1180000"), new BigDecimal("1850000"), 5));
    }

    // ---- 페이지 ----

    @Test
    void 가격_있는_업체만_페이지로_나누고_가격_없는_업체는_매번_전부_준다() {
        SdmVendorListResponse first = list("STUDIO", null, "PREMIUM", "ALL", "PRICE_ASC", 0, 2);
        SdmVendorListResponse last = list("STUDIO", null, "PREMIUM", "ALL", "PRICE_ASC", 2, 2);
        SdmVendorListResponse beyond = list("STUDIO", null, "PREMIUM", "ALL", "PRICE_ASC", 3, 2);

        assertThat(ids(first.vendors())).containsExactly(LE_AN, LAURA);
        assertThat(first.totalCount()).isEqualTo(5);
        assertThat(first.totalPages()).isEqualTo(3);
        assertThat(first.hasNext()).isTrue();
        assertThat(first.page()).isZero();
        assertThat(first.size()).isEqualTo(2);
        assertThat(first.insufficientVendors()).hasSize(3);

        assertThat(ids(last.vendors())).containsExactly(EVE_ROSE);
        assertThat(last.hasNext()).isFalse();
        assertThat(beyond.vendors()).isEmpty();
        assertThat(beyond.hasNext()).isFalse();
    }

    // ---- 잘못된 요청 ----

    @Test
    void 없는_유형_지역_예산대_정렬_가격_필터_페이지는_400이다() {
        assertThatThrownBy(() -> list("WEDDING_HALL", null, null, "ALL", "RECOMMENDED", 0, 10))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("STUDIO, DRESS, MAKEUP");
        assertThatThrownBy(() -> list("STUDIO", "BUSAN", null, "ALL", "RECOMMENDED", 0, 10))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("지역을 찾을 수 없어요");
        assertThatThrownBy(() -> list("STUDIO", null, "GOLD", "ALL", "RECOMMENDED", 0, 10))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("스드메 예산대를 찾을 수 없어요");
        assertThatThrownBy(() -> list("STUDIO", null, null, "ALL", "NAME", 0, 10))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("정렬은");
        assertThatThrownBy(() -> list("STUDIO", null, null, "UNPUBLISHED", "RECOMMENDED", 0, 10))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("가격 공개 필터는");
        assertThatThrownBy(() -> list("STUDIO", null, null, "ALL", "RECOMMENDED", -1, 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> list("STUDIO", null, null, "ALL", "RECOMMENDED", 0, 101))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 상세 ----

    @Test
    void 상세는_연락처_메모_가격_출처와_같은_지역에서_최저_단품가가_가까운_업체를_준다() {
        SdmVendorDetailResponse leAn = sdmVendorService.getVendor(GROOM, LE_AN, "PREMIUM");

        assertThat(leAn.name()).isEqualTo("르안");
        assertThat(leAn.minPrice()).isEqualByComparingTo("1060000");
        assertThat(leAn.recommendedTypes()).containsExactly("PREMIUM");
        assertThat(leAn.phone()).isEqualTo("02-0000-0001");
        assertThat(leAn.notes()).isEqualTo("테스트 메모");
        assertThat(leAn.sources()).isNotEmpty();
        assertThat(leAn.sources()).allSatisfy(source -> assertThat(source.sourceUrl()).startsWith("https://www.price.go.kr/"));
        // 같은 서울(강남) 스튜디오 중 공개 업체: 로라(12만 차이) · 부겐빌리아(37만 차이). 가격 없는 가람스냅 · 다른 지역은 빼고
        assertThat(ids(leAn.similarVendors())).containsExactly(LAURA, BOUGAINVILLEA);

        assertThat(ids(sdmVendorService.getVendor(GROOM, BOUGAINVILLEA, "PREMIUM").similarVendors()))
                .containsExactly(LAURA, LE_AN);
        // 다른 지역에 같은 유형 공개 업체가 없으면 빈 목록
        assertThat(sdmVendorService.getVendor(GROOM, EVE_ROSE, "PREMIUM").similarVendors()).isEmpty();
    }

    @Test
    void 가격_없는_업체_상세는_시세를_주고_비슷한_업체와_가격_출처는_비운다() {
        SdmVendorDetailResponse garam = sdmVendorService.getVendor(GROOM, GARAM, null);

        assertThat(garam.pricePublished()).isFalse();
        assertThat(garam.minPrice()).isNull();
        assertThat(garam.marketPrice()).isEqualTo(new MarketPrice(new BigDecimal("1060000"), new BigDecimal("1180000"), 3));
        assertThat(garam.sources()).isEmpty();
        assertThat(garam.similarVendors()).isEmpty();
        assertThat(garam.phone()).isNull();
        assertThat(garam.notes()).isNull();
    }

    @Test
    void 없는_업체나_예식장_상세는_404다() {
        for (long id : List.of(999_999L, WEDDING_HALL)) {
            assertThatThrownBy(() -> sdmVendorService.getVendor(GROOM, id, null))
                    .isInstanceOf(SdmVendorNotFoundException.class)
                    .hasMessage("스드메 업체를 찾을 수 없어요.");
        }
    }

    // ---- 비교 ----

    @Test
    void 비교는_같은_유형_업체를_요청한_순서대로_준다() {
        SdmVendorCompareResponse response = sdmVendorService.compare(GROOM, List.of(BOUGAINVILLEA, GARAM, LE_AN), "PREMIUM");

        assertThat(response.selectedCount()).isEqualTo(3);
        assertThat(response.maxSelectable()).isEqualTo(3);
        assertThat(response.category()).isEqualTo("STUDIO");
        assertThat(response.vendors()).extracting(SdmVendorDetailResponse::vendorId)
                .containsExactly(BOUGAINVILLEA, GARAM, LE_AN);
        assertThat(response.vendors().get(1).marketPrice()).isNotNull();
    }

    @Test
    void 비교는_1곳에서_3곳까지_같은_유형끼리만_할_수_있다() {
        assertThatThrownBy(() -> sdmVendorService.compare(GROOM, List.of(LE_AN, LAURA, BOUGAINVILLEA, ILD_HANNAM), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("비교할 업체는 1~3곳을 골라 주세요.");
        assertThatThrownBy(() -> sdmVendorService.compare(GROOM, List.of(), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sdmVendorService.compare(GROOM, List.of(LE_AN, POLARIS), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("같은 유형의 업체끼리만 비교할 수 있어요.");
        assertThatThrownBy(() -> sdmVendorService.compare(GROOM, List.of(LE_AN, LE_AN), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("같은 업체를 두 번 고를 수 없어요.");
        assertThatThrownBy(() -> sdmVendorService.compare(GROOM, List.of(LE_AN, WEDDING_HALL), null))
                .isInstanceOf(SdmVendorNotFoundException.class);

        assertThat(sdmVendorService.compare(GROOM, List.of(POLARIS), null).vendors()).hasSize(1);
    }

    // ---- 관심 업체 ----

    @Test
    void 관심_업체만_보면_가격_있는_업체와_가격_없는_업체_모두_내_관심_업체만_주고_개수와_페이지도_거른_결과_기준이다() {
        saveFavorites(GROOM, LE_AN, BOUGAINVILLEA, EVE_ROSE, GARAM, NABI, POLARIS, WEDDING_HALL);
        saveFavorites(STRANGER, LAURA, ILD_HANNAM, DAON);

        SdmVendorListResponse first = favoriteList("STUDIO", null, "PREMIUM", "ALL", "PRICE_ASC", 0, 2);
        assertThat(ids(first.vendors())).containsExactly(LE_AN, BOUGAINVILLEA);
        assertThat(first.totalCount()).isEqualTo(3);
        assertThat(first.totalPages()).isEqualTo(2);
        assertThat(first.hasNext()).isTrue();
        assertThat(ids(first.insufficientVendors())).containsExactly(GARAM, NABI);
        assertThat(first.insufficientCount()).isEqualTo(2);
        assertThat(first.vendors()).extracting(SdmVendorSummary::favorite).containsOnly(true);
        assertThat(first.insufficientVendors()).extracting(SdmVendorSummary::favorite).containsOnly(true);

        SdmVendorListResponse second = favoriteList("STUDIO", null, "PREMIUM", "ALL", "PRICE_ASC", 1, 2);
        assertThat(ids(second.vendors())).containsExactly(EVE_ROSE);
        assertThat(second.hasNext()).isFalse();
        assertThat(ids(second.insufficientVendors())).containsExactly(GARAM, NABI);

        // 드레스: 관심 업체 폴라리스만, 관심 업체가 아닌 가격 없는 가나드레스는 빠진다
        SdmVendorListResponse dress = favoriteList("DRESS", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);
        assertThat(ids(dress.vendors())).containsExactly(POLARIS);
        assertThat(dress.totalCount()).isEqualTo(1);
        assertThat(dress.insufficientVendors()).isEmpty();
        assertThat(dress.insufficientCount()).isZero();
    }

    @Test
    void 가격_없는_관심_업체만_있으면_가격_있는_목록은_비고_가격_없는_목록에만_나온다() {
        saveFavorites(GROOM, GARAM);

        SdmVendorListResponse response = favoriteList("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);

        assertThat(response.vendors()).isEmpty();
        assertThat(response.totalCount()).isZero();
        assertThat(response.totalPages()).isZero();
        assertThat(response.hasNext()).isFalse();
        assertThat(ids(response.insufficientVendors())).containsExactly(GARAM);
        assertThat(response.insufficientVendors().get(0).favorite()).isTrue();
        assertThat(response.insufficientVendors().get(0).marketPrice()).isNotNull();
        // 가격 공개 필터를 같이 쓰면 가격 없는 관심 업체도 빠진다
        SdmVendorListResponse published = favoriteList("STUDIO", null, "PREMIUM", "PUBLISHED", "RECOMMENDED", 0, 10);
        assertThat(published.vendors()).isEmpty();
        assertThat(published.insufficientVendors()).isEmpty();
    }

    @Test
    void 관심_업체가_없으면_관심_업체만_보기는_빈_목록이다() {
        saveFavorites(STRANGER, LE_AN, GARAM);

        SdmVendorListResponse response = favoriteList("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);

        assertThat(response.tier()).isEqualTo("PREMIUM");
        assertThat(response.vendors()).isEmpty();
        assertThat(response.insufficientVendors()).isEmpty();
        assertThat(response.totalCount()).isZero();
        assertThat(response.insufficientCount()).isZero();
        assertThat(response.totalPages()).isZero();
        assertThat(response.hasNext()).isFalse();
    }

    @Test
    void 관심_업체만_보기는_지역_가격_공개_필터와_함께_쓸_수_있다() {
        saveFavorites(GROOM, LE_AN, BOUGAINVILLEA, ILD_HANNAM, EVE_ROSE, GARAM, NABI, DAON);

        // 서울(강남): 일드한남(용산구) · 이브로제하우스(경기) · 다온(경기) · 지역 모르는 나비는 빠진다
        SdmVendorListResponse gangnam = favoriteList("STUDIO", "SEOUL_GANGNAM", "PREMIUM", "ALL", "PRICE_ASC", 0, 10);
        assertThat(ids(gangnam.vendors())).containsExactly(LE_AN, BOUGAINVILLEA);
        assertThat(gangnam.totalCount()).isEqualTo(2);
        assertThat(ids(gangnam.insufficientVendors())).containsExactly(GARAM);

        // 가격 공개만: 가격 없는 관심 업체 목록을 비운다
        SdmVendorListResponse published = favoriteList("STUDIO", null, "PREMIUM", "PUBLISHED", "PRICE_ASC", 0, 10);
        assertThat(ids(published.vendors())).containsExactly(LE_AN, BOUGAINVILLEA, ILD_HANNAM, EVE_ROSE);
        assertThat(published.insufficientVendors()).isEmpty();
        assertThat(published.insufficientCount()).isZero();

        // 지역 + 가격 공개 + 페이지
        SdmVendorListResponse gyeonggi = favoriteList("STUDIO", "GYEONGGI", "PREMIUM", "PUBLISHED", "PRICE_ASC", 0, 1);
        assertThat(ids(gyeonggi.vendors())).containsExactly(EVE_ROSE);
        assertThat(gyeonggi.totalCount()).isEqualTo(1);
        assertThat(gyeonggi.totalPages()).isEqualTo(1);
        assertThat(gyeonggi.hasNext()).isFalse();
    }

    @Test
    void 관심_업체만_봐도_시세와_추천_조합_유형과_정렬은_거르기_전_전체_업체_기준이다() {
        // 추천 조합(PREMIUM): 실속형 일드한남 · 균형형 로라 · 프리미엄형 르안. 르안과 부겐빌리아 · 가람스냅만 관심 업체
        saveFavorites(GROOM, BOUGAINVILLEA, LE_AN, GARAM);

        SdmVendorListResponse all = list("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);
        SdmVendorListResponse favorites = favoriteList("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);

        assertThat(favorites.tier()).isEqualTo(all.tier());
        assertThat(ids(favorites.vendors())).containsExactly(LE_AN, BOUGAINVILLEA);
        assertThat(favorites.vendors().get(0).recommendedTypes()).containsExactly("PREMIUM");
        // 업체 항목은 전체 목록과 똑같다 (시세는 관심 업체가 아닌 로라까지 포함한 106만 · 118만 · 143만 기준)
        assertThat(favorites.vendors()).containsExactlyElementsOf(
                all.vendors().stream().filter(v -> v.vendorId() == LE_AN || v.vendorId() == BOUGAINVILLEA).toList());
        assertThat(favorites.insufficientVendors()).containsExactlyElementsOf(
                all.insufficientVendors().stream().filter(v -> v.vendorId() == GARAM).toList());
        assertThat(favorites.insufficientVendors().get(0).marketPrice())
                .isEqualTo(new MarketPrice(new BigDecimal("1060000"), new BigDecimal("1180000"), 3));
    }

    @Test
    void 목록_상세_비교_비슷한_업체에_내_관심_업체_여부를_준다() {
        saveFavorites(GROOM, LAURA, GARAM);
        saveFavorites(STRANGER, LE_AN, BOUGAINVILLEA);

        SdmVendorListResponse list = list("STUDIO", null, "PREMIUM", "ALL", "PRICE_ASC", 0, 10);
        assertThat(list.vendors()).filteredOn(SdmVendorSummary::favorite).extracting(SdmVendorSummary::vendorId)
                .containsExactly(LAURA);
        assertThat(list.insufficientVendors()).filteredOn(SdmVendorSummary::favorite)
                .extracting(SdmVendorSummary::vendorId).containsExactly(GARAM);

        SdmVendorDetailResponse leAn = sdmVendorService.getVendor(GROOM, LE_AN, "PREMIUM");
        assertThat(leAn.favorite()).isFalse();
        assertThat(ids(leAn.similarVendors())).containsExactly(LAURA, BOUGAINVILLEA);
        assertThat(leAn.similarVendors()).extracting(SdmVendorSummary::favorite).containsExactly(true, false);
        assertThat(sdmVendorService.getVendor(GROOM, LAURA, "PREMIUM").favorite()).isTrue();
        assertThat(sdmVendorService.getVendor(GROOM, GARAM, null).favorite()).isTrue();

        SdmVendorCompareResponse compare = sdmVendorService.compare(GROOM, List.of(BOUGAINVILLEA, GARAM, LAURA), null);
        assertThat(compare.vendors()).extracting(SdmVendorDetailResponse::favorite).containsExactly(false, true, true);

        // 다른 회원에게는 그 회원의 관심 업체만 표시한다
        assertThat(sdmVendorService.getVendor(STRANGER, LE_AN, "PREMIUM").favorite()).isTrue();
        assertThat(sdmVendorService.getVendor(STRANGER, LAURA, "PREMIUM").favorite()).isFalse();
    }

    @Test
    void 관심_업체는_요청마다_한_번에_읽는다() {
        saveFavorites(GROOM, LE_AN, LAURA);
        clearInvocations(favoriteVendorRepository);

        list("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);
        verify(favoriteVendorRepository, times(1)).findVendorIdSet(GROOM);

        clearInvocations(favoriteVendorRepository);
        favoriteList("STUDIO", null, "PREMIUM", "ALL", "RECOMMENDED", 0, 10);
        verify(favoriteVendorRepository, times(1)).findVendorIdSet(GROOM);

        // 상세: 비슷한 업체까지 포함해 한 번
        clearInvocations(favoriteVendorRepository);
        sdmVendorService.getVendor(GROOM, LE_AN, "PREMIUM");
        verify(favoriteVendorRepository, times(1)).findVendorIdSet(GROOM);

        // 비교: 3곳과 각 업체의 비슷한 업체까지 포함해 한 번
        clearInvocations(favoriteVendorRepository);
        sdmVendorService.compare(GROOM, List.of(LE_AN, LAURA, BOUGAINVILLEA), "PREMIUM");
        verify(favoriteVendorRepository, times(1)).findVendorIdSet(GROOM);
    }

    private SdmVendorListResponse list(String category, String regionCode, String tier, String priceVisibility,
                                       String sort, int page, int size) {
        return sdmVendorService.getVendors(GROOM, category, regionCode, tier, priceVisibility, false, sort, page, size);
    }

    private SdmVendorListResponse favoriteList(String category, String regionCode, String tier, String priceVisibility,
                                               String sort, int page, int size) {
        return sdmVendorService.getVendors(GROOM, category, regionCode, tier, priceVisibility, true, sort, page, size);
    }

    private void saveFavorites(UUID userId, long... vendorIds) {
        for (long vendorId : vendorIds) {
            favoriteService.save(userId, vendorId);
        }
    }

    private static List<Long> ids(List<SdmVendorSummary> vendors) {
        return vendors.stream().map(SdmVendorSummary::vendorId).toList();
    }
}
