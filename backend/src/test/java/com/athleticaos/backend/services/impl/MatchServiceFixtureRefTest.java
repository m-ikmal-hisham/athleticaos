package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.match.MatchResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.repositories.EventRepository;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchLineupRepository;
import com.athleticaos.backend.repositories.MatchOfficialRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.MediaAssetRepository;
import com.athleticaos.backend.repositories.PlayerSuspensionRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.repositories.TournamentStageRepository;
import com.athleticaos.backend.repositories.TournamentVenueRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.BracketService;
import com.athleticaos.backend.services.PlayerSuspensionService;
import com.athleticaos.backend.services.ProgressionService;
import com.athleticaos.backend.services.StatisticsService;
import com.athleticaos.backend.services.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("null")
class MatchServiceFixtureRefTest {

    @Mock private MatchRepository matchRepository;
    @Mock private TournamentRepository tournamentRepository;
    @Mock private TeamRepository teamRepository;
    @Mock private MatchEventRepository matchEventRepository;
    @Mock private UserService userService;
    @Mock private AuditLogger auditLogger;
    @Mock private PlayerSuspensionService suspensionService;
    @Mock private MatchLineupRepository matchLineupRepository;
    @Mock private MatchOfficialRepository matchOfficialRepository;
    @Mock private PlayerSuspensionRepository playerSuspensionRepository;
    @Mock private MediaAssetRepository mediaAssetRepository;
    @Mock private EventRepository eventRepository;
    @Mock private StatisticsService statisticsService;
    @Mock private TournamentStageRepository stageRepository;
    @Mock private ProgressionService progressionService;
    @Mock private BracketService bracketService;
    @Mock private TournamentVenueRepository venueRepository;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private AccessScopeService accessScopeService;

    private MatchServiceImpl matchService;

    @BeforeEach
    void setUp() {
        matchService = new MatchServiceImpl(
                matchRepository,
                tournamentRepository,
                teamRepository,
                matchEventRepository,
                userService,
                auditLogger,
                suspensionService,
                matchLineupRepository,
                matchOfficialRepository,
                playerSuspensionRepository,
                mediaAssetRepository,
                eventRepository,
                statisticsService,
                stageRepository,
                progressionService,
                bracketService,
                venueRepository,
                transactionManager,
                accessScopeService
        );
    }

    @Test
    @DisplayName("getMatchesByTournament loads venues once and computes fixtureRef for all matches without per-match queries")
    void getMatchesByTournamentComputesRefsOnceWithoutNPlusOne() {
        UUID tournamentId = UUID.randomUUID();
        LocalDate start = LocalDate.of(2026, 7, 10);
        Tournament tournament = Tournament.builder()
                .id(tournamentId)
                .name("KL 7s")
                .slug("kl-7s")
                .startDate(start)
                .endDate(start.plusDays(1))
                .build();

        TournamentVenue venueA = TournamentVenue.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Pitch A")
                .shortName("A")
                .displayOrder(0)
                .deleted(false)
                .build();
        TournamentVenue venueB = TournamentVenue.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Eva Field")
                .shortName("EVA")
                .displayOrder(1)
                .deleted(false)
                .build();

        Team home = Team.builder().id(UUID.randomUUID()).name("Tigers").build();
        Team away = Team.builder().id(UUID.randomUUID()).name("Lions").build();

        Match m1 = Match.builder()
                .id(UUID.randomUUID()).tournament(tournament)
                .homeTeam(home).awayTeam(away)
                .matchDate(start).kickOffTime(LocalTime.of(9, 0))
                .tournamentVenue(venueA).venue("Pitch A")
                .matchNumber(1).status(MatchStatus.SCHEDULED).deleted(false).build();
        Match m2 = Match.builder()
                .id(UUID.randomUUID()).tournament(tournament)
                .homeTeam(home).awayTeam(away)
                .matchDate(start).kickOffTime(LocalTime.of(9, 30))
                .tournamentVenue(venueA).venue("Pitch A")
                .matchNumber(2).status(MatchStatus.SCHEDULED).deleted(false).build();
        Match m3 = Match.builder()
                .id(UUID.randomUUID()).tournament(tournament)
                .homeTeam(home).awayTeam(away)
                .matchDate(start.plusDays(1)).kickOffTime(LocalTime.of(10, 0))
                .tournamentVenue(venueB).venue("Eva Field")
                .matchNumber(1).status(MatchStatus.SCHEDULED).deleted(false).build();
        Match unscheduled = Match.builder()
                .id(UUID.randomUUID()).tournament(tournament)
                .homeTeam(home).awayTeam(away)
                .matchDate(null).kickOffTime(null)
                .tournamentVenue(venueA).venue("Pitch A")
                .matchNumber(3).status(MatchStatus.SCHEDULED).deleted(false).build();

        when(tournamentRepository.findById(tournamentId)).thenReturn(Optional.of(tournament));
        when(matchRepository.findByTournamentId(tournamentId)).thenReturn(List.of(m1, m2, m3, unscheduled));
        when(venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId))
                .thenReturn(List.of(venueA, venueB));

        List<MatchResponse> responses = matchService.getMatchesByTournament(tournamentId);

        assertThat(responses).hasSize(4);
        assertThat(responses.get(0).getFixtureRef()).isEqualTo("D1-A01");
        assertThat(responses.get(1).getFixtureRef()).isEqualTo("D1-A02");
        assertThat(responses.get(2).getFixtureRef()).isEqualTo("D2-EVA-01");
        assertThat(responses.get(3).getFixtureRef()).isNull();

        verify(tournamentRepository, times(1)).findById(tournamentId);
        verify(matchRepository, times(1)).findByTournamentId(tournamentId);
        verify(venueRepository, times(1))
                .findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId);
        verify(matchRepository, never()).findFixtureRowsByTournamentId(any());
        verify(matchRepository, never()).findFixtureRowsByTournamentIdIn(any());
        verify(matchRepository, never()).findById(any());
    }

    @Test
    @DisplayName("getMatchesByTournament and getMatchById format feeder placeholders with feeder fixtureRef without extra queries")
    void feederPlaceholdersUseFixtureRefInListAndSingleMatchPaths() {
        UUID tournamentId = UUID.randomUUID();
        LocalDate start = LocalDate.of(2026, 7, 10);
        Tournament tournament = Tournament.builder()
                .id(tournamentId)
                .name("KL 7s")
                .slug("kl-7s")
                .startDate(start)
                .endDate(start.plusDays(1))
                .build();

        TournamentVenue venueA = TournamentVenue.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Pitch A")
                .shortName("A")
                .displayOrder(0)
                .deleted(false)
                .build();
        TournamentVenue venueB = TournamentVenue.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Eva Field")
                .shortName("EVA")
                .displayOrder(1)
                .deleted(false)
                .build();

        UUID targetId = UUID.randomUUID();
        Match feeder1 = Match.builder()
                .id(UUID.randomUUID()).tournament(tournament)
                .matchDate(start).kickOffTime(LocalTime.of(9, 0))
                .tournamentVenue(venueB).venue("Eva Field")
                .matchNumber(1).matchCode("SF-1")
                .nextMatchIdForWinner(targetId).winnerSlot("HOME")
                .status(MatchStatus.SCHEDULED).deleted(false).build();
        Match feeder2Unscheduled = Match.builder()
                .id(UUID.randomUUID()).tournament(tournament)
                .matchDate(null).kickOffTime(null)
                .tournamentVenue(venueB).venue("Eva Field")
                .matchNumber(2).matchCode("SF-2")
                .nextMatchIdForLoser(targetId).loserSlot("AWAY")
                .status(MatchStatus.SCHEDULED).deleted(false).build();
        Match target = Match.builder()
                .id(targetId).tournament(tournament)
                .matchDate(start).kickOffTime(LocalTime.of(14, 0))
                .tournamentVenue(venueA).venue("Pitch A")
                .matchNumber(3).matchCode("FINAL")
                .homeTeamPlaceholder("Winner SF-1")
                .awayTeamPlaceholder("Lose SF-2")
                .status(MatchStatus.SCHEDULED).deleted(false).build();

        when(tournamentRepository.findById(tournamentId)).thenReturn(Optional.of(tournament));
        when(matchRepository.findByTournamentId(tournamentId)).thenReturn(List.of(feeder1, feeder2Unscheduled, target));
        when(venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId))
                .thenReturn(List.of(venueA, venueB));

        // 1. List path
        List<MatchResponse> listResponses = matchService.getMatchesByTournament(tournamentId);
        MatchResponse listTarget = listResponses.stream()
                .filter(r -> targetId.equals(r.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(listTarget.getFixtureRef()).isEqualTo("D1-A01");
        assertThat(listTarget.getHomeTeamPlaceholder()).isEqualTo("Winner D1-EVA-01");
        assertThat(listTarget.getHomeTeamName()).isEqualTo("Winner D1-EVA-01");
        // Unscheduled feeder has no ref -> falls back to match number + cross-venue name
        assertThat(listTarget.getAwayTeamPlaceholder()).isEqualTo("Lose 2 (Eva Field)");

        // 2. Single-match path reuses one tournament fixture-row query + one venue query
        when(matchRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(targetId, "HOME")).thenReturn(List.of(feeder1));
        when(matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(targetId, "AWAY")).thenReturn(List.of());
        when(matchRepository.findByNextMatchIdForLoserAndLoserSlot(targetId, "AWAY")).thenReturn(List.of(feeder2Unscheduled));
        when(matchRepository.findFixtureRowsByTournamentId(tournamentId)).thenReturn(List.of(
                new com.athleticaos.backend.services.fixture.FixtureMatchRow(
                        feeder1.getId(), tournamentId, start, start, LocalTime.of(9, 0), venueB.getId(), "Eva Field", 1),
                new com.athleticaos.backend.services.fixture.FixtureMatchRow(
                        feeder2Unscheduled.getId(), tournamentId, start, null, null, venueB.getId(), "Eva Field", 2),
                new com.athleticaos.backend.services.fixture.FixtureMatchRow(
                        target.getId(), tournamentId, start, start, LocalTime.of(14, 0), venueA.getId(), "Pitch A", 3)
        ));

        MatchResponse singleTarget = matchService.getMatchById(targetId);
        assertThat(singleTarget.getFixtureRef()).isEqualTo("D1-A01");
        assertThat(singleTarget.getHomeTeamPlaceholder()).isEqualTo("Winner D1-EVA-01");
        assertThat(singleTarget.getAwayTeamPlaceholder()).isEqualTo("Lose 2 (Eva Field)");

        verify(matchRepository, times(1)).findFixtureRowsByTournamentId(tournamentId);
        // Once for list path + once for single-match path = 2 total
        verify(venueRepository, times(2))
                .findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId);
    }

    @Test
    void getMatchById_whenTeamLogosAreBlank_fallsBackToOrganisationLogos() {
        UUID matchId = UUID.randomUUID();
        com.athleticaos.backend.entities.Organisation homeOrg = com.athleticaos.backend.entities.Organisation.builder()
                .id(UUID.randomUUID())
                .name("Home Org")
                .logoUrl("/api/v1/uploads/home-org.png")
                .build();
        com.athleticaos.backend.entities.Organisation awayOrg = com.athleticaos.backend.entities.Organisation.builder()
                .id(UUID.randomUUID())
                .name("Away Org")
                .logoUrl("/api/v1/uploads/away-org.png")
                .build();
        com.athleticaos.backend.entities.Team homeTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Home XV")
                .organisation(homeOrg)
                .logoUrl("   ")
                .build();
        com.athleticaos.backend.entities.Team awayTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Away XV")
                .organisation(awayOrg)
                .logoUrl("")
                .build();
        Match match = Match.builder()
                .id(matchId)
                .homeTeam(homeTeam)
                .awayTeam(awayTeam)
                .status(com.athleticaos.backend.enums.MatchStatus.SCHEDULED)
                .build();

        when(matchRepository.findById(matchId)).thenReturn(Optional.of(match));
        when(matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(matchId, "HOME")).thenReturn(List.of());
        when(matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(matchId, "AWAY")).thenReturn(List.of());
        when(matchRepository.findByNextMatchIdForLoserAndLoserSlot(matchId, "HOME")).thenReturn(List.of());
        when(matchRepository.findByNextMatchIdForLoserAndLoserSlot(matchId, "AWAY")).thenReturn(List.of());

        MatchResponse response = matchService.getMatchById(matchId);

        assertThat(response.getHomeTeamLogoUrl()).isEqualTo("/api/v1/uploads/home-org.png");
        assertThat(response.getAwayTeamLogoUrl()).isEqualTo("/api/v1/uploads/away-org.png");
    }
}
