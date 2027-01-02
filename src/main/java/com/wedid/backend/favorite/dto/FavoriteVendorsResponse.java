package com.wedid.backend.favorite.dto;

import java.util.List;

/**
 * 내 관심 업체.
 *
 * @param vendorIds 업체 ID (예식장도 hallId가 아니라 vendorId). 최근 저장한 순, 없으면 빈 목록
 */
public record FavoriteVendorsResponse(List<Long> vendorIds) {
}
