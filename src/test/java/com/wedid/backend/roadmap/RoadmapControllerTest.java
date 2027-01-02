package com.wedid.backend.roadmap;

import com.wedid.backend.auth.oauth.OAuthLoginFailureHandler;
import com.wedid.backend.auth.oauth.OAuthLoginSuccessHandler;
import com.wedid.backend.auth.service.OAuthLoginService;
import com.wedid.backend.auth.service.RefreshTokenService;
import com.wedid.backend.auth.token.AccessTokenProvider;
import com.wedid.backend.auth.web.AuthCookieManager;
import com.wedid.backend.global.config.ClockConfig;
import com.wedid.backend.global.config.CorsConfig;
import com.wedid.backend.global.security.SecurityConfig;
import com.wedid.backend.plan.service.PlanNotFoundException;
import com.wedid.backend.roadmap.controller.RoadmapController;
import com.wedid.backend.roadmap.dto.BudgetStatusResponse;
import com.wedid.backend.roadmap.dto.ContractAmountRequest;
import com.wedid.backend.roadmap.dto.ContractVendorRequest;
import com.wedid.backend.roadmap.dto.ContractVendorResponse;
import com.wedid.backend.roadmap.dto.ContractVendorSaveResponse;
import com.wedid.backend.roadmap.dto.RoadmapResponse;
import com.wedid.backend.roadmap.dto.RoadmapStepResponse;
import com.wedid.backend.roadmap.dto.TodoCreateRequest;
import com.wedid.backend.roadmap.dto.TodoResponse;
import com.wedid.backend.roadmap.dto.TodoUpdateRequest;
import com.wedid.backend.roadmap.service.RoadmapItemNotFoundException;
import com.wedid.backend.roadmap.service.RoadmapService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RoadmapController.class)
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
class RoadmapControllerTest {

    private static final UUID USER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID ID = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final String VENDOR_PATH = "/api/v1/plans/me/contracts/" + ID + "/vendors/";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccessTokenProvider accessTokenProvider;

    @MockitoBean
    private RoadmapService roadmapService;

    @MockitoBean
    private RefreshTokenService refreshTokenService;

    @MockitoBean
    private OAuthLoginService oauthLoginService;

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(patch("/api/v1/plans/me/tasks/" + ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\":true}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/v1/plans/me/roadmap/steps/" + ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\":true}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/plans/me/contracts/" + ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actualAmount\":1}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/plans/me/budget-status"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/plans/me/roadmap"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/plans/me/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("할 일")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/plans/me/tasks/" + ID))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put(VENDOR_PATH + "STUDIO").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"업체\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(VENDOR_PATH + "STUDIO"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(roadmapService);
    }

    // ---- 할 일 추가 · 삭제 ----

    @Test
    void 할_일을_추가하면_201과_추가한_할_일을_돌려준다() throws Exception {
        UUID taskId = UUID.randomUUID();
        when(roadmapService.createTodo(eq(USER_ID), any())).thenReturn(new TodoResponse(
                taskId, ID, "웨딩홀 투어 일정 잡기", false, null, "BOTH", null, USER_ID, null));

        mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stepId\":\"" + ID + "\",\"title\":\"웨딩홀 투어 일정 잡기\",\"assignee\":\"BOTH\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taskId").value(taskId.toString()))
                .andExpect(jsonPath("$.stepId").value(ID.toString()))
                .andExpect(jsonPath("$.title").value("웨딩홀 투어 일정 잡기"))
                .andExpect(jsonPath("$.assignee").value("BOTH"));

        verify(roadmapService).createTodo(USER_ID, new TodoCreateRequest(ID, "웨딩홀 투어 일정 잡기", "BOTH"));
    }

    @Test
    void 할_일_제목은_앞뒤_공백을_빼고_30자까지_받고_담당은_생략할_수_있다() throws Exception {
        when(roadmapService.createTodo(eq(USER_ID), any())).thenReturn(new TodoResponse(
                UUID.randomUUID(), ID, "가".repeat(30), false, null, "ME", USER_ID, USER_ID, null));
        String thirtyWithSpaces = "  " + "가".repeat(30) + "  ";

        mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content(createBody(thirtyWithSpaces)))
                .andExpect(status().isCreated());

        // 담당 생략은 그대로 넘기고, 서비스가 ME로 정한다
        ArgumentCaptor<TodoCreateRequest> captor = ArgumentCaptor.forClass(TodoCreateRequest.class);
        verify(roadmapService).createTodo(eq(USER_ID), captor.capture());
        assertThat(captor.getValue().assignee()).isNull();
        assertThat(captor.getValue().normalizedTitle()).isEqualTo("가".repeat(30));
    }

    @Test
    void 할_일_제목이_31자이거나_비어_있으면_400이고_서비스까지_가지_않는다() throws Exception {
        for (String title : new String[]{"가".repeat(31), "", "   "}) {
            mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                            .contentType(MediaType.APPLICATION_JSON).content(createBody(title)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("할 일은 1~30자로 입력해주세요."));
        }
        mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"stepId\":\"" + ID + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("할 일은 1~30자로 입력해주세요."));
        mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"할 일\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("할 일을 넣을 단계를 선택해주세요."));
        mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stepId\":\"" + ID + "\",\"title\":\"할 일\",\"assignee\":\"MOM\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("올바른 담당을 선택해주세요."));
        verifyNoInteractions(roadmapService);
    }

    @Test
    void 짝꿍이_없는데_짝꿍에게_맡기면_400이다() throws Exception {
        when(roadmapService.createTodo(eq(USER_ID), any()))
                .thenThrow(new IllegalArgumentException("연결된 짝꿍이 없어요. 짝꿍을 초대한 뒤 맡길 수 있어요."));

        mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stepId\":\"" + ID + "\",\"title\":\"할 일\",\"assignee\":\"PARTNER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("연결된 짝꿍이 없어요. 짝꿍을 초대한 뒤 맡길 수 있어요."));
    }

    @Test
    void 할_일을_지우면_204다() throws Exception {
        mockMvc.perform(delete("/api/v1/plans/me/tasks/" + ID).cookie(loggedIn()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(roadmapService).deleteTodo(USER_ID, ID);
    }

    @Test
    void 내_계획에_없는_단계에_추가하거나_없는_할_일을_지우면_404다() throws Exception {
        when(roadmapService.createTodo(eq(USER_ID), any())).thenThrow(RoadmapItemNotFoundException.step());
        doThrow(RoadmapItemNotFoundException.todo()).when(roadmapService).deleteTodo(USER_ID, ID);

        mockMvc.perform(post("/api/v1/plans/me/tasks").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content(createBody("할 일")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("로드맵 단계를 찾을 수 없어요."));
        mockMvc.perform(delete("/api/v1/plans/me/tasks/" + ID).cookie(loggedIn()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("할 일을 찾을 수 없어요."));
    }

    @Test
    void 로드맵을_단계별_할_일과_함께_돌려준다() throws Exception {
        UUID stepId = UUID.randomUUID();
        TodoResponse todo = new TodoResponse(ID, stepId, "할 일", false, null, "ME", USER_ID, USER_ID, null);
        RoadmapResponse.Step step = new RoadmapResponse.Step(
                stepId, "VENUE_CONTRACT", "예식장 계약", null, 2, "VENUE", 300, 240,
                java.time.LocalDate.of(2026, 12, 13), java.time.LocalDate.of(2027, 2, 11),
                new RoadmapResponse.Amount(new BigDecimal("20000000"), null),
                null, false, null, null, false, false, List.of(), List.of(), null,
                List.of(todo),
                List.of(new ContractVendorResponse("VENUE", 7L, "테스트홀", new BigDecimal("25000000"), null)),
                USER_ID, null);
        when(roadmapService.getRoadmap(USER_ID)).thenReturn(new RoadmapResponse(
                UUID.randomUUID(),
                new RoadmapResponse.Wedding(null, java.time.LocalDate.of(2027, 10, 9), false, 319),
                stepId, 0, List.of(step),
                new RoadmapResponse.Member(USER_ID, "신랑", "OWNER", "KAKAO", null),
                null, null));

        mockMvc.perform(get("/api/v1/plans/me/roadmap").cookie(loggedIn()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wedding.dDay").value(319))
                .andExpect(jsonPath("$.nextStepId").value(stepId.toString()))
                .andExpect(jsonPath("$.steps[0].stepId").value(stepId.toString()))
                .andExpect(jsonPath("$.steps[0].estimated.min").value(20000000))
                .andExpect(jsonPath("$.steps[0].decisionItems").isArray())
                .andExpect(jsonPath("$.steps[0].decisionItems").isEmpty())
                .andExpect(jsonPath("$.steps[0].todos[0].taskId").value(ID.toString()))
                .andExpect(jsonPath("$.steps[0].todos[0].assignee").value("ME"))
                .andExpect(jsonPath("$.steps[0].contractVendors[0].slot").value("VENUE"))
                .andExpect(jsonPath("$.steps[0].contractVendors[0].vendorId").value(7))
                .andExpect(jsonPath("$.steps[0].contractVendors[0].name").value("테스트홀"))
                .andExpect(jsonPath("$.steps[0].contractVendors[0].amount").value(25000000))
                .andExpect(jsonPath("$.steps[0].contractVendors[0].link").doesNotExist())
                .andExpect(jsonPath("$.me.loginProvider").value("KAKAO"));
    }

    @Test
    void 할_일_체크와_담당을_바꾼다() throws Exception {
        when(roadmapService.updateTodo(eq(USER_ID), eq(ID), any())).thenReturn(new TodoResponse(
                ID, UUID.randomUUID(), "할 일", true, null, "PARTNER", UUID.randomUUID(), USER_ID, null));

        mockMvc.perform(patch("/api/v1/plans/me/tasks/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\":true,\"assignee\":\"PARTNER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskId").value(ID.toString()))
                .andExpect(jsonPath("$.assignee").value("PARTNER"));

        verify(roadmapService).updateTodo(USER_ID, ID, new TodoUpdateRequest(true, "PARTNER"));
    }

    @Test
    void 할_일_요청이_잘못되면_400이고_서비스까지_가지_않는다() throws Exception {
        mockMvc.perform(patch("/api/v1/plans/me/tasks/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("바꿀 항목을 보내주세요."));
        mockMvc.perform(patch("/api/v1/plans/me/tasks/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"assignee\":\"MOM\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("올바른 담당을 선택해주세요."));
        mockMvc.perform(patch("/api/v1/plans/me/tasks/not-a-uuid").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(roadmapService);
    }

    @Test
    void 내_계획에_없는_단계_할_일은_404다() throws Exception {
        when(roadmapService.updateTodo(eq(USER_ID), eq(ID), any())).thenThrow(RoadmapItemNotFoundException.todo());
        when(roadmapService.updateStepCompletion(eq(USER_ID), eq(ID), anyBoolean()))
                .thenThrow(RoadmapItemNotFoundException.step());

        mockMvc.perform(patch("/api/v1/plans/me/tasks/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("할 일을 찾을 수 없어요."));
        mockMvc.perform(patch("/api/v1/plans/me/roadmap/steps/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("로드맵 단계를 찾을 수 없어요."));
    }

    @Test
    void 금액_없이_금액_단계를_완료하면_400이다() throws Exception {
        when(roadmapService.updateStepCompletion(USER_ID, ID, true))
                .thenThrow(new IllegalArgumentException("실제 계약 금액을 입력해야 단계를 완료할 수 있어요."));

        mockMvc.perform(patch("/api/v1/plans/me/roadmap/steps/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("실제 계약 금액을 입력해야 단계를 완료할 수 있어요."));

        mockMvc.perform(patch("/api/v1/plans/me/roadmap/steps/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("완료 여부를 선택해주세요."));
    }

    @Test
    void 실제_계약_금액을_원_단위로_받는다() throws Exception {
        when(roadmapService.recordContractAmount(USER_ID, ID, 25_000_000L)).thenReturn(new RoadmapStepResponse(
                ID, "VENUE_CONTRACT", "VENUE", null, new BigDecimal("25000000"), false, null, null, USER_ID, null));

        mockMvc.perform(put("/api/v1/plans/me/contracts/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"actualAmount\":25000000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actualAmount").value(25000000));
    }

    @Test
    void 실제_계약_금액이_없거나_음수면_400이다() throws Exception {
        mockMvc.perform(put("/api/v1/plans/me/contracts/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("실제 계약 금액을 입력해주세요."));
        mockMvc.perform(put("/api/v1/plans/me/contracts/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"actualAmount\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("1만 원 이상으로 입력해 주세요"));
        mockMvc.perform(put("/api/v1/plans/me/contracts/" + ID).cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"actualAmount\":9999999990001}"))
                .andExpect(status().isBadRequest());
        verify(roadmapService, org.mockito.Mockito.never()).recordContractAmount(any(), any(), anyLong());
    }

    // ---- 계약 업체 ----

    @Test
    void 계약_업체를_저장하면_200과_저장한_업체_바뀐_실제_계약_금액을_돌려준다() throws Exception {
        when(roadmapService.saveContractVendor(eq(USER_ID), eq(ID), eq("STUDIO"), any()))
                .thenReturn(new ContractVendorSaveResponse(ID, new BigDecimal("8000000"),
                        new ContractVendorResponse("STUDIO", 12L, "테스트 스튜디오", new BigDecimal("3000000"),
                                "https://example.com/studio")));

        mockMvc.perform(put(VENDOR_PATH + "STUDIO").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vendorId\":12,\"amount\":3000000,\"link\":\"https://example.com/studio\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stepId").value(ID.toString()))
                .andExpect(jsonPath("$.actualAmount").value(8000000))
                .andExpect(jsonPath("$.contractVendor.slot").value("STUDIO"))
                .andExpect(jsonPath("$.contractVendor.vendorId").value(12))
                .andExpect(jsonPath("$.contractVendor.name").value("테스트 스튜디오"))
                .andExpect(jsonPath("$.contractVendor.amount").value(3000000))
                .andExpect(jsonPath("$.contractVendor.link").value("https://example.com/studio"));

        // vendorId가 있으면 이름 없이 보낼 수 있다
        verify(roadmapService).saveContractVendor(USER_ID, ID, "STUDIO",
                new ContractVendorRequest(12L, null, 3_000_000L, "https://example.com/studio"));
    }

    @Test
    void 직접_입력한_업체_이름은_앞뒤_공백을_빼고_50자까지_받고_금액_링크는_생략할_수_있다() throws Exception {
        String fiftyWithSpaces = "  " + "가".repeat(50) + "  ";

        mockMvc.perform(put(VENDOR_PATH + "VENUE").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + fiftyWithSpaces + "\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<ContractVendorRequest> captor = ArgumentCaptor.forClass(ContractVendorRequest.class);
        verify(roadmapService).saveContractVendor(eq(USER_ID), eq(ID), eq("VENUE"), captor.capture());
        assertThat(captor.getValue().normalizedName()).isEqualTo("가".repeat(50));
        assertThat(captor.getValue().amount()).isNull();
        assertThat(captor.getValue().normalizedLink()).isNull();
    }

    @Test
    void vendorId가_없는데_이름이_없거나_비었거나_51자면_400이고_서비스까지_가지_않는다() throws Exception {
        for (String body : new String[]{
                "{}",
                "{\"amount\":3000000}",
                "{\"name\":\"\"}",
                "{\"name\":\"   \"}",
                "{\"name\":\"" + "가".repeat(51) + "\"}"}) {
            mockMvc.perform(put(VENDOR_PATH + "STUDIO").cookie(loggedIn())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("업체 이름은 1~50자로 입력해주세요."));
        }
        verifyNoInteractions(roadmapService);
    }

    @Test
    void 업체_금액은_1만_원부터_9자리_만_원까지_받는다() throws Exception {
        mockMvc.perform(put(VENDOR_PATH + "STUDIO").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"업체\",\"amount\":9999}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("1만 원 이상으로 입력해 주세요"));
        mockMvc.perform(put(VENDOR_PATH + "STUDIO").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"업체\",\"amount\":9999999990001}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("금액은 9자리까지 입력해 주세요"));
        verifyNoInteractions(roadmapService);

        for (long amount : new long[]{ContractAmountRequest.AMOUNT_MIN, ContractAmountRequest.AMOUNT_MAX}) {
            mockMvc.perform(put(VENDOR_PATH + "STUDIO").cookie(loggedIn())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"업체\",\"amount\":" + amount + "}"))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void 링크는_http_https_주소만_500자까지_받는다() throws Exception {
        for (String link : new String[]{
                "ftp://example.com/file",
                "javascript:alert(1)",
                "example.com",
                "https://",
                "https://example.com/a b"}) {
            mockMvc.perform(put(VENDOR_PATH + "DRESS").cookie(loggedIn())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"업체\",\"link\":\"" + link + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("링크는 http:// 또는 https://로 시작하는 주소로 입력해주세요."));
        }
        String tooLong = "https://example.com/" + "a".repeat(500 - "https://example.com/".length() + 1);
        mockMvc.perform(put(VENDOR_PATH + "DRESS").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"업체\",\"link\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("링크는 500자까지 입력해주세요."));
        verifyNoInteractions(roadmapService);

        String fiveHundred = "  HTTP://example.com/" + "a".repeat(500 - "HTTP://example.com/".length()) + "  ";
        for (String link : new String[]{fiveHundred, "http://example.com", "https://blog.example.com/글?id=1#top", ""}) {
            mockMvc.perform(put(VENDOR_PATH + "DRESS").cookie(loggedIn())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"업체\",\"link\":\"" + link + "\"}"))
                    .andExpect(status().isOk());
        }
        ArgumentCaptor<ContractVendorRequest> captor = ArgumentCaptor.forClass(ContractVendorRequest.class);
        verify(roadmapService, org.mockito.Mockito.times(4)).saveContractVendor(eq(USER_ID), eq(ID), eq("DRESS"), captor.capture());
        assertThat(captor.getAllValues()).extracting(ContractVendorRequest::normalizedLink)
                .containsExactly(fiveHundred.strip(), "http://example.com", "https://blog.example.com/글?id=1#top", null);
    }

    @Test
    void 단계_칸_업체가_맞지_않으면_400_내_계획의_단계가_아니면_404다() throws Exception {
        when(roadmapService.saveContractVendor(eq(USER_ID), eq(ID), eq("VENUE"), any()))
                .thenThrow(new IllegalArgumentException("예식장 단계에는 VENUE, 스드메 단계에는 STUDIO · DRESS · MAKEUP 업체만 저장할 수 있어요."));
        when(roadmapService.saveContractVendor(eq(USER_ID), eq(ID), eq("STUDIO"), any()))
                .thenThrow(RoadmapItemNotFoundException.step());

        mockMvc.perform(put(VENDOR_PATH + "VENUE").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"업체\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("예식장 단계에는 VENUE, 스드메 단계에는 STUDIO · DRESS · MAKEUP 업체만 저장할 수 있어요."));
        mockMvc.perform(put(VENDOR_PATH + "STUDIO").cookie(loggedIn())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"업체\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("로드맵 단계를 찾을 수 없어요."));
    }

    @Test
    void 계약_업체를_지우면_204고_비어_있으면_404다() throws Exception {
        mockMvc.perform(delete(VENDOR_PATH + "MAKEUP").cookie(loggedIn()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(roadmapService).deleteContractVendor(USER_ID, ID, "MAKEUP");

        doThrow(RoadmapItemNotFoundException.contractVendor()).when(roadmapService).deleteContractVendor(USER_ID, ID, "DRESS");
        mockMvc.perform(delete(VENDOR_PATH + "DRESS").cookie(loggedIn()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("저장된 계약 업체가 없어요."));
    }

    @Test
    void 남은_예산_판정을_돌려준다() throws Exception {
        when(roadmapService.getBudgetStatus(USER_ID)).thenReturn(new BudgetStatusResponse(
                new BigDecimal("30000000"), new BigDecimal("25000000"), new BigDecimal("5000000"), BigDecimal.ZERO,
                null, null, BudgetStatusResponse.SkipReason.ESTIMATE_PENDING, false, false,
                List.of(new BudgetStatusResponse.AmountStepStatus(ID, "VENUE_CONTRACT", "VENUE", false,
                        new BudgetStatusResponse.Amount(new BigDecimal("20000000"), new BigDecimal("30000000")),
                        null, "REMAINING_ESTIMATE"))));

        mockMvc.perform(get("/api/v1/plans/me/budget-status").cookie(loggedIn()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingBudget").value(5000000))
                .andExpect(jsonPath("$.remainingEstimate").doesNotExist())
                .andExpect(jsonPath("$.verdict").doesNotExist())
                .andExpect(jsonPath("$.verdictSkipReason").value("ESTIMATE_PENDING"))
                .andExpect(jsonPath("$.budget").value(30000000))
                .andExpect(jsonPath("$.spentAmount").value(25000000))
                .andExpect(jsonPath("$.amountSteps[0].code").value("VENUE_CONTRACT"))
                .andExpect(jsonPath("$.amountSteps[0].estimated.min").value(20000000))
                .andExpect(jsonPath("$.amountSteps[0].estimated.max").value(30000000));
    }

    @Test
    void 계획이_없으면_404다() throws Exception {
        when(roadmapService.getBudgetStatus(USER_ID)).thenThrow(new PlanNotFoundException());

        mockMvc.perform(get("/api/v1/plans/me/budget-status").cookie(loggedIn()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("저장된 계획이 없어요."));
    }

    private Cookie loggedIn() {
        return new Cookie(AuthCookieManager.ACCESS_TOKEN_COOKIE, accessTokenProvider.issue(USER_ID));
    }

    /** 담당을 생략한 할 일 추가 요청 */
    private static String createBody(String title) {
        return "{\"stepId\":\"" + ID + "\",\"title\":\"" + title + "\"}";
    }
}
