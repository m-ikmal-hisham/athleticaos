package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.PublicHttpCache;
import com.athleticaos.backend.dtos.public_api.PlayerMatchHistoryItemResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;
import com.athleticaos.backend.dtos.public_api.PlayerTournamentSummaryResponse;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.PlayerMatchesService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PublicPlayerMatchController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PublicPlayerMatchControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlayerMatchesService playerMatchesService;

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

    @Test
    void getPublicPlayerMatches_returns200WithPublicCache_andOmitsTournamentPublished() throws Exception {
        UUID matchId = UUID.randomUUID();
        UUID tournamentId = UUID.randomUUID();
        PlayerMatchHistoryItemResponse item = new PlayerMatchHistoryItemResponse(
                matchId,
                LocalDate.of(2026, 10, 24),
                LocalTime.of(15, 30),
                "COMPLETED",
                "NORMAL",
                null,
                new PlayerMatchHistoryItemResponse.TeamRef(UUID.randomUUID(), "Harimau", "HRM", null),
                new PlayerMatchHistoryItemResponse.TeamRef(UUID.randomUUID(), "Lions", "LNS", null),
                24, 12, "W",
                2, 10, 1, 0, 80,
                "STARTER", false,
                new PlayerMatchHistoryItemResponse.TournamentRef(tournamentId, "KL 7s", "kl-7s"),
                "Cup Final", "D1-A01",
                null
        );
        PlayerTournamentSummaryResponse summary = new PlayerTournamentSummaryResponse(
                tournamentId, "KL 7s", "kl-7s",
                LocalDate.of(2026, 10, 24), LocalDate.of(2026, 10, 24),
                1, 2, 10, 80, 1, 0, null);
        PlayerMatchesPageResponse resp = new PlayerMatchesPageResponse(
                List.of(item), 0, 10, 1L, 1, false, List.of(summary));

        when(playerMatchesService.getPublicPlayerMatches(eq("ali-ahmad"), eq(null), eq(0), eq(null)))
                .thenReturn(resp);

        mockMvc.perform(get("/api/public/players/ali-ahmad/matches"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", PublicHttpCache.CACHE_CONTROL))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items[0].matchId").value(matchId.toString()))
                .andExpect(jsonPath("$.items[0].outcome").value("W"))
                .andExpect(jsonPath("$.items[0].fixtureRef").value("D1-A01"))
                .andExpect(jsonPath("$.items[0].tournamentPublished").doesNotExist())
                .andExpect(jsonPath("$.summary[0].name").value("KL 7s"))
                .andExpect(jsonPath("$.summary[0].tournamentPublished").doesNotExist());
    }

    @Test
    void getPublicPlayerMatches_unknownPlayer_returns404() throws Exception {
        when(playerMatchesService.getPublicPlayerMatches(eq("missing-player"), any(), eq(0), any()))
                .thenThrow(new EntityNotFoundException("Player not found"));

        mockMvc.perform(get("/api/public/players/missing-player/matches"))
                .andExpect(status().isNotFound());
    }
}
