package com.wedid.backend.favorite.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 회원별 관심 업체(user_favorite_vendors). 같은 업체를 다시 저장하면 아무것도 바꾸지 않는다. */
@Repository
public class FavoriteVendorRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public FavoriteVendorRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 관심 업체로 저장할 수 있는 업체(유형이 categories 중 하나)인지 */
    public boolean existsVendor(long vendorId, Set<String> categories) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM public.vendors WHERE id = :vendorId AND category IN (:categories))",
                new MapSqlParameterSource("vendorId", vendorId).addValue("categories", categories),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    /** 이미 저장한 업체면(동시에 두 번 저장해도) 오류 없이 그대로 둔다. */
    public void insertIfAbsent(UUID userId, long vendorId, OffsetDateTime createdAt) {
        jdbc.update("""
                        INSERT INTO public.user_favorite_vendors (user_id, vendor_id, created_at)
                        VALUES (:userId, :vendorId, :createdAt)
                        ON CONFLICT (user_id, vendor_id) DO NOTHING
                        """,
                new MapSqlParameterSource("userId", userId)
                        .addValue("vendorId", vendorId)
                        .addValue("createdAt", createdAt));
    }

    public void delete(UUID userId, long vendorId) {
        jdbc.update("DELETE FROM public.user_favorite_vendors WHERE user_id = :userId AND vendor_id = :vendorId",
                Map.of("userId", userId, "vendorId", vendorId));
    }

    /**
     * 관심 업체 ID. 최근 저장한 순(같은 시각이면 업체 ID 큰 순).
     *
     * @param category 업체 유형. null이면 전체
     */
    public List<Long> findVendorIds(UUID userId, String category) {
        String sql = """
                SELECT f.vendor_id
                FROM public.user_favorite_vendors f
                JOIN public.vendors v ON v.id = f.vendor_id
                WHERE f.user_id = :userId
                """
                + (category == null ? "" : "  AND v.category = :category\n")
                + "ORDER BY f.created_at DESC, f.vendor_id DESC";
        return jdbc.queryForList(sql,
                new MapSqlParameterSource("userId", userId).addValue("category", category),
                Long.class);
    }

    /** 관심 업체 ID 전부를 한 번에 읽는다 (업체 목록 · 상세의 하트 표시용). */
    public Set<Long> findVendorIdSet(UUID userId) {
        return new HashSet<>(jdbc.queryForList(
                "SELECT vendor_id FROM public.user_favorite_vendors WHERE user_id = :userId",
                Map.of("userId", userId),
                Long.class));
    }
}
