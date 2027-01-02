package com.wedid.backend.sdm.service;

import com.wedid.backend.estimate.region.RegionRepository;
import com.wedid.backend.favorite.repository.FavoriteVendorRepository;
import com.wedid.backend.sdm.dto.SdmCombinationsResponse;
import com.wedid.backend.sdm.dto.SdmCombinationsResponse.PriceRange;
import com.wedid.backend.sdm.dto.SdmCombinationsResponse.Source;
import com.wedid.backend.sdm.dto.SdmVendorCompareResponse;
import com.wedid.backend.sdm.dto.SdmVendorDetailResponse;
import com.wedid.backend.sdm.dto.SdmVendorListResponse;
import com.wedid.backend.sdm.dto.SdmVendorSummary;
import com.wedid.backend.sdm.dto.SdmVendorSummary.MarketPrice;
import com.wedid.backend.sdm.repository.SdmVendorRepository;
import com.wedid.backend.sdm.repository.SdmVendorRow;
import com.wedid.backend.sdm.service.SdmBasePrices.VendorPrice;
import com.wedid.backend.sdm.service.SdmCombinationSelector.Type;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 스드메 업체 목록 · 상세 · 비교.
 * <ul>
 *   <li>단품가 · 기본가는 조합과 같은 대표 구성 기준({@link SdmBasePrices}, {@link SdmEstimateCalculator})이다.
 *       대표 구성 공개 가격이 없는 업체는 가격 없는 업체로 따로 둔다.</li>
 *   <li>추천 조합 유형은 {@link SdmService#getCombinations}를 그대로 불러 만든다. GET /sdm/combinations와 항상 같다.</li>
 *   <li>예산대(tier)는 업체를 거르지 않는다. 추천 조합 유형과 RECOMMENDED 정렬에만 쓴다.</li>
 *   <li>지역은 시도 · 시군구 원문으로 나눈다({@link SdmVendorRegions}). 알 수 없으면 null이고, 지역 필터를 쓰면 빠진다.</li>
 *   <li>관심 업체(favorite)는 요청마다 한 번에 읽는다. favoriteOnly는 목록만 거르고,
 *       시세 · 추천 조합 유형 · 비슷한 업체는 거르기 전 전체 업체 기준이다.</li>
 * </ul>
 */
@Service
public class SdmVendorService {

    public static final int MAX_COMPARE = 3;
    static final int SIMILAR_LIMIT = 3;
    static final int MAX_PAGE_SIZE = 100;

    private static final Set<String> SORTS = Set.of("RECOMMENDED", "PRICE_ASC", "PRICE_DESC");
    private static final Set<String> PRICE_VISIBILITIES = Set.of("ALL", "PUBLISHED");
    private static final double MARKET_LOWER_QUANTILE = 0.25;
    private static final double MARKET_UPPER_QUANTILE = 0.75;

    private static final Comparator<SdmVendorRow> BY_NAME = Comparator
            .comparing(SdmVendorRow::name, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingLong(SdmVendorRow::id);

    private final SdmService sdmService;
    private final SdmEstimateCalculator estimateCalculator;
    private final SdmVendorRepository vendorRepository;
    private final RegionRepository regionRepository;
    private final FavoriteVendorRepository favoriteVendorRepository;

    public SdmVendorService(
            SdmService sdmService,
            SdmEstimateCalculator estimateCalculator,
            SdmVendorRepository vendorRepository,
            RegionRepository regionRepository,
            FavoriteVendorRepository favoriteVendorRepository
    ) {
        this.sdmService = sdmService;
        this.estimateCalculator = estimateCalculator;
        this.vendorRepository = vendorRepository;
        this.regionRepository = regionRepository;
        this.favoriteVendorRepository = favoriteVendorRepository;
    }

    /**
     * @param tier         예산대 코드. 없으면 내 계획의 예산대, 계획이 없으면 정책 기본값 (조합 API와 같다)
     * @param favoriteOnly true면 내 관심 업체만. 가격 없는 업체 목록 · 개수 · 페이지도 거른 결과 기준
     */
    @Transactional(readOnly = true)
    public SdmVendorListResponse getVendors(
            UUID userId,
            String category,
            String regionCode,
            String tier,
            String priceVisibility,
            boolean favoriteOnly,
            String sort,
            int page,
            int size
    ) {
        requireCategory(category);
        if (regionCode != null && !regionRepository.existsByCode(regionCode)) {
            throw new IllegalArgumentException("지역을 찾을 수 없어요: " + regionCode);
        }
        if (!PRICE_VISIBILITIES.contains(priceVisibility)) {
            throw new IllegalArgumentException("가격 공개 필터는 ALL, PUBLISHED 중 하나여야 해요: " + priceVisibility);
        }
        if (!SORTS.contains(sort)) {
            throw new IllegalArgumentException("정렬은 RECOMMENDED, PRICE_ASC, PRICE_DESC 중 하나여야 해요: " + sort);
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page는 0 이상, size는 1~" + MAX_PAGE_SIZE + "이어야 해요.");
        }

        Catalog catalog = catalog(userId, tier);
        List<SdmVendorRow> matched = catalog.vendors().stream()
                .filter(row -> row.category().equals(category))
                .filter(row -> regionCode == null || regionCode.equals(regionOf(row)))
                .filter(row -> !favoriteOnly || catalog.favoriteIds().contains(row.id()))
                .toList();

        List<SdmVendorRow> priced = matched.stream()
                .filter(row -> catalog.prices().containsKey(row.id()))
                .sorted(comparator(sort, catalog))
                .toList();
        List<SdmVendorRow> insufficient = priceVisibility.equals("PUBLISHED")
                ? List.of()
                : matched.stream().filter(row -> !catalog.prices().containsKey(row.id())).sorted(BY_NAME).toList();

        int totalCount = priced.size();
        int totalPages = (int) Math.ceil((double) totalCount / size);
        int start = (int) Math.min((long) page * size, totalCount);
        int end = (int) Math.min((long) start + size, totalCount);

        return new SdmVendorListResponse(
                catalog.tier(),
                priced.subList(start, end).stream().map(row -> summary(row, catalog)).toList(),
                insufficient.stream().map(row -> summary(row, catalog)).toList(),
                totalCount,
                insufficient.size(),
                page,
                size,
                totalPages,
                page + 1 < totalPages);
    }

    /** 업체 상세. 스드메 업체가 아니면(없는 업체 · 예식장) 404. */
    @Transactional(readOnly = true)
    public SdmVendorDetailResponse getVendor(UUID userId, long vendorId, String tier) {
        SdmVendorRow row = findVendor(vendorId);
        return detail(row, catalog(userId, tier));
    }

    /** 같은 유형 업체 1~3곳 비교. 요청한 순서대로 돌려준다. */
    @Transactional(readOnly = true)
    public SdmVendorCompareResponse compare(UUID userId, List<Long> vendorIds, String tier) {
        if (vendorIds == null || vendorIds.isEmpty() || vendorIds.size() > MAX_COMPARE) {
            throw new IllegalArgumentException("비교할 업체는 1~" + MAX_COMPARE + "곳을 골라 주세요.");
        }
        if (vendorIds.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("업체 ID가 올바르지 않아요.");
        }
        if (vendorIds.stream().distinct().count() != vendorIds.size()) {
            throw new IllegalArgumentException("같은 업체를 두 번 고를 수 없어요.");
        }
        List<SdmVendorRow> rows = vendorIds.stream().map(this::findVendor).toList();
        if (rows.stream().map(SdmVendorRow::category).distinct().count() > 1) {
            throw new IllegalArgumentException("같은 유형의 업체끼리만 비교할 수 있어요.");
        }

        Catalog catalog = catalog(userId, tier);
        List<SdmVendorDetailResponse> vendors = rows.stream().map(row -> detail(row, catalog)).toList();
        return new SdmVendorCompareResponse(vendors.size(), MAX_COMPARE, rows.get(0).category(), vendors);
    }

    // ---- 한 요청에서 함께 쓰는 값 ----

    /**
     * @param recommendedTypes 업체 ID → 들어간 추천 조합 유형 (실속형 · 균형형 · 프리미엄형 순)
     * @param prices           대표 구성 기본가가 있는 업체
     * @param markets          "유형|지역" → 시세
     * @param favoriteIds      내 관심 업체 ID
     */
    private record Catalog(
            String tier,
            Map<Long, List<String>> recommendedTypes,
            Map<Long, VendorPrice> prices,
            List<SdmVendorRow> vendors,
            Map<String, MarketPrice> markets,
            Set<Long> favoriteIds
    ) {
        MarketPrice market(String category, String regionCode) {
            return markets.get(category + "|" + regionCode);
        }
    }

    private Catalog catalog(UUID userId, String tier) {
        // 조합 API와 같은 호출: 예산대 결정(없는 예산대는 400) · 조합 선정이 그대로 같다
        SdmCombinationsResponse combinations = sdmService.getCombinations(userId, tier);
        Map<Long, List<String>> recommended = new HashMap<>();
        for (SdmCombinationsResponse.Combination combination : combinations.combinations()) {
            for (SdmCombinationsResponse.Item item : combination.items()) {
                recommended.computeIfAbsent(item.vendorId(), id -> new ArrayList<>()).add(combination.type());
            }
        }

        Map<Long, VendorPrice> prices = estimateCalculator.vendorPricesByCategory().values().stream()
                .flatMap(List::stream)
                .collect(Collectors.toMap(VendorPrice::vendorId, Function.identity()));
        List<SdmVendorRow> vendors = vendorRepository.findAll();
        return new Catalog(combinations.tier().code(), recommended, prices, vendors, markets(vendors, prices),
                favoriteVendorRepository.findVendorIdSet(userId));
    }

    /** 유형 · 지역별 공개 업체 최저 단품가의 하위 25% ~ 75% 지점 (조합 예상 비용과 같은 분위 방식). */
    private static Map<String, MarketPrice> markets(List<SdmVendorRow> vendors, Map<Long, VendorPrice> prices) {
        Map<String, List<Long>> minPrices = new LinkedHashMap<>();
        for (SdmVendorRow row : vendors) {
            VendorPrice price = prices.get(row.id());
            String region = regionOf(row);
            if (price != null && region != null) {
                minPrices.computeIfAbsent(row.category() + "|" + region, key -> new ArrayList<>()).add(price.rangeMin());
            }
        }
        Map<String, MarketPrice> markets = new HashMap<>();
        minPrices.forEach((key, values) -> {
            long[] sorted = values.stream().mapToLong(Long::longValue).sorted().toArray();
            markets.put(key, new MarketPrice(
                    BigDecimal.valueOf(SdmCombinationSelector.quantile(sorted, MARKET_LOWER_QUANTILE)),
                    BigDecimal.valueOf(SdmCombinationSelector.quantile(sorted, MARKET_UPPER_QUANTILE)),
                    sorted.length));
        });
        return markets;
    }

    /**
     * RECOMMENDED: 추천 조합 업체를 실속형 · 균형형 · 프리미엄형 순서로 맨 위에, 나머지는 기본가가 낮은 순.
     * PRICE_ASC · PRICE_DESC: 최저 단품가 순. 같으면 기본가, 이름, 업체 ID 순.
     */
    private static Comparator<SdmVendorRow> comparator(String sort, Catalog catalog) {
        Function<SdmVendorRow, VendorPrice> price = row -> catalog.prices().get(row.id());
        Comparator<SdmVendorRow> byBasePrice = Comparator.comparingLong(row -> price.apply(row).basePrice());
        Comparator<SdmVendorRow> byMinPrice = Comparator.comparingLong(row -> price.apply(row).rangeMin());
        return switch (sort) {
            case "RECOMMENDED" -> Comparator.<SdmVendorRow>comparingInt(row -> recommendedRank(row, catalog))
                    .thenComparing(byBasePrice)
                    .thenComparing(BY_NAME);
            case "PRICE_ASC" -> byMinPrice.thenComparing(byBasePrice).thenComparing(BY_NAME);
            case "PRICE_DESC" -> byMinPrice.reversed().thenComparing(byBasePrice.reversed()).thenComparing(BY_NAME);
            default -> throw new IllegalArgumentException("정렬은 RECOMMENDED, PRICE_ASC, PRICE_DESC 중 하나여야 해요: " + sort);
        };
    }

    /** 추천 조합 유형 순서(실속형 0 · 균형형 1 · 프리미엄형 2). 추천 업체가 아니면 맨 뒤. */
    private static int recommendedRank(SdmVendorRow row, Catalog catalog) {
        List<String> types = catalog.recommendedTypes().get(row.id());
        if (types == null) {
            return Integer.MAX_VALUE;
        }
        return types.stream().mapToInt(type -> Type.valueOf(type).ordinal()).min().orElse(Integer.MAX_VALUE);
    }

    // ---- 응답 만들기 ----

    private static SdmVendorSummary summary(SdmVendorRow row, Catalog catalog) {
        VendorPrice price = catalog.prices().get(row.id());
        String region = regionOf(row);
        return new SdmVendorSummary(
                row.id(),
                row.category(),
                row.name(),
                row.sigungu(),
                row.address(),
                region,
                SdmBasePrices.REPRESENTATIVE_PRODUCT_TYPES.get(row.category()),
                price == null ? null : BigDecimal.valueOf(price.basePrice()),
                price == null ? null : BigDecimal.valueOf(price.rangeMin()),
                price == null ? null : priceRange(price),
                price == null ? row.sourceAgencyCount() : price.publicAgencyCount(),
                row.officialUrl(),
                price != null,
                recommendedTypes(row, catalog),
                null,
                price == null && region != null ? catalog.market(row.category(), region) : null,
                catalog.favoriteIds().contains(row.id()));
    }

    private static SdmVendorDetailResponse detail(SdmVendorRow row, Catalog catalog) {
        SdmVendorSummary s = summary(row, catalog);
        VendorPrice price = catalog.prices().get(row.id());
        List<Source> sources = price == null ? List.of() : price.sources().stream()
                .map(source -> new Source(source.agencyName(), source.sourceUrl(), source.fileReference(), source.collectedAt()))
                .toList();
        return new SdmVendorDetailResponse(
                s.vendorId(), s.category(), s.name(), s.sigungu(), s.address(), s.regionCode(), s.productType(),
                s.basePrice(), s.minPrice(), s.priceRange(), s.publicAgencyCount(), s.officialUrl(), s.pricePublished(),
                s.recommendedTypes(), s.imageUrl(), s.marketPrice(), s.favorite(),
                row.phone(), row.notes(), sources, similar(row, catalog));
    }

    /** 같은 유형 · 같은 지역 공개 업체 중 최저 단품가 차이가 작은 순(같으면 더 싼 업체, 이름순) 최대 3곳. */
    private static List<SdmVendorSummary> similar(SdmVendorRow row, Catalog catalog) {
        VendorPrice mine = catalog.prices().get(row.id());
        String region = regionOf(row);
        if (mine == null || region == null) {
            return List.of();
        }
        Function<SdmVendorRow, Long> minPrice = other -> catalog.prices().get(other.id()).rangeMin();
        return catalog.vendors().stream()
                .filter(other -> other.id() != row.id())
                .filter(other -> other.category().equals(row.category()))
                .filter(other -> region.equals(regionOf(other)))
                .filter(other -> catalog.prices().containsKey(other.id()))
                .sorted(Comparator.<SdmVendorRow>comparingLong(other -> Math.abs(minPrice.apply(other) - mine.rangeMin()))
                        .thenComparing(minPrice)
                        .thenComparing(BY_NAME))
                .limit(SIMILAR_LIMIT)
                .map(other -> summary(other, catalog))
                .toList();
    }

    private static List<String> recommendedTypes(SdmVendorRow row, Catalog catalog) {
        List<String> types = catalog.recommendedTypes().get(row.id());
        return types == null ? null : List.copyOf(types);
    }

    private static PriceRange priceRange(VendorPrice price) {
        return new PriceRange(BigDecimal.valueOf(price.rangeMin()), BigDecimal.valueOf(price.rangeMax()));
    }

    private static String regionOf(SdmVendorRow row) {
        return SdmVendorRegions.codeOf(row.sido(), row.sigungu());
    }

    private SdmVendorRow findVendor(long vendorId) {
        return vendorRepository.findById(vendorId)
                .orElseThrow(SdmVendorNotFoundException::new);
    }

    private static void requireCategory(String category) {
        if (!SdmBasePrices.CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("스드메 유형은 STUDIO, DRESS, MAKEUP 중 하나여야 해요: " + category);
        }
    }
}
