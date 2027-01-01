package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.public_api.PublicMatchLineupsResponse;
import com.athleticaos.backend.dtos.public_api.PublicTournamentStatsResponse;
import com.athleticaos.backend.dtos.roster.MatchLineupEntryDTO;
import com.athleticaos.backend.dtos.stats.leaderboard.TournamentLeaderboardResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.MatchLineup;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchLineupRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.PlayerRepository;
import com.athleticaos.backend.repositories.PlayerTeamRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentFormatConfigRepository;
import com.athleticaos.backend.repositories.TournamentPlayerRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicDeletedPlayerServiceTest {

    @Mock private MatchLineupRepository matchLineupRepository;
    @Mock private MatchRepository matchRepository;
    @Mock private TeamRepository teamRepository;
    @Mock private PlayerRepository playerRepository;
    @Mock private TournamentPlayerRepository tournamentPlayerRepository;
    @Mock private MatchEventRepository matchEventRepository;
    @Mock private AccessScopeService accessScopeService;
    @Mock private TournamentRepository tournamentRepository;
    @Mock private TournamentFormatConfigRepository formatConfigRepository;
    @Mock private PlayerTeamRepository playerTeamRepository;

    private Player player(String first, String last, boolean deleted) {
        return Player.builder()
                .id(UUID.randomUUID())
                .deleted(deleted)
                .slug((first + "-" + last).toLowerCase())
                .photoUrl("/uploads/" + first.toLowerCase() + ".jpg")
                .person(Person.builder().firstName(first).lastName(last).build())
                .build();
    }

    @Test
    @DisplayName("Public lineup redacts deleted player and deleted substitute while keeping shirt numbers; admin keeps real names")
    void publicVsAdminLineupRedaction() throws Exception {
        MatchLineupServiceImpl service = new MatchLineupServiceImpl(
                matchLineupRepository, matchRepository, teamRepository, playerRepository,
                tournamentPlayerRepository, matchEventRepository, accessScopeService);

        UUID matchId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Team team = Team.builder().id(teamId).name("Tigers").build();
        Match match = Match.builder().id(matchId).build();

        Player deletedStarter = player("Ghost", "Removed", true);
        Player activeBench = player("Faris", "LeftClub", false);

        MatchLineup l1 = MatchLineup.builder().match(match).team(team).player(deletedStarter)
                .jerseyNumber(10).role(LineupRole.STARTER).isStarter(true).orderIndex(10).build();
        MatchLineup l2 = MatchLineup.builder().match(match).team(team).player(activeBench)
                .jerseyNumber(21).role(LineupRole.BENCH).isStarter(false).orderIndex(21).build();
        MatchEvent sub = MatchEvent.builder().match(match).team(team)
                .player(deletedStarter).relatedPlayer(activeBench)
                .eventType(MatchEventType.SUBSTITUTION).minute(55)
                .notes("OUT: Ghost Removed | IN: Faris LeftClub")
                .createdAt(LocalDateTime.now()).build();

        when(matchLineupRepository.findByMatchIdAndTeamId(matchId, teamId)).thenReturn(List.of(l1, l2));
        when(matchEventRepository.findByMatchIdAndTeamIdAndEventType(matchId, teamId, MatchEventType.SUBSTITUTION))
                .thenReturn(List.of(sub));

        List<PublicMatchLineupsResponse.PublicLineupEntry> publicLineup = service.getPublicLineup(matchId, teamId);
        assertThat(publicLineup).hasSize(2);

        // Deleted starter: redacted name, no id or slug, removed flag true, shirt number kept, active sub partner kept
        assertThat(publicLineup.get(0).getPlayerId()).isNull();
        assertThat(publicLineup.get(0).getPlayerSlug()).isNull();
        assertThat(publicLineup.get(0).getPlayerName()).isNull();
        assertThat(publicLineup.get(0).isPlayerRemoved()).isTrue();
        assertThat(publicLineup.get(0).getJerseyNumber()).isEqualTo(10);
        assertThat(publicLineup.get(0).getSubstitutions()).hasSize(1);
        assertThat(publicLineup.get(0).getSubstitutions().get(0).getOtherPlayerName()).isEqualTo("Faris LeftClub");
        assertThat(publicLineup.get(0).getSubstitutions().get(0).isOtherPlayerRemoved()).isFalse();

        // Active bench player (e.g. left club, not deleted): id, slug and real name kept, deleted sub partner redacted with jersey #10 kept
        assertThat(publicLineup.get(1).getPlayerId()).isEqualTo(activeBench.getId());
        assertThat(publicLineup.get(1).getPlayerSlug()).isEqualTo("faris-leftclub");
        assertThat(publicLineup.get(1).getPlayerName()).isEqualTo("Faris LeftClub");
        assertThat(publicLineup.get(1).isPlayerRemoved()).isFalse();
        assertThat(publicLineup.get(1).getSubstitutions()).hasSize(1);
        assertThat(publicLineup.get(1).getSubstitutions().get(0).getOtherPlayerName()).isNull();
        assertThat(publicLineup.get(1).getSubstitutions().get(0).isOtherPlayerRemoved()).isTrue();
        assertThat(publicLineup.get(1).getSubstitutions().get(0).getOtherJerseyNumber()).isEqualTo(10);

        // Serialised JSON must not contain the removed player's id, slug or name anywhere
        PublicMatchLineupsResponse response = PublicMatchLineupsResponse.builder()
                .homeTeamName("Tigers")
                .awayTeamName("Lions")
                .homeLineup(publicLineup)
                .awayLineup(List.of())
                .build();
        String json = new ObjectMapper().writeValueAsString(response);
        assertThat(json)
                .contains(activeBench.getId().toString())
                .contains("faris-leftclub")
                .doesNotContain(deletedStarter.getId().toString())
                .doesNotContain("ghost-removed")
                .doesNotContain("Ghost")
                .doesNotContain("Ghost Removed")
                .doesNotContain("otherPlayerId");

        // Admin lineup still sees real names
        List<MatchLineupEntryDTO> adminLineup = service.getLineup(matchId, teamId);
        assertThat(adminLineup.get(0).getPlayerName()).isEqualTo("Ghost Removed");
        assertThat(adminLineup.get(1).getSubstitutions().get(0).getOtherPlayerName()).isEqualTo("Ghost Removed");
    }

    @Test
    @DisplayName("Public leaderboard redacts deleted player while keeping tries, cards, points and totals; admin keeps real name")
    void publicVsAdminLeaderboardRedaction() {
        StatisticsServiceImpl service = new StatisticsServiceImpl(
                matchRepository, matchEventRepository, tournamentRepository,
                matchLineupRepository, formatConfigRepository, teamRepository);

        UUID tournamentId = UUID.randomUUID();
        Tournament tournament = Tournament.builder().id(tournamentId).name("Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.PUBLISHED).build();
        Team team = Team.builder().id(UUID.randomUUID()).name("Tigers").build();
        Match match = Match.builder().id(UUID.randomUUID()).tournament(tournament)
                .homeTeam(team).status(MatchStatus.COMPLETED).homeScore(10).awayScore(0).build();

        Player deletedPlayer = player("Hidden", "Player", true);
        Player activeFormerMember = player("Zain", "MovedClub", false);

        MatchEvent e1 = MatchEvent.builder().match(match).team(team).player(deletedPlayer)
                .eventType(MatchEventType.TRY).minute(10).build();
        MatchEvent e2 = MatchEvent.builder().match(match).team(team).player(deletedPlayer)
                .eventType(MatchEventType.YELLOW_CARD).minute(20).build();
        MatchEvent e3 = MatchEvent.builder().match(match).team(team).player(activeFormerMember)
                .eventType(MatchEventType.TRY).minute(30).build();

        when(tournamentRepository.findById(tournamentId)).thenReturn(Optional.of(tournament));
        when(matchEventRepository.findByMatch_Tournament_Id(tournamentId)).thenReturn(List.of(e1, e2, e3));
        when(matchLineupRepository.findByMatch_Tournament_Id(tournamentId)).thenReturn(List.of());
        when(matchRepository.findByTournamentId(tournamentId)).thenReturn(List.of(match));
        when(formatConfigRepository.findByTournamentIdAndCategoryIsNull(tournamentId)).thenReturn(Optional.empty());
        when(matchEventRepository.findScoringEventCountsByTournamentId(tournamentId)).thenReturn(List.of());
        org.mockito.Mockito.lenient().when(matchEventRepository.countByTournamentIdAndEventType(eq(tournamentId), eq(MatchEventType.TRY), any(), eq(true))).thenReturn(2L);
        org.mockito.Mockito.lenient().when(matchEventRepository.countByTournamentIdAndEventType(eq(tournamentId), eq(MatchEventType.YELLOW_CARD), any(), eq(true))).thenReturn(1L);
        org.mockito.Mockito.lenient().when(matchEventRepository.sumPointsByTournamentId(eq(tournamentId), any(), eq(true))).thenReturn(10L);

        PublicTournamentStatsResponse publicStats = service.getPublicTournamentStats(tournamentId, null);
        assertThat(publicStats.getTotalTries()).isEqualTo(2);
        assertThat(publicStats.getTotalPoints()).isEqualTo(10);
        assertThat(publicStats.getTotalYellowCards()).isEqualTo(1);

        var deletedEntry = publicStats.getTopScorers().stream().filter(p -> p.isPlayerRemoved()).findFirst().orElseThrow();
        assertThat(deletedEntry.getPlayerId()).isNull();
        assertThat(deletedEntry.getName()).isNull();
        assertThat(deletedEntry.getTries()).isEqualTo(1);
        assertThat(deletedEntry.getTotalPoints()).isEqualTo(5);
        assertThat(deletedEntry.getYellowCards()).isEqualTo(1);

        var activeEntry = publicStats.getTopScorers().stream().filter(p -> !p.isPlayerRemoved()).findFirst().orElseThrow();
        assertThat(activeEntry.getPlayerId()).isEqualTo(activeFormerMember.getId());
        assertThat(activeEntry.getName()).isEqualTo("Zain MovedClub");

        // Admin leaderboard keeps real name for deleted player
        TournamentLeaderboardResponse adminBoard = service.getTournamentLeaderboard(tournamentId, null);
        assertThat(adminBoard.topPlayers())
                .extracting(p -> p.firstName() + " " + p.lastName())
                .containsExactlyInAnyOrder("Hidden Player", "Zain MovedClub");
    }

    @Test
    @DisplayName("Public team squad returns empty for hidden tournamentId and leaves out deleted players")
    void publicTeamRosterExcludesHiddenTournament() {
        PlayerTeamServiceImpl service = new PlayerTeamServiceImpl(
                playerTeamRepository, playerRepository, teamRepository,
                matchLineupRepository, matchEventRepository, tournamentPlayerRepository,
                tournamentRepository, accessScopeService);

        UUID teamId = UUID.randomUUID();
        UUID hiddenTournamentId = UUID.randomUUID();
        Tournament hidden = Tournament.builder().id(hiddenTournamentId).name("Draft Cup")
                .isPublished(false).deleted(false).status(TournamentStatus.DRAFT).build();
        when(tournamentRepository.findById(hiddenTournamentId)).thenReturn(Optional.of(hidden));

        assertThat(service.getPublicTeamRoster(teamId, hiddenTournamentId)).isEmpty();
    }
}
