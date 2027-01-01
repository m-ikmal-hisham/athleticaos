package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceBreakdownResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceHourlyResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceSummaryResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceTopResponse;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.analytics.AudienceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AudienceController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@SuppressWarnings("null")
class AudienceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AudienceService audienceService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() throws Exception {
        doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());
    }

    // ─── Security: Super Admin succeeds on all endpoints ─────────────────────────────

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_canAccessSummary() throws Exception {
        LocalDate from = LocalDate.of(2026, 12, 4);
        LocalDate to = LocalDate.of(2026, 12, 10);
        when(audienceService.getSummary(from, to, null, null, null))
                .thenReturn(new AudienceSummaryResponse(
                        from, to, 100, 40, "visitor_days", true, false, null, 70, 70.0, 30, 30.0, List.of()));

        mockMvc.perform(get("/api/admin/audience/summary")
                        .param("from", "2026-12-04")
                        .param("to", "2026-12-10"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_canAccessBreakdown() throws Exception {
        LocalDate from = LocalDate.of(2026, 12, 4);
        LocalDate to = LocalDate.of(2026, 12, 10);
        when(audienceService.getBreakdown(from, to, "device", null, null, null))
                .thenReturn(new AudienceBreakdownResponse("device", "visitor_days", false, null, 100, List.of()));

        mockMvc.perform(get("/api/admin/audience/breakdown")
                        .param("from", "2026-12-04")
                        .param("to", "2026-12-10")
                        .param("dimension", "device"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_canAccessTop() throws Exception {
        LocalDate from = LocalDate.of(2026, 12, 4);
        LocalDate to = LocalDate.of(2026, 12, 10);
        when(audienceService.getTopEntities(from, to, "tournament"))
                .thenReturn(new AudienceTopResponse("tournament", "visitor_days", false, null, List.of()));

        mockMvc.perform(get("/api/admin/audience/top")
                        .param("from", "2026-12-04")
                        .param("to", "2026-12-10")
                        .param("entityType", "tournament"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_canAccessHourly() throws Exception {
        LocalDate day = LocalDate.of(2026, 12, 10);
        when(audienceService.getHourly(day, null, null, null))
                .thenReturn(new AudienceHourlyResponse(day, true, 50, 20, List.of()));

        mockMvc.perform(get("/api/admin/audience/hourly")
                        .param("day", "2026-12-10"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_canExportCsvWithHeaders() throws Exception {
        LocalDate from = LocalDate.of(2026, 12, 4);
        LocalDate to = LocalDate.of(2026, 12, 10);
        when(audienceService.exportCsv(from, to, null, null, null))
                .thenReturn("day,page_type,device,lang,views,visitors\n2026-12-10,home,phone,en,10,5\n");

        mockMvc.perform(get("/api/admin/audience/export.csv")
                        .param("from", "2026-12-04")
                        .param("to", "2026-12-10"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string("Content-Disposition", containsString("audience-2026-12-04-to-2026-12-10.csv")))
                .andExpect(content().string(containsString("2026-12-10,home,phone,en,10,5")));
    }

    // ─── Security: Non-super-admin and anonymous denied ──────────────────────────────

    @Test
    @WithMockUser(roles = "ORG_ADMIN")
    void orgAdmin_isForbiddenOnAllEndpoints() throws Exception {
        mockMvc.perform(get("/api/admin/audience/summary").param("from", "2026-12-04").param("to", "2026-12-10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/breakdown").param("from", "2026-12-04").param("to", "2026-12-10").param("dimension", "device"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/top").param("from", "2026-12-04").param("to", "2026-12-10").param("entityType", "tournament"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/hourly").param("day", "2026-12-10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/export.csv").param("from", "2026-12-04").param("to", "2026-12-10"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "CLUB_ADMIN")
    void clubAdmin_isForbiddenOnAllEndpoints() throws Exception {
        mockMvc.perform(get("/api/admin/audience/summary").param("from", "2026-12-04").param("to", "2026-12-10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/breakdown").param("from", "2026-12-04").param("to", "2026-12-10").param("dimension", "device"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/top").param("from", "2026-12-04").param("to", "2026-12-10").param("entityType", "tournament"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/hourly").param("day", "2026-12-10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/export.csv").param("from", "2026-12-04").param("to", "2026-12-10"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymous_isDeniedOnAllEndpoints() throws Exception {
        mockMvc.perform(get("/api/admin/audience/summary").param("from", "2026-12-04").param("to", "2026-12-10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/breakdown").param("from", "2026-12-04").param("to", "2026-12-10").param("dimension", "device"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/top").param("from", "2026-12-04").param("to", "2026-12-10").param("entityType", "tournament"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/hourly").param("day", "2026-12-10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audience/export.csv").param("from", "2026-12-04").param("to", "2026-12-10"))
                .andExpect(status().isForbidden());
    }

    // ─── Parameter Validation (400 Bad Request) ──────────────────────────────────────

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void badParameters_return400() throws Exception {
        when(audienceService.getSummary(eq(LocalDate.of(2025, 1, 1)), eq(LocalDate.of(2026, 12, 10)), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("Date range cannot exceed 366 days."));
        mockMvc.perform(get("/api/admin/audience/summary")
                        .param("from", "2025-01-01")
                        .param("to", "2026-12-10"))
                .andExpect(status().isBadRequest());

        when(audienceService.getSummary(eq(LocalDate.of(2026, 12, 10)), eq(LocalDate.of(2026, 12, 4)), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("Parameter 'from' must not be after 'to'."));
        mockMvc.perform(get("/api/admin/audience/summary")
                        .param("from", "2026-12-10")
                        .param("to", "2026-12-04"))
                .andExpect(status().isBadRequest());

        when(audienceService.getSummary(eq(LocalDate.of(2026, 12, 10)), eq(LocalDate.of(2026, 12, 20)), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("Parameter 'to' cannot be in the future."));
        mockMvc.perform(get("/api/admin/audience/summary")
                        .param("from", "2026-12-10")
                        .param("to", "2026-12-20"))
                .andExpect(status().isBadRequest());

        when(audienceService.getBreakdown(any(), any(), eq("browser"), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("Invalid dimension 'browser'."));
        mockMvc.perform(get("/api/admin/audience/breakdown")
                        .param("from", "2026-12-04")
                        .param("to", "2026-12-10")
                        .param("dimension", "browser"))
                .andExpect(status().isBadRequest());

        // Malformed ISO date caught by Spring -> GlobalExceptionHandler 400
        mockMvc.perform(get("/api/admin/audience/summary")
                        .param("from", "not-a-date")
                        .param("to", "2026-12-10"))
                .andExpect(status().isBadRequest());

        // Missing required param -> 400
        mockMvc.perform(get("/api/admin/audience/summary")
                        .param("from", "2026-12-04"))
                .andExpect(status().isBadRequest());
    }
}
