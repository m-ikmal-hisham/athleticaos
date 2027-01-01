package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.match.MatchResponse;
import com.athleticaos.backend.dtos.public_api.PublicTeamStatsResponse;
import com.athleticaos.backend.dtos.stats.TournamentStatsSummaryResponse;
import com.athleticaos.backend.dtos.stats.leaderboard.TournamentLeaderboardResponse;
import com.athleticaos.backend.dtos.tournament.TournamentResponse;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.mappers.PublicMatchMapper;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchOfficialRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.TournamentStageRepository;
import com.athleticaos.backend.repositories.TournamentTeamRepository;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.MatchLineupService;
import com.athleticaos.backend.services.MatchService;
import com.athleticaos.backend.services.StandingsService;
import com.athleticaos.backend.services.StatisticsService;
import com.athleticaos.backend.services.TournamentCategoryService;
import com.athleticaos.backend.services.TournamentService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PublicTournamentController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, PublicMatchMapper.class})
@SuppressWarnings("null")
class PublicTournamentVisibilityWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private TournamentService tournamentService;
    @MockitoBean private MatchService matchService;
    @MockitoBean private StandingsService standingsService;
    @MockitoBean private TournamentTeamRepository tournamentTeamRepository;
    @MockitoBean private MatchEventRepository matchEventRepository;
    @MockitoBean private MatchRepository matchRepository;
    @MockitoBean private OrganisationRepository organisationRepository;
    @MockitoBean private TournamentCategoryService categoryService;
    @MockitoBean private StatisticsService statisticsService;
    @MockitoBean private MatchOfficialRepository matchOfficialRepository;
    @MockitoBean private TournamentStageRepository stageRepository;
    @MockitoBean private MatchLineupService matchLineupService;
    @MockitoBean private JwtAuthenticationFilter jwtAuthenticationFilter;
    @MockitoBean private UserDetailsService userDetailsService;

    private UUID publishedId;
    private UUID unpublishedId;
    private UUID draftUpperId;
    private UUID draftLowerId;
    private UUID missingStatusId;
    private UUID deletedId;

    @BeforeEach
    void setUp() throws Exception {
        doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());

        publishedId = UUID.randomUUID();
        unpublishedId = UUID.randomUUID();
        draftUpperId = UUID.randomUUID();
        draftLowerId = UUID.randomUUID();
        missingStatusId = UUID.randomUUID();
        deletedId = UUID.randomUUID();

        when(tournamentService.getTournamentById(publishedId)).thenReturn(TournamentResponse.builder()
                .id(publishedId).name("Published Cup").isPublished(true).status("Upcoming").build());
        when(tournamentService.getTournamentById(unpublishedId)).thenReturn(TournamentResponse.builder()
                .id(unpublishedId).name("Unpublished Cup").isPublished(false).status("Upcoming").build());
        when(tournamentService.getTournamentById(draftUpperId)).thenReturn(TournamentResponse.builder()
                .id(draftUpperId).name("Draft Upper").isPublished(true).status("DRAFT").build());
        when(tournamentService.getTournamentById(draftLowerId)).thenReturn(TournamentResponse.builder()
                .id(draftLowerId).name("Draft Lower").isPublished(true).status("draft").build());
        when(tournamentService.getTournamentById(missingStatusId)).thenReturn(TournamentResponse.builder()
                .id(missingStatusId).name("No Status").isPublished(true).status(null).build());
        when(tournamentService.getTournamentById(deletedId))
                .thenThrow(new EntityNotFoundException("Tournament not found"));

        when(tournamentTeamRepository.findByTournamentIdWithTeamAndOrganisation(any())).thenReturn(List.of());
        when(categoryService.getCategoriesByTournament(any())).thenReturn(List.of());
        when(matchService.getMatchesByTournament(any())).thenReturn(List.of());
        when(matchOfficialRepository.findByTournamentIdWithDetails(any())).thenReturn(List.of());
        when(standingsService.getStandings(any())).thenReturn(List.of());
        when(standingsService.getPlacementRoundRobins(any(), any())).thenReturn(List.of());

        when(statisticsService.getPublicTournamentStats(any(), any()))
                .thenReturn(com.athleticaos.backend.dtos.public_api.PublicTournamentStatsResponse.builder()
                        .topScorers(List.of()).topOffenders(List.of()).topTeams(List.of()).topTryScorers(List.of()).build());
        when(statisticsService.calculateTeamMatchStats(any(), any()))
                .thenReturn(PublicTeamStatsResponse.builder().build());
        when(matchEventRepository.findByMatchId(any())).thenReturn(List.of());
        when(matchOfficialRepository.findByMatchId(any())).thenReturn(List.of());
        when(matchLineupService.getPublicLineup(any(), any())).thenReturn(List.of());
    }

    @Test
    @DisplayName("Tournament sub-endpoints allow published non-draft and return 404 for unpublished, draft, missing status, and deleted")
    void tournamentEndpointsEnforceSharedVisibilityRule() throws Exception {
        List<String> paths = List.of(
                "/api/public/tournaments/{id}",
                "/api/public/tournaments/{id}/matches",
                "/api/public/tournaments/{id}/standings",
                "/api/public/tournaments/{id}/placement-round-robins",
                "/api/public/tournaments/{id}/stats"
        );

        for (String path : paths) {
            mockMvc.perform(get(path, publishedId)).andExpect(status().isOk());
            mockMvc.perform(get(path, unpublishedId)).andExpect(status().isNotFound());
            mockMvc.perform(get(path, draftUpperId)).andExpect(status().isNotFound());
            mockMvc.perform(get(path, draftLowerId)).andExpect(status().isNotFound());
            mockMvc.perform(get(path, missingStatusId)).andExpect(status().isNotFound());
            mockMvc.perform(get(path, deletedId)).andExpect(status().isNotFound());
        }
    }

    @Test
    @DisplayName("Public match detail and lineups return 404 for unpublished, draft, missing status, and deleted tournaments")
    void matchDetailAndLineupsEnforceSharedVisibilityRule() throws Exception {
        UUID pubMatch = UUID.randomUUID();
        UUID unpubMatch = UUID.randomUUID();
        UUID draftMatch = UUID.randomUUID();

        when(matchService.getPublicMatchByIdOrCode(pubMatch.toString())).thenReturn(MatchResponse.builder()
                .id(pubMatch).tournamentId(publishedId).homeTeamId(UUID.randomUUID()).awayTeamId(UUID.randomUUID())
                .homeTeamName("Home").awayTeamName("Away").build());
        when(matchService.getPublicMatchByIdOrCode(unpubMatch.toString()))
                .thenThrow(new EntityNotFoundException("Match not found"));
        when(matchService.getPublicMatchByIdOrCode(draftMatch.toString()))
                .thenThrow(new EntityNotFoundException("Match not found"));

        mockMvc.perform(get("/api/public/matches/{id}", pubMatch)).andExpect(status().isOk());
        mockMvc.perform(get("/api/public/matches/{id}", unpubMatch)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/matches/{id}", draftMatch)).andExpect(status().isNotFound());

        mockMvc.perform(get("/api/public/matches/{id}/lineups", pubMatch)).andExpect(status().isOk());
        mockMvc.perform(get("/api/public/matches/{id}/lineups", unpubMatch)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/matches/{id}/lineups", draftMatch)).andExpect(status().isNotFound());
    }
}
