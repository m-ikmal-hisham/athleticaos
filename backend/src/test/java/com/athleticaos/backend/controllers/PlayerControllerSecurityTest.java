package com.athleticaos.backend.controllers;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.repositories.PlayerRepository;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.dtos.public_api.PlayerMatchHistoryItemResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;
import com.athleticaos.backend.dtos.public_api.PlayerTournamentSummaryResponse;
import com.athleticaos.backend.services.PlayerMatchesService;
import com.athleticaos.backend.services.PlayerService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlayerController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@SuppressWarnings("null")
public class PlayerControllerSecurityTest {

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
    void anonymousCannotAccessGetPlayerById() throws Exception {
        mockMvc.perform(get("/api/v1/players/{idOrSlug}", UUID.randomUUID()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "PLAYER")
    void getPlayerById_whenOutOfScopeOrMissing_returns404AndCallsInScopeMethod() throws Exception {
        UUID playerId = UUID.randomUUID();
        when(playerService.getPlayerInScope(playerId.toString()))
                .thenThrow(new EntityNotFoundException("Player not found"));

        mockMvc.perform(get("/api/v1/players/{idOrSlug}", playerId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Player not found"));

        verify(playerService).getPlayerInScope(playerId.toString());
        verify(playerService, never()).getPlayerById(any());
        verify(playerService, never()).getPlayerBySlug(any());
    }

    @Test
    @WithMockUser(roles = "PLAYER")
    void getPlayerById_bySlug_whenOutOfScopeOrMissing_returns404AndCallsInScopeMethod() throws Exception {
        String slug = "player-a";
        when(playerService.getPlayerInScope(slug))
                .thenThrow(new EntityNotFoundException("Player not found"));

        mockMvc.perform(get("/api/v1/players/{idOrSlug}", slug))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Player not found"));

        verify(playerService).getPlayerInScope(slug);
        verify(playerService, never()).getPlayerById(any());
        verify(playerService, never()).getPlayerBySlug(any());
    }

    @Test
    @WithMockUser(roles = "PLAYER")
    void getPlayerById_whenInScope_returns200() throws Exception {
        UUID playerId = UUID.randomUUID();
        PlayerResponse mockResponse = PlayerResponse.builder()
                .id(playerId)
                .slug("player-a")
                .firstName("Player")
                .lastName("A")
                .status("ACTIVE")
                .build();

        when(playerService.getPlayerInScope(playerId.toString())).thenReturn(mockResponse);

        mockMvc.perform(get("/api/v1/players/{idOrSlug}", playerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(playerId.toString()));

        verify(playerService).getPlayerInScope(playerId.toString());
    }

    @Test
    @WithMockUser(roles = "CLUB_ADMIN")
    void updatePlayer_whenOutOfScopeOrMissing_returns404AndWritesNoAudit() throws Exception {
        UUID playerId = UUID.randomUUID();
        when(playerService.updatePlayer(eq(playerId), any()))
                .thenThrow(new EntityNotFoundException("Player not found"));

        mockMvc.perform(put("/api/v1/players/{idOrSlug}", playerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"heightCm\": 180}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Player not found"));

        verify(playerService).updatePlayer(eq(playerId), any());
        verify(auditLogger, never()).logPlayerUpdated(any(), any());
    }

    @Test
    @WithMockUser(roles = "CLUB_ADMIN")
    void deletePlayer_whenOutOfScopeOrMissing_returns404AndWritesNoAudit() throws Exception {
        UUID playerId = UUID.randomUUID();
        doThrow(new EntityNotFoundException("Player not found")).when(playerService).deletePlayer(playerId);

        mockMvc.perform(delete("/api/v1/players/{idOrSlug}", playerId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Player not found"));

        verify(playerService).deletePlayer(playerId);
        verify(auditLogger, never()).logPlayerDeleted(any(), any());
    }

    @Test
    void anonymousCannotAccessGetPlayerMatches() throws Exception {
        mockMvc.perform(get("/api/v1/players/{id}/matches", UUID.randomUUID()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ORG_ADMIN")
    void getPlayerMatches_authenticated_returns200WithTournamentPublished() throws Exception {
        UUID playerId = UUID.randomUUID();
        UUID matchId = UUID.randomUUID();
        UUID tournamentId = UUID.randomUUID();
        PlayerMatchHistoryItemResponse item = new PlayerMatchHistoryItemResponse(
                matchId, null, null, "COMPLETED", "NORMAL", null,
                new PlayerMatchHistoryItemResponse.TeamRef(UUID.randomUUID(), "Harimau", "HRM", null),
                new PlayerMatchHistoryItemResponse.TeamRef(UUID.randomUUID(), "Lions", "LNS", null),
                21, 14, "W", 1, 5, 0, 0, 80, "STARTER", false,
                new PlayerMatchHistoryItemResponse.TournamentRef(tournamentId, "Draft Cup", "draft-cup"),
                "Pool A", "D1-A01", false);
        PlayerTournamentSummaryResponse summaryRow = new PlayerTournamentSummaryResponse(
                tournamentId, "Draft Cup", "draft-cup", null, null, 1, 1, 5, 80, 0, 0, false);
        PlayerMatchesPageResponse response = new PlayerMatchesPageResponse(
                java.util.List.of(item), 0, 10, 1L, 1, false, java.util.List.of(summaryRow));

        when(playerMatchesService.getAdminPlayerMatches(eq(playerId), eq(null), eq(0), eq(10)))
                .thenReturn(response);

        mockMvc.perform(get("/api/v1/players/{id}/matches?page=0&size=10", playerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].matchId").value(matchId.toString()))
                .andExpect(jsonPath("$.items[0].outcome").value("W"))
                .andExpect(jsonPath("$.items[0].tournamentPublished").value(false))
                .andExpect(jsonPath("$.summary[0].tournamentId").value(tournamentId.toString()))
                .andExpect(jsonPath("$.summary[0].tournamentPublished").value(false));
    }

    @Test
    @WithMockUser(roles = "CLUB_ADMIN")
    void getPlayerMatches_outOfScopeOrUnknown_returns404() throws Exception {
        UUID playerId = UUID.randomUUID();
        when(playerMatchesService.getAdminPlayerMatches(eq(playerId), any(), eq(0), any()))
                .thenThrow(new EntityNotFoundException("Player not found"));

        mockMvc.perform(get("/api/v1/players/{id}/matches", playerId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Player not found"));
    }
}
