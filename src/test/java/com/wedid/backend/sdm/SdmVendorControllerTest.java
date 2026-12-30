package com.wedid.backend.sdm;

import com.wedid.backend.auth.oauth.OAuthLoginFailureHandler;
import com.wedid.backend.auth.oauth.OAuthLoginSuccessHandler;
import com.wedid.backend.auth.service.OAuthLoginService;
import com.wedid.backend.auth.service.RefreshTokenService;
import com.wedid.backend.auth.token.AccessTokenProvider;
import com.wedid.backend.auth.web.AuthCookieManager;
import com.wedid.backend.global.config.ClockConfig;
import com.wedid.backend.global.config.CorsConfig;
import com.wedid.backend.global.security.SecurityConfig;
import com.wedid.backend.sdm.controller.SdmVendorController;
import com.wedid.backend.sdm.dto.SdmCombinationsResponse.PriceRange;
import com.wedid.backend.sdm.dto.SdmVendorCompareResponse;
import com.wedid.backend.sdm.dto.SdmVendorListResponse;
import com.wedid.backend.sdm.dto.SdmVendorSummary;
import com.wedid.backend.sdm.dto.SdmVendorSummary.MarketPrice;
import com.wedid.backend.sdm.service.SdmVendorNotFoundException;
import com.wedid.backend.sdm.service.SdmVendorService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SdmVendorController.class)
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        ClockConfig.class,
        AccessTokenProvider.class,
        AuthCookieManager.class,
        OAuthLoginSuccessHandler.class,
        OAuthLoginFailureHandler.class
})
@TestPropertySource(properties = {
        "spring.security.oauth2.client.registration.kakao.client-id=test-kakao-id",
        "spring.security.oauth2.client.registration.kakao.client-secret=test-kakao-secret",
        "spring.security.oauth2.client.registration.google.client-id=test-google-id",
        "spring.security.oauth2.client.registration.google.client-secret=test-google-secret",
        "wedid.auth.jwt-secret=test-secret-test-secret-test-secret-0123",
        "wedid.cors.allowed-origins=http://localhost:3000"
})
class SdmVendorControllerTest {

    private static final UUID USER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccessTokenProvider accessTokenProvider;

    @MockitoBean
    private SdmVendorService sdmVendorService;

    @MockitoBean
    private RefreshTokenService refreshTokenService;

    @MockitoBean
    private OAuthLoginService oauthLoginService;

    @Test
    void 로그인하지_않으면_스드메_업체_API는_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/sdm/vendors").param("category", "STUDIO"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/sdm/vendors/1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/sdm/vendors/compare").param("vendorIds", "1,2"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(sdmVendorService);
    }

    @Test
    void 목록은_생략한_값을_기본값으로_넘긴다() throws Exception {
        when(sdmVendorService.getVendors(eq(USER_ID), eq("STUDIO"), isNull(), isNull(), eq("ALL"), eq("RECOMMENDED"), eq(0), eq(10)))
                .thenReturn(listResponse());

        mockMvc.perform(get("/api/v1/sdm/vendors").param("category", "STUDIO").cookie(loggedIn()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("STANDARD"))
                .andExpect(jsonPath("$.vendors[0].vendorId").value(1))
                .andExpect(jsonPath("$.vendors[0].minPrice").value(1060000))
                .andExpect(jsonPath("$.vendors[0].priceRange.max").value(1440000))
                .andExpect(jsonPath("$.vendors[0].recommendedTypes[0]").value("VALUE"))
                .andExpect(jsonPath("$.vendors[0].imageUrl").doesNotExist())
                .andExpect(jsonPath("$.insufficientVendors[0].pricePublished").value(false))
                .andExpect(jsonPath("$.insufficientVendors[0].marketPrice.min").value(1060000))
                .andExpect(jsonPath("$.totalCount").value(1));
    }

    @Test
    void 목록은_고른_조건을_그대로_넘긴다() throws Exception {
        when(sdmVendorService.getVendors(any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(listResponse());

        mockMvc.perform(get("/api/v1/sdm/vendors").cookie(loggedIn())
                        .param("category", "DRESS").param("regionCode", "SEOUL_GANGNAM").param("tier", "PREMIUM")
                        .param("priceVisibility", "PUBLISHED").param("sort", "PRICE_DESC")
                        .param("page", "2").param("size", "5"))
                .andExpect(status().isOk());

        verify(sdmVendorService).getVendors(USER_ID, "DRESS", "SEOUL_GANGNAM", "PREMIUM", "PUBLISHED", "PRICE_DESC", 2, 5);
    }

    @Test
    void 유형이_없거나_잘못된_조건은_400이다() throws Exception {
        mockMvc.perform(get("/api/v1/sdm/vendors").cookie(loggedIn()))
                .andExpect(status().isBadRequest());

        when(sdmVendorService.getVendors(any(), eq("HALL"), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenThrow(new IllegalArgumentException("스드메 유형은 STUDIO, DRESS, MAKEUP 중 하나여야 해요: HALL"));
        mockMvc.perform(get("/api/v1/sdm/vendors").param("category", "HALL").cookie(loggedIn()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("스드메 유형은 STUDIO, DRESS, MAKEUP 중 하나여야 해요: HALL"));
    }

    @Test
    void 없는_업체_상세는_404다() throws Exception {
        when(sdmVendorService.getVendor(eq(USER_ID), anyLong(), isNull()))
                .thenThrow(new SdmVendorNotFoundException());

        mockMvc.perform(get("/api/v1/sdm/vendors/999").cookie(loggedIn()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("스드메 업체를 찾을 수 없어요."));
    }

    @Test
    void 비교는_업체_ID를_요청한_순서대로_넘기고_잘못된_선택은_400이다() throws Exception {
        when(sdmVendorService.compare(USER_ID, List.of(3L, 1L, 2L), null))
                .thenReturn(new SdmVendorCompareResponse(3, 3, "STUDIO", List.of()));
        mockMvc.perform(get("/api/v1/sdm/vendors/compare").param("vendorIds", "3,1,2").cookie(loggedIn()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("STUDIO"));
        verify(sdmVendorService).compare(USER_ID, List.of(3L, 1L, 2L), null);

        when(sdmVendorService.compare(USER_ID, List.of(1L, 2L, 3L, 4L), null))
                .thenThrow(new IllegalArgumentException("비교할 업체는 1~3곳을 골라 주세요."));
        mockMvc.perform(get("/api/v1/sdm/vendors/compare").param("vendorIds", "1,2,3,4").cookie(loggedIn()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("비교할 업체는 1~3곳을 골라 주세요."));

        mockMvc.perform(get("/api/v1/sdm/vendors/compare").param("vendorIds", "a,b").cookie(loggedIn()))
                .andExpect(status().isBadRequest());
    }

    private static SdmVendorListResponse listResponse() {
        SdmVendorSummary priced = new SdmVendorSummary(1L, "STUDIO", "르안", "강남구", "서울 강남구", "SEOUL_GANGNAM", "촬영",
                new BigDecimal("1250000"), new BigDecimal("1060000"),
                new PriceRange(new BigDecimal("1060000"), new BigDecimal("1440000")),
                7, null, true, List.of("VALUE"), null, null);
        SdmVendorSummary insufficient = new SdmVendorSummary(2L, "STUDIO", "가람스냅", "서초구", "서울 서초구", "SEOUL_GANGNAM", "촬영",
                null, null, null, 1, null, false, null, null,
                new MarketPrice(new BigDecimal("1060000"), new BigDecimal("1180000"), 3));
        return new SdmVendorListResponse("STANDARD", List.of(priced), List.of(insufficient), 1, 1, 0, 10, 1, false);
    }

    private Cookie loggedIn() {
        return new Cookie(AuthCookieManager.ACCESS_TOKEN_COOKIE, accessTokenProvider.issue(USER_ID));
    }
}
