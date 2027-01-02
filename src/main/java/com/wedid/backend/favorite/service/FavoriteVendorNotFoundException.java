package com.wedid.backend.favorite.service;

/** 관심 업체로 저장할 수 없다(없는 업체 · 예식장 · 스튜디오 · 드레스 · 메이크업이 아닌 유형). 404로 응답한다. */
public class FavoriteVendorNotFoundException extends RuntimeException {

    public FavoriteVendorNotFoundException() {
        super("업체를 찾을 수 없어요.");
    }
}
