package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchHistoryItemResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;
import com.athleticaos.backend.dtos.stats.PlayerCareerEventRow;
import com.athleticaos.backend.dtos.stats.PlayerCareerLineupRow;
import com.athleticaos.backend.dtos.stats.PlayerMatchEventRow;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchLineup;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentStage;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchLineupRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TournamentFormatConfigRepository;
import com.athleticaos.backend.repositories.TournamentVenueRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.PlayerService;
import com.athleticaos.backend.services.PublicLogoUrlResolver;
import com.athleticaos.backend.services.fixture.FixtureMatchRow;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlayerMatchesServiceImplTest {

    @Mock
    private PlayerService playerService;
    @Mock
    private AccessScopeService accessScopeService;
    @Mock
    private MatchLineupRepository matchLineupRepository;
    @Mock
    private MatchEventRepository matchEventRepository;
    @Mock
    private MatchRepository matchRepository;
    @Mock
    private TournamentVenueRepository venueRepository;
    @Mock
    private TournamentFormatConfigRepository formatConfigRepository;

    private PlayerMatchesServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PlayerMatchesServiceImpl(
                playerService,
                accessScopeService,
                matchLineupRepository,
                matchEventRepository,
                matchRepository,
                venueRepository,
                formatConfigRepository,
                new PublicLogoUrlResolver()
        );
    }

    @Test
    void outcomes_handleWinLossDrawJointWinnersWalkoverAndScheduled() {
        UUID playerId = UUID.randomUUID();
        UUID tId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        LocalDate d = LocalDate.of(2026, 10, 24);

        Tournament t = Tournament.builder().id(tId).name("KL 7s").slug("kl-7s")
                .startDate(d).isPublished(true).status(TournamentStatus.PUBLISHED).build();
        TournamentVenue v = TournamentVenue.builder().id(venueId).tournament(t)
                .name("Field A").shortName("A").displayOrder(0).deleted(false).build();
        Team harimau = Team.builder().id(UUID.randomUUID()).name("Harimau").shortName("HRM").build();
        Team lions = Team.builder().id(UUID.randomUUID()).name("Lions").shortName("LNS").build();
        TournamentStage finalStage = TournamentStage.builder().id(UUID.randomUUID()).name("Cup Final").build();

        Match mWin = Match.builder().id(UUID.randomUUID()).tournament(t).homeTeam(harimau).awayTeam(lions)
                .homeScore(21).awayScore(14).status(MatchStatus.COMPLETED).matchDate(d)
                .kickOffTime(LocalTime.of(16, 0)).tournamentVenue(v).matchNumber(1).stage(finalStage).build();
        Match mLoss = Match.builder().id(UUID.randomUUID()).tournament(t).homeTeam(lions).awayTeam(harimau)
                .homeScore(19).awayScore(10).status(MatchStatus.COMPLETED).matchDate(d.minusDays(1)).build();
        Match mDraw = Match.builder().id(UUID.randomUUID()).tournament(t).homeTeam(harimau).awayTeam(lions)
                .homeScore(14).awayScore(14).status(MatchStatus.COMPLETED).matchDate(d.minusDays(2)).build();
        Match mJoint = Match.builder().id(UUID.randomUUID()).tournament(t).homeTeam(harimau).awayTeam(lions)
                .homeScore(14).awayScore(14).decidedBy("JOINT_WINNERS").status(MatchStatus.COMPLETED).matchDate(d.minusDays(3)).build();
        Match mWalkoverLoss = Match.builder().id(UUID.randomUUID()).tournament(t).homeTeam(harimau).awayTeam(lions)
                .resultType(MatchResultType.WALKOVER).winnerTeam(lions).status(MatchStatus.COMPLETED).matchDate(d.minusDays(4)).build();
        Match mScheduled = Match.builder().id(UUID.randomUUID()).tournament(t).homeTeam(harimau).awayTeam(lions)
                .status(MatchStatus.SCHEDULED).matchDate(d.plusDays(1)).build();

        List<MatchLineup> lineups = List.of(mWin, mLoss, mDraw, mJoint, mWalkoverLoss, mScheduled).stream()
                .map(m -> MatchLineup.builder().match(m).team(harimau).role(LineupRole.STARTER).isStarter(true).build())
                .toList();
        List<PlayerCareerLineupRow> careerRows = lineups.stream()
                .map(l -> new PlayerCareerLineupRow(
                        l.getMatch().getId(), tId, "KL 7s", "kl-7s", true, null,
                        LineupRole.STARTER, true, l.getMatch().getMatchDate(),
                        l.getMatch().getStatus(), l.getMatch().getResultType()))
                .toList();

        when(playerService.getPlayerBySlug("ali")).thenReturn(PlayerResponse.builder().id(playerId).slug("ali").build());
        when(matchLineupRepository.findPlayerMatchHistoryPublic(eq(playerId), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(lineups));
        when(matchLineupRepository.findCareerLineupsPublic(playerId)).thenReturn(careerRows);
        when(matchEventRepository.findCareerEventsPublic(playerId)).thenReturn(List.of(
                new PlayerCareerEventRow(tId, "KL 7s", "kl-7s", true, d, MatchEventType.TRY),
                new PlayerCareerEventRow(tId, "KL 7s", "kl-7s", true, d, MatchEventType.CONVERSION)
        ));
        when(matchEventRepository.findPlayerEventRowsByMatchIdIn(eq(playerId), any())).thenReturn(List.of(
                new PlayerMatchEventRow(mWin.getId(), MatchEventType.TRY, playerId, null, 12),
                new PlayerMatchEventRow(mWin.getId(), MatchEventType.CONVERSION, playerId, null, 13)
        ));
        when(formatConfigRepository.findByTournamentIdIn(any())).thenReturn(List.of());
        when(matchRepository.findFixtureRowsByTournamentIdIn(eq(Set.of(tId)))).thenReturn(List.of(
                new FixtureMatchRow(mWin.getId(), tId, d, d, LocalTime.of(16, 0), venueId, "Field A", 1)
        ));
        when(venueRepository.findByTournamentIdInAndDeletedFalseOrderByDisplayOrderAscNameAsc(eq(Set.of(tId))))
                .thenReturn(List.of(v));

        PlayerMatchesPageResponse resp = service.getPublicPlayerMatches("ali", null, 0, null);

        assertThat(resp.items()).extracting(PlayerMatchHistoryItemResponse::outcome)
                .containsExactly("W", "L", "D", "W", "L", null);
        PlayerMatchHistoryItemResponse first = resp.items().get(0);
        assertThat(first.scoreFor()).isEqualTo(21);
        assertThat(first.scoreAgainst()).isEqualTo(14);
        assertThat(first.tries()).isEqualTo(1);
        assertThat(first.points()).isEqualTo(7);
        assertThat(first.minutes()).isEqualTo(80);
        assertThat(first.fixtureRef()).isEqualTo("D1-A01");
        assertThat(first.stageLabel()).isEqualTo("Cup Final");
        assertThat(first.tournamentPublished()).isNull();
        assertThat(resp.summary()).hasSize(1);
        assertThat(resp.summary().get(0).tournamentPublished()).isNull();
        assertThat(resp.summary().get(0).appearances()).isEqualTo(4);
        assertThat(resp.summary().get(0).minutes()).isEqualTo(320);
        PlayerMatchHistoryItemResponse walkoverItem = resp.items().get(4);
        assertThat(walkoverItem.outcome()).isEqualTo("L");
        assertThat(walkoverItem.minutes()).isEqualTo(0);
        assertThat(walkoverItem.didNotPlay()).isFalse();
        PlayerMatchHistoryItemResponse scheduledItem = resp.items().get(5);
        assertThat(scheduledItem.minutes()).isEqualTo(0);
        assertThat(scheduledItem.didNotPlay()).isFalse();
    }

    @Test
    void pageAndSizeClamped_andSummaryUnaffectedByTournamentFilter() {
        UUID playerId = UUID.randomUUID();
        UUID tNewId = UUID.randomUUID();
        UUID tOldId = UUID.randomUUID();
        LocalDate dNew = LocalDate.of(2026, 10, 1);
        LocalDate dOld = LocalDate.of(2024, 5, 1);

        when(playerService.getPlayerById(playerId)).thenReturn(PlayerResponse.builder().id(playerId).build());
        when(matchLineupRepository.findPlayerMatchHistoryPublic(eq(playerId), eq(tOldId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        when(matchLineupRepository.findCareerLineupsPublic(playerId)).thenReturn(List.of(
                new PlayerCareerLineupRow(UUID.randomUUID(), tOldId, "Old Cup", "old-cup", true, null, LineupRole.STARTER, true, dOld, MatchStatus.COMPLETED, MatchResultType.NORMAL),
                new PlayerCareerLineupRow(UUID.randomUUID(), tNewId, "New Cup", "new-cup", true, null, LineupRole.STARTER, true, dNew, MatchStatus.COMPLETED, null)
        ));
        when(matchEventRepository.findPlayerEventRowsByMatchIdIn(eq(playerId), any())).thenReturn(List.of());
        when(formatConfigRepository.findByTournamentIdIn(any())).thenReturn(List.of());

        PlayerMatchesPageResponse resp = service.getPublicPlayerMatches(playerId.toString(), tOldId, -3, 200);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(matchLineupRepository).findPlayerMatchHistoryPublic(eq(playerId), eq(tOldId), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(0);
        assertThat(captor.getValue().getPageSize()).isEqualTo(50);

        // Summary has both tournaments, newest first, unaffected by tournamentId filter
        assertThat(resp.summary()).extracting(s -> s.tournamentId())
                .containsExactly(tNewId, tOldId);
    }

    @Test
    void unknownPublicPlayer_throwsEntityNotFound() {
        when(playerService.getPlayerBySlug("nobody")).thenThrow(new EntityNotFoundException("Player not found"));
        assertThatThrownBy(() -> service.getPublicPlayerMatches("nobody", null, 0, 10))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void adminOutOfScopePlayer_throwsEntityNotFound() {
        UUID playerId = UUID.randomUUID();
        when(playerService.getPlayerInScope(playerId.toString()))
                .thenThrow(new EntityNotFoundException("Player not found"));
        assertThatThrownBy(() -> service.getAdminPlayerMatches(playerId, null, 0, 10))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void adminPlayerMatches_setsTournamentPublishedOnItemsAndSummary() {
        UUID playerId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        UUID matchId = UUID.randomUUID();
        LocalDate d = LocalDate.of(2026, 10, 24);

        Tournament draft = Tournament.builder().id(draftId).name("Draft Cup").slug("draft-cup")
                .startDate(d).isPublished(false).status(TournamentStatus.DRAFT).build();
        Team harimau = Team.builder().id(UUID.randomUUID()).name("Harimau").build();
        Team lions = Team.builder().id(UUID.randomUUID()).name("Lions").build();
        Match m = Match.builder().id(matchId).tournament(draft).homeTeam(harimau).awayTeam(lions)
                .homeScore(10).awayScore(5).status(MatchStatus.COMPLETED).matchDate(d).build();
        MatchLineup lineup = MatchLineup.builder().match(m).team(harimau).role(LineupRole.STARTER).isStarter(true).build();

        when(playerService.getPlayerInScope(playerId.toString())).thenReturn(PlayerResponse.builder().id(playerId).build());
        when(accessScopeService.getOrganiserOrAssignedTournamentIds()).thenReturn(Set.of(draftId));
        when(matchLineupRepository.findPlayerMatchHistoryAdmin(eq(playerId), eq(null), eq(false), eq(true), eq(Set.of(draftId)), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(lineup)));
        when(matchLineupRepository.findCareerLineupsAdmin(eq(playerId), eq(false), eq(true), eq(Set.of(draftId))))
                .thenReturn(List.of(new PlayerCareerLineupRow(matchId, draftId, "Draft Cup", "draft-cup", false, null, LineupRole.STARTER, true, d, MatchStatus.COMPLETED, MatchResultType.NORMAL)));
        when(matchEventRepository.findPlayerEventRowsByMatchIdIn(eq(playerId), any())).thenReturn(List.of());
        when(formatConfigRepository.findByTournamentIdIn(any())).thenReturn(List.of());
        when(matchRepository.findFixtureRowsByTournamentIdIn(any())).thenReturn(List.of());

        PlayerMatchesPageResponse resp = service.getAdminPlayerMatches(playerId, null, 0, 10);

        assertThat(resp.items()).hasSize(1);
        assertThat(resp.items().get(0).tournamentPublished()).isFalse();
        assertThat(resp.summary()).hasSize(1);
        assertThat(resp.summary().get(0).tournamentPublished()).isFalse();
        verify(matchLineupRepository).findPlayerMatchHistoryAdmin(eq(playerId), eq(null), anyBoolean(), eq(true), eq(Set.of(draftId)), any());
    }
}
