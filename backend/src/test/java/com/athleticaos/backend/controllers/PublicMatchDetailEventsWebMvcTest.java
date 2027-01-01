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
import com.athleticaos.backend.utils.MatchEventNotes;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PublicTournamentController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, PublicMatchMapper.class})
@SuppressWarnings("null")
class PublicMatchDetailEventsWebMvcTest {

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
                .id(matchId)
                .tournamentId(tournamentId)
                .homeTeamId(homeTeam.getId())
                .awayTeamId(awayTeam.getId())
                .homeTeamName("Home XV")
                .awayTeamName("Away XV")
                .homeScore(12)
                .awayScore(5)
                .build());
        when(tournamentService.getTournamentById(tournamentId)).thenReturn(TournamentResponse.builder()
                .id(tournamentId)
                .isPublished(true)
                .status("PUBLISHED")
                .build());
        when(matchOfficialRepository.findByMatchId(matchId)).thenReturn(List.of());
        when(statisticsService.getPointsForEventType(any(MatchEventType.class)))
                .thenAnswer(inv -> PlayerStatsCalculator.pointsForEventType(inv.getArgument(0)));
        when(statisticsService.calculateTeamMatchStats(any(), any()))
                .thenReturn(PublicTeamStatsResponse.builder().build());
    }

    private Player player(String first, String last) {
        return Player.builder()
                .id(UUID.randomUUID())
                .person(Person.builder().firstName(first).lastName(last).build())
                .build();
    }

    @Test
    @DisplayName("GET /api/public/matches/{id} excludes INJURY and OTHER, omits notes, maps playerInName and secondYellow, and passes full events to stats")
    void publicMatchEvents_filtersMapsAndPreservesStatsInput() throws Exception {
        Player scorer = player("Ali", "Ahmad");
        Player subOut = player("Bala", "Subra");
        Player subIn = player("Chong", "Wei");

        MatchEvent tryEvent = MatchEvent.builder()
                .minute(10)
                .team(homeTeam)
                .player(scorer)
                .relatedPlayer(subIn) // non-sub must NOT expose playerInName
                .eventType(MatchEventType.TRY)
                .notes("Corner try | IN: Ignored Name")
                .build();

        MatchEvent injuryEvent = MatchEvent.builder()
                .minute(15)
                .team(homeTeam)
                .player(scorer)
                .eventType(MatchEventType.INJURY)
                .notes("Suspected concussion - sent to hospital")
                .build();

        MatchEvent otherEvent = MatchEvent.builder()
                .minute(20)
                .team(awayTeam)
                .eventType(MatchEventType.OTHER)
                .notes("Internal referee remark")
                .build();

        MatchEvent subWithRelatedPlayer = MatchEvent.builder()
                .minute(30)
                .team(homeTeam)
                .player(subOut)
                .relatedPlayer(subIn)
                .eventType(MatchEventType.SUBSTITUTION)
                .notes("OUT: Bala Subra | IN: Stale Note Name")
                .build();

        MatchEvent subFromLegacyNote = MatchEvent.builder()
                .minute(40)
                .team(homeTeam)
                .player(subOut)
                .eventType(MatchEventType.SUBSTITUTION)
                .notes("OUT: Bala Subra | IN: Danial Hakim")
                .build();

        MatchEvent subWithoutInPlayer = MatchEvent.builder()
                .minute(45)
                .team(homeTeam)
                .player(subOut)
                .eventType(MatchEventType.SUBSTITUTION)
                .notes("Tactical substitution")
                .build();

        MatchEvent autoRedCard = MatchEvent.builder()
                .minute(55)
                .team(awayTeam)
                .player(scorer)
                .eventType(MatchEventType.RED_CARD)
                .notes(MatchEventNotes.AUTOMATIC_RED_CARD_NOTE)
                .build();

        MatchEvent straightRedCard = MatchEvent.builder()
                .minute(65)
                .team(awayTeam)
                .player(subOut)
                .eventType(MatchEventType.RED_CARD)
                .notes("Dangerous tackle")
                .build();

        List<MatchEvent> allEvents = List.of(
                tryEvent,
                injuryEvent,
                otherEvent,
                subWithRelatedPlayer,
                subFromLegacyNote,
                subWithoutInPlayer,
                autoRedCard,
                straightRedCard
        );
        when(matchEventRepository.findByMatchId(matchId)).thenReturn(allEvents);

        MvcResult result = mockMvc.perform(get("/api/public/matches/{id}", matchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events.length()").value(6))
                .andExpect(jsonPath("$.events[*].notes").doesNotExist())
                .andReturn();

        String rawJson = result.getResponse().getContentAsString();
        assertThat(rawJson).doesNotContain("\"notes\"");
        assertThat(rawJson).doesNotContain("INJURY");
        assertThat(rawJson).doesNotContain("OTHER");
        assertThat(rawJson).doesNotContain("concussion");
        assertThat(rawJson).doesNotContain("Internal referee remark");

        JsonNode events = objectMapper.readTree(rawJson).get("events");
        assertThat(events).hasSize(6);

        // 0: TRY (allowed, points from getPointsForEventType, playerInName null, secondYellow false)
        JsonNode tryNode = events.get(0);
        assertThat(tryNode.get("eventType").asText()).isEqualTo("TRY");
        assertThat(tryNode.get("points").asInt()).isEqualTo(5);
        assertThat(tryNode.get("playerInName").isNull()).isTrue();
        assertThat(tryNode.has("secondYellow")).isTrue();
        assertThat(tryNode.get("secondYellow").asBoolean()).isFalse();

        // 1: SUBSTITUTION with relatedPlayer -> uses relatedPlayer's person name
        JsonNode subRelNode = events.get(1);
        assertThat(subRelNode.get("eventType").asText()).isEqualTo("SUBSTITUTION");
        assertThat(subRelNode.get("playerInName").asText()).isEqualTo("Chong Wei");
        assertThat(subRelNode.has("secondYellow")).isTrue();
        assertThat(subRelNode.get("secondYellow").asBoolean()).isFalse();

        // 2: SUBSTITUTION with legacy note -> extracts name after " | IN: "
        JsonNode subNoteNode = events.get(2);
        assertThat(subNoteNode.get("eventType").asText()).isEqualTo("SUBSTITUTION");
        assertThat(subNoteNode.get("playerInName").asText()).isEqualTo("Danial Hakim");
        assertThat(subNoteNode.has("secondYellow")).isTrue();
        assertThat(subNoteNode.get("secondYellow").asBoolean()).isFalse();

        // 3: SUBSTITUTION with neither relatedPlayer nor legacy note -> null
        JsonNode subNullNode = events.get(3);
        assertThat(subNullNode.get("eventType").asText()).isEqualTo("SUBSTITUTION");
        assertThat(subNullNode.get("playerInName").isNull()).isTrue();
        assertThat(subNullNode.has("secondYellow")).isTrue();
        assertThat(subNullNode.get("secondYellow").asBoolean()).isFalse();

        // 4: Automatic RED_CARD -> secondYellow is true
        JsonNode autoRedNode = events.get(4);
        assertThat(autoRedNode.get("eventType").asText()).isEqualTo("RED_CARD");
        assertThat(autoRedNode.has("secondYellow")).isTrue();
        assertThat(autoRedNode.get("secondYellow").asBoolean()).isTrue();

        // 5: Normal RED_CARD -> secondYellow is false (and key is present)
        JsonNode straightRedNode = events.get(5);
        assertThat(straightRedNode.get("eventType").asText()).isEqualTo("RED_CARD");
        assertThat(straightRedNode.has("secondYellow")).isTrue();
        assertThat(straightRedNode.get("secondYellow").asBoolean()).isFalse();

        // Team stats must still receive the full, unfiltered event list for both teams
        verify(statisticsService).calculateTeamMatchStats(allEvents, "Home XV");
        verify(statisticsService).calculateTeamMatchStats(allEvents, "Away XV");
        verify(statisticsService).getPointsForEventType(MatchEventType.TRY);
    }
}
