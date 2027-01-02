package com.wedid.backend.favorite;

import com.wedid.backend.auth.oauth.OAuthLoginFailureHandler;
import com.wedid.backend.auth.oauth.OAuthLoginSuccessHandler;
import com.wedid.backend.auth.service.OAuthLoginService;
import com.wedid.backend.auth.service.RefreshTokenService;
import com.wedid.backend.auth.token.AccessTokenProvider;
import com.wedid.backend.auth.web.AuthCookieManager;
import com.wedid.backend.favorite.controller.FavoriteController;
import com.wedid.backend.favorite.dto.FavoriteVendorsResponse;
import com.wedid.backend.favorite.service.FavoriteService;
import com.wedid.backend.favorite.service.FavoriteVendorNotFoundException;
import com.wedid.backend.global.config.ClockConfig;
import com.wedid.backend.global.config.CorsConfig;
import com.wedid.backend.global.security.SecurityConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(FavoriteController.class)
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
class FavoriteControllerTest {

    private static final UUID USER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccessTokenProvider accessTokenProvider;

    @MockitoBean
    private FavoriteService favoriteService;

    @MockitoBean
    private RefreshTokenService refreshTokenService;

    @MockitoBean
    private OAuthLoginService oauthLoginService;

    @Test
    void 로그인하지_않으면_관심_업체_API는_401이다() throws Exception {
        mockMvc.perform(put("/api/v1/favorites/12"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/favorites/12"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/favorites"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(favoriteService);
    }

    @Test
    void 저장은_204이고_내_회원_ID와_업체_ID를_넘긴다() throws Exception {
        mockMvc.perform(put("/api/v1/favorites/12").cookie(loggedIn()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(favoriteService).save(USER_ID, 12L);
    }

    @Test
    void 없는_업체를_저장하면_404다() throws Exception {
        doThrow(new FavoriteVendorNotFoundException()).when(favoriteService).save(USER_ID, 999L);

        mockMvc.perform(put("/api/v1/favorites/999").cookie(loggedIn()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("업체를 찾을 수 없어요."));
    }

    @Test
    void 해제는_204다() throws Exception {
        mockMvc.perform(delete("/api/v1/favorites/12").cookie(loggedIn()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(favoriteService).delete(USER_ID, 12L);
    }

    @Test
    void 업체_ID가_숫자가_아니면_400이다() throws Exception {
        mockMvc.perform(put("/api/v1/favorites/abc").cookie(loggedIn()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/favorites/abc").cookie(loggedIn()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(favoriteService);
    }

    @Test
    void 목록은_업체_ID를_받은_순서대로_주고_유형을_생략하면_null로_넘긴다() throws Exception {
        when(favoriteService.getVendorIds(USER_ID, null)).thenReturn(new FavoriteVendorsResponse(List.of(34L, 12L)));

        mockMvc.perform(get("/api/v1/favorites").cookie(loggedIn()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vendorIds.length()").value(2))
                .andExpect(jsonPath("$.vendorIds[0]").value(34))
                .andExpect(jsonPath("$.vendorIds[1]").value(12));
    }

    @Test
    void 목록은_유형을_넘기고_없으면_빈_목록이다() throws Exception {
        when(favoriteService.getVendorIds(USER_ID, "STUDIO")).thenReturn(new FavoriteVendorsResponse(List.of()));

        mockMvc.perform(get("/api/v1/favorites").param("category", "STUDIO").cookie(loggedIn()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vendorIds").isArray())
                .andExpect(jsonPath("$.vendorIds").isEmpty());
    }

    @Test
    void 잘못된_유형은_400이다() throws Exception {
        when(favoriteService.getVendorIds(eq(USER_ID), any()))
                .thenThrow(new IllegalArgumentException("업체 유형은 WEDDING_HALL, STUDIO, DRESS, MAKEUP 중 하나여야 해요: HALL"));

        mockMvc.perform(get("/api/v1/favorites").param("category", "HALL").cookie(loggedIn()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("업체 유형은 WEDDING_HALL, STUDIO, DRESS, MAKEUP 중 하나여야 해요: HALL"));
    }

    private Cookie loggedIn() {
        return new Cookie(AuthCookieManager.ACCESS_TOKEN_COOKIE, accessTokenProvider.issue(USER_ID));
    }
}
