package com.wedid.backend.favorite.service;

import com.wedid.backend.favorite.dto.FavoriteVendorsResponse;
import com.wedid.backend.favorite.repository.FavoriteVendorRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 관심 업체(하트). 계획이 아니라 회원별로 저장한다.
 * 짝꿍과 공유하지 않고, 계획이 없어도 저장할 수 있으며, 계획 삭제 · 짝꿍 연결 해제와 상관없이 남는다.
 */
@Service
public class FavoriteService {

    /** 관심 업체로 저장할 수 있는 업체 유형 */
    public static final List<String> CATEGORIES = List.of("WEDDING_HALL", "STUDIO", "DRESS", "MAKEUP");

    private static final Set<String> CATEGORY_SET = Set.copyOf(CATEGORIES);

    private final FavoriteVendorRepository favoriteVendorRepository;
    private final Clock clock;

    public FavoriteService(FavoriteVendorRepository favoriteVendorRepository, Clock clock) {
        this.favoriteVendorRepository = favoriteVendorRepository;
        this.clock = clock;
    }

    /** 이미 저장한 업체여도 성공. 없는 업체나 다른 유형이면 404. */
    @Transactional
    public void save(UUID userId, long vendorId) {
        if (!favoriteVendorRepository.existsVendor(vendorId, CATEGORY_SET)) {
            throw new FavoriteVendorNotFoundException();
        }
        favoriteVendorRepository.insertIfAbsent(userId, vendorId, OffsetDateTime.now(clock));
    }

    /** 저장하지 않은 업체(없는 업체 포함)여도 성공. */
    @Transactional
    public void delete(UUID userId, long vendorId) {
        favoriteVendorRepository.delete(userId, vendorId);
    }

    /**
     * 최근 저장한 순.
     *
     * @param category 업체 유형. null이면 전체, 그 밖의 값은 400
     */
    @Transactional(readOnly = true)
    public FavoriteVendorsResponse getVendorIds(UUID userId, String category) {
        if (category != null && !CATEGORY_SET.contains(category)) {
            throw new IllegalArgumentException(
                    "업체 유형은 " + String.join(", ", CATEGORIES) + " 중 하나여야 해요: " + category);
        }
        return new FavoriteVendorsResponse(favoriteVendorRepository.findVendorIds(userId, category));
    }
}
