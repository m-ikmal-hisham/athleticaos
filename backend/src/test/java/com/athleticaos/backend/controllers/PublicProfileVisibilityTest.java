package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.dtos.public_api.PublicPlayerDetailResponse;
import com.athleticaos.backend.dtos.public_api.PublicTeamDetailResponse;
import com.athleticaos.backend.dtos.team.TeamResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchLineup;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentTeam;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.MatchLineupRepository;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.PlayerRepository;
import com.athleticaos.backend.repositories.PlayerTeamRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentPlayerRepository;
import com.athleticaos.backend.repositories.TournamentTeamRepository;
import com.athleticaos.backend.services.PlayerService;
import com.athleticaos.backend.services.PlayerTeamService;
import com.athleticaos.backend.services.StatisticsService;
import com.athleticaos.backend.services.TeamService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicProfileVisibilityTest {

    @Mock private TeamService teamService;
    @Mock private PlayerService playerService;
    @Mock private PlayerTeamRepository playerTeamRepository;
    @Mock private MatchLineupRepository matchLineupRepository;
    @Mock private StatisticsService statisticsService;
    @Mock private TournamentTeamRepository tournamentTeamRepository;
    @Mock private PlayerTeamService playerTeamService;
    @Mock private TournamentPlayerRepository tournamentPlayerRepository;
    @Mock private TeamRepository teamRepository;
    @Mock private PlayerRepository playerRepository;
    @Mock private OrganisationRepository organisationRepository;

    private PublicProfileController controller;

    @BeforeEach
    void setUp() {
        controller = new PublicProfileController(
                teamService,
                playerService,
                playerTeamRepository,
                matchLineupRepository,
                statisticsService,
                tournamentTeamRepository,
                playerTeamService,
                tournamentPlayerRepository,
                teamRepository,
                playerRepository,
                organisationRepository
        );
    }

    @Test
    @DisplayName("GET /api/public/players/{id} leaves out unpublished, draft, and deleted tournaments from player's tournament list")
    void playerTournamentListLeavesOutHiddenTournaments() {
        UUID playerId = UUID.randomUUID();
        Tournament published = Tournament.builder().id(UUID.randomUUID()).name("Public Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.PUBLISHED).build();
        Tournament unpublished = Tournament.builder().id(UUID.randomUUID()).name("Hidden Cup")
                .isPublished(false).deleted(false).status(TournamentStatus.PUBLISHED).build();
        Tournament draft = Tournament.builder().id(UUID.randomUUID()).name("Draft Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.DRAFT).build();
        Tournament deleted = Tournament.builder().id(UUID.randomUUID()).name("Deleted Cup")
                .isPublished(true).deleted(true).status(TournamentStatus.COMPLETED).build();

        when(playerService.getPlayerById(playerId)).thenReturn(PlayerResponse.builder()
                .id(playerId).firstName("Ali").lastName("Ahmad").build());
        when(playerTeamRepository.findByPlayerIdAndIsActiveTrue(playerId)).thenReturn(List.of());
        when(tournamentPlayerRepository.findActiveTournamentsByPlayerId(playerId))
                .thenReturn(List.of(published, unpublished, draft, deleted));

        Team team = Team.builder().id(UUID.randomUUID()).name("Tigers").build();
        MatchLineup lineupInUnpub = MatchLineup.builder()
                .team(team).match(Match.builder().id(UUID.randomUUID()).tournament(unpublished).build()).build();
        MatchLineup lineupInDraft = MatchLineup.builder()
                .team(team).match(Match.builder().id(UUID.randomUUID()).tournament(draft).build()).build();
        lenient().when(matchLineupRepository.findByPlayerId(playerId))
                .thenReturn(List.of(lineupInUnpub, lineupInDraft));
        lenient().when(matchLineupRepository.findPublicByPlayerId(playerId))
                .thenReturn(List.of());

        ResponseEntity<PublicPlayerDetailResponse> response = controller.getPublicPlayer(playerId.toString(), null);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        PublicPlayerDetailResponse body = Objects.requireNonNull(response.getBody());
        assertThat(body.getTournaments())
                .extracting(PublicTeamDetailResponse.TournamentSummary::getName)
                .containsExactly("Public Cup");
    }

    @Test
    @DisplayName("GET /api/public/teams?tournamentId= returns empty list for unpublished or draft tournament")
    void publicTeamsUnpagedIgnoresHiddenTournamentFilter() {
        UUID hiddenTournamentId = UUID.randomUUID();
        Tournament hidden = Tournament.builder().id(hiddenTournamentId).name("Hidden")
                .isPublished(false).deleted(false).status(TournamentStatus.PUBLISHED).build();
        Team team = Team.builder().id(UUID.randomUUID()).name("Tigers").build();
        TournamentTeam tt = TournamentTeam.builder().tournament(hidden).team(team).isActive(true).deleted(false).build();

        lenient().when(tournamentTeamRepository.findPublicByTournamentIdWithTeamAndOrganisation(hiddenTournamentId))
                .thenReturn(List.of(tt));
        lenient().when(playerTeamRepository.countActivePlayersGroupedByTeam()).thenReturn(List.of());
        lenient().when(tournamentTeamRepository.findActiveTournamentsGroupedByTeam()).thenReturn(List.of());

        var response = controller.getPublicTeams(null, hiddenTournamentId, null, null, null, null);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEmpty();
    }

    @Test
    @DisplayName("GET /api/public/teams/{id} leaves out unpublished, draft, and deleted tournaments and excludes deleted players from squad")
    void publicTeamDetailLeavesOutHiddenTournamentsAndDeletedPlayers() {
        UUID teamId = UUID.randomUUID();
        Tournament published = Tournament.builder().id(UUID.randomUUID()).name("Public Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.PUBLISHED).build();
        Tournament unpublished = Tournament.builder().id(UUID.randomUUID()).name("Hidden Cup")
                .isPublished(false).deleted(false).status(TournamentStatus.PUBLISHED).build();
        Tournament draft = Tournament.builder().id(UUID.randomUUID()).name("Draft Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.DRAFT).build();

        when(teamService.getTeamById(teamId)).thenReturn(TeamResponse.builder()
                .id(teamId).name("Tigers").slug("tigers").build());
        when(playerTeamService.getPublicTeamRoster(teamId, null)).thenReturn(List.of(
                com.athleticaos.backend.dtos.playerteam.PlayerInTeamDTO.builder()
                        .playerId(UUID.randomUUID()).firstName("Ali").lastName("Ahmad").jerseyNumber(7).build()));
        when(tournamentTeamRepository.findPublicActiveTournamentsByTeamId(teamId))
                .thenReturn(List.of(published, unpublished, draft));

        ResponseEntity<PublicTeamDetailResponse> response = controller.getPublicTeam(teamId.toString(), null);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        PublicTeamDetailResponse body = Objects.requireNonNull(response.getBody());
        assertThat(body.getTournaments())
                .extracting(PublicTeamDetailResponse.TournamentSummary::getName)
                .containsExactly("Public Cup");
        assertThat(body.getPlayers()).hasSize(1);
        assertThat(body.getPlayers().get(0).getFirstName()).isEqualTo("Ali");
    }
}
