package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.PublicHttpCache;
import com.athleticaos.backend.dtos.public_api.PublicMatchFeedItemResponse;
import com.athleticaos.backend.dtos.public_api.TeamMatchCounts;
import com.athleticaos.backend.dtos.public_api.TeamMatchesPageResponse;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.TeamMatchesService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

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

@WebMvcTest(controllers = PublicTeamMatchController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PublicTeamMatchControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TeamMatchesService teamMatchesService;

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
    void getPublicTeamMatches_returns200WithPublicCache_andOmitsTournamentPublished() throws Exception {
        UUID matchId = UUID.randomUUID();
        PublicMatchFeedItemResponse item = PublicMatchFeedItemResponse.builder()
                .id(matchId)
                .homeTeamName("Harimau")
                .awayTeamName("Lions")
                .fixtureRef("D1-A01")
                .tournamentPublished(null)
                .build();
        TeamMatchesPageResponse resp = new TeamMatchesPageResponse(
                List.of(item), "upcoming", 0, 10, 1L, 1, false, new TeamMatchCounts(1L, 4L));

        when(teamMatchesService.getPublicTeamMatches(eq("harimau"), eq(null), eq(null), eq(0), eq(null)))
                .thenReturn(resp);

        mockMvc.perform(get("/api/public/teams/harimau/matches"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", PublicHttpCache.CACHE_CONTROL))
                .andExpect(jsonPath("$.view").value("upcoming"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.counts.upcoming").value(1))
                .andExpect(jsonPath("$.counts.results").value(4))
                .andExpect(jsonPath("$.items[0].fixtureRef").value("D1-A01"))
                .andExpect(jsonPath("$.items[0].tournamentPublished").doesNotExist());
    }

    @Test
    void getPublicTeamMatches_unknownTeam_returns404() throws Exception {
        when(teamMatchesService.getPublicTeamMatches(eq("unknown"), any(), any(), eq(0), any()))
                .thenThrow(new EntityNotFoundException("Team not found"));

        mockMvc.perform(get("/api/public/teams/unknown/matches"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getPublicTeamMatches_invalidView_returns400() throws Exception {
        when(teamMatchesService.getPublicTeamMatches(eq("harimau"), eq("bad"), any(), eq(0), any()))
                .thenThrow(new IllegalArgumentException("Invalid view: must be upcoming or results"));

        mockMvc.perform(get("/api/public/teams/harimau/matches?view=bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid view: must be upcoming or results"));
    }
}
