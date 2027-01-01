package com.athleticaos.backend.controllers;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.player.PlayerExportResult;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.repositories.PlayerRepository;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.PlayerMatchesService;
import com.athleticaos.backend.services.PlayerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlayerController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@SuppressWarnings("null")
class PlayerExportControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlayerService playerService;

    @MockitoBean
    private PlayerMatchesService playerMatchesService;

    @MockitoBean
    private PlayerRepository playerRepository;

    @MockitoBean
    private AuditLogger auditLogger;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() throws Exception {
        org.mockito.Mockito.doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());
    }

    @Test
    void anonymousCannotExport() throws Exception {
        mockMvc.perform(get("/api/v1/players/export"))
                .andExpect(status().isForbidden());
        verify(playerService, never()).exportPlayersCsv(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @WithMockUser(authorities = "ROLE_PLAYER")
    void playerRoleCannotExport() throws Exception {
        mockMvc.perform(get("/api/v1/players/export"))
                .andExpect(status().isForbidden());
        verify(playerService, never()).exportPlayersCsv(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @WithMockUser(authorities = "ROLE_TEAM_MANAGER")
    void teamManagerCannotExport() throws Exception {
        mockMvc.perform(get("/api/v1/players/export"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "ROLE_ORG_ADMIN")
    void orgAdminCannotExport() throws Exception {
        mockMvc.perform(get("/api/v1/players/export"))
                .andExpect(status().isForbidden());
        verify(playerService, never()).exportPlayersCsv(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @WithMockUser(authorities = "ROLE_CLUB_ADMIN")
    void clubAdminCannotExport() throws Exception {
        mockMvc.perform(get("/api/v1/players/export"))
                .andExpect(status().isForbidden());
        verify(playerService, never()).exportPlayersCsv(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @WithMockUser(authorities = "ROLE_SUPER_ADMIN")
    void activityLogRecordsOnlyKnownStatuses() throws Exception {
        when(playerService.exportPlayersCsv(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PlayerExportResult(new byte[0], 0));

        mockMvc.perform(get("/api/v1/players/export").param("status", "x".repeat(600)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/players/export").param("status", "active"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<String> details = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(auditLogger, org.mockito.Mockito.times(2))
                .logBulkAction(eq("PLAYER_EXPORT"), eq("PLAYER"), details.capture(), any());
        org.assertj.core.api.Assertions.assertThat(details.getAllValues().get(0))
                .contains("status=unrecognised").doesNotContain("xxx").hasSizeLessThan(500);
        org.assertj.core.api.Assertions.assertThat(details.getAllValues().get(1)).contains("status=ACTIVE");
    }

    @Test
    @WithMockUser(authorities = "ROLE_SUPER_ADMIN")
    void superAdminCanExportWithFiltersAndIsAudited() throws Exception {
        UUID teamId = UUID.randomUUID();
        byte[] csv = "Registration No,First Name\r\n".getBytes(StandardCharsets.UTF_8);
        when(playerService.exportPlayersCsv(null, null, null, teamId, 2010, "FEMALE", null))
                .thenReturn(new PlayerExportResult(csv, 0));

        mockMvc.perform(get("/api/v1/players/export")
                        .param("teamId", teamId.toString())
                        .param("birthYear", "2010")
                        .param("gender", "FEMALE"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.startsWith("attachment; filename=\"players-")));

        verify(auditLogger).logBulkAction(eq("PLAYER_EXPORT"), eq("PLAYER"), anyString(), any());
    }

    @Test
    @WithMockUser(authorities = "ROLE_SUPER_ADMIN")
    void invalidGenderIsBadRequest() throws Exception {
        when(playerService.exportPlayersCsv(any(), any(), any(), any(), any(), eq("X"), any()))
                .thenThrow(new IllegalArgumentException("Gender must be MALE or FEMALE."));

        mockMvc.perform(get("/api/v1/players/export").param("gender", "X"))
                .andExpect(status().isBadRequest());
    }
}
