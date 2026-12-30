package com.wedid.backend.sdm.service;

/** 스드메 업체가 아니다(없는 업체 · 예식장). 404로 응답한다. */
public class SdmVendorNotFoundException extends RuntimeException {

    public SdmVendorNotFoundException() {
        super("스드메 업체를 찾을 수 없어요.");
    }
}
