package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.match.MatchResponse;
import com.athleticaos.backend.dtos.public_api.PublicTeamStatsResponse;
import com.athleticaos.backend.dtos.tournament.TournamentResponse;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.enums.MatchEventType;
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
import com.athleticaos.backend.services.stats.PlayerStatsCalculator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PublicTournamentController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, PublicMatchMapper.class})
@SuppressWarnings("null")
class PublicDeletedPlayerRedactionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    private UUID matchId;
    private UUID tournamentId;
    private Team homeTeam;
    private Team awayTeam;

    @BeforeEach
    void setUp() throws Exception {
        doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());

        matchId = UUID.randomUUID();
        tournamentId = UUID.randomUUID();
        homeTeam = Team.builder().id(UUID.randomUUID()).name("Home XV").build();
        awayTeam = Team.builder().id(UUID.randomUUID()).name("Away XV").build();

        when(matchService.getPublicMatchByIdOrCode(matchId.toString())).thenReturn(MatchResponse.builder()
                .id(matchId).tournamentId(tournamentId)
                .homeTeamId(homeTeam.getId()).awayTeamId(awayTeam.getId())
                .homeTeamName("Home XV").awayTeamName("Away XV")
                .homeScore(10).awayScore(0).build());
        when(tournamentService.getTournamentById(tournamentId)).thenReturn(TournamentResponse.builder()
                .id(tournamentId).isPublished(true).status("Ongoing").build());
        when(matchOfficialRepository.findByMatchId(matchId)).thenReturn(List.of());
        when(statisticsService.getPointsForEventType(any(MatchEventType.class)))
                .thenAnswer(inv -> PlayerStatsCalculator.pointsForEventType(inv.getArgument(0)));
        when(statisticsService.calculateTeamMatchStats(any(), any()))
                .thenReturn(PublicTeamStatsResponse.builder().tries(2).build());
    }

    @Test
    @DisplayName("Deleted player in public match events and substitutions exposes no real name and sets removed flags while keeping points")
    void deletedPlayerRedactedInMatchEventsAndSubstitutions() throws Exception {
        Player deletedScorer = Player.builder()
                .id(UUID.randomUUID())
                .deleted(true)
                .slug("secret-deleted")
                .photoUrl("/uploads/secret.jpg")
                .person(Person.builder().firstName("Secret").lastName("Deleted").build())
                .build();
        Player activePlayer = Player.builder()
                .id(UUID.randomUUID())
                .deleted(false)
                .slug("ali-ahmad")
                .person(Person.builder().firstName("Ali").lastName("Ahmad").build())
                .build();

        MatchEvent deletedTry = MatchEvent.builder()
                .minute(12).team(homeTeam).player(deletedScorer)
                .eventType(MatchEventType.TRY).build();
        MatchEvent activeTry = MatchEvent.builder()
                .minute(25).team(homeTeam).player(activePlayer)
                .eventType(MatchEventType.TRY).build();
        MatchEvent subWithDeletedIn = MatchEvent.builder()
                .minute(40).team(homeTeam).player(activePlayer).relatedPlayer(deletedScorer)
                .eventType(MatchEventType.SUBSTITUTION)
                .notes("OUT: Ali Ahmad | IN: Secret Deleted")
                .build();

        when(matchEventRepository.findByMatchId(matchId))
                .thenReturn(List.of(deletedTry, activeTry, subWithDeletedIn));

        MvcResult result = mockMvc.perform(get("/api/public/matches/{id}", matchId))
                .andExpect(status().isOk())
                .andReturn();

        String raw = result.getResponse().getContentAsString();
        assertThat(raw).doesNotContain("Secret");
        assertThat(raw).doesNotContain("Deleted");
        assertThat(raw).doesNotContain("secret-deleted");
        assertThat(raw).doesNotContain("secret.jpg");

        JsonNode events = objectMapper.readTree(raw).get("events");
        assertThat(events).hasSize(3);

        // Deleted scorer: no name, flag true, points preserved
        assertThat(events.get(0).get("playerName").isNull()).isTrue();
        assertThat(events.get(0).get("playerRemoved").asBoolean()).isTrue();
        assertThat(events.get(0).get("points").asInt()).isEqualTo(5);

        // Active player: real name kept, flag false
        assertThat(events.get(1).get("playerName").asText()).isEqualTo("Ali Ahmad");
        assertThat(events.get(1).get("playerRemoved").asBoolean()).isFalse();

        // Substitution: outgoing active player kept, incoming deleted player redacted (not read from notes!)
        assertThat(events.get(2).get("playerName").asText()).isEqualTo("Ali Ahmad");
        assertThat(events.get(2).get("playerRemoved").asBoolean()).isFalse();
        assertThat(events.get(2).get("playerInName").isNull()).isTrue();
        assertThat(events.get(2).get("playerInRemoved").asBoolean()).isTrue();
    }
}
