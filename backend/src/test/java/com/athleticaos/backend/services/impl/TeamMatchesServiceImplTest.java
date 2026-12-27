package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.public_api.TeamMatchCounts;
import com.athleticaos.backend.dtos.public_api.TeamMatchesPageResponse;
import com.athleticaos.backend.dtos.team.TeamResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.mappers.PublicMatchMapper;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TournamentVenueRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.TeamService;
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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeamMatchesServiceImplTest {

    @Mock
    private TeamService teamService;
    @Mock
    private AccessScopeService accessScopeService;
    @Mock
    private MatchRepository matchRepository;
    @Mock
    private TournamentVenueRepository venueRepository;

    private TeamMatchesServiceImpl service;

    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-24T04:00:00Z"), KL);

    @BeforeEach
    void setUp() {
        service = new TeamMatchesServiceImpl(
                teamService,
                accessScopeService,
                matchRepository,
                venueRepository,
                new PublicMatchMapper(),
                FIXED_CLOCK
        );
    }

    @Test
    void publicDefaultView_picksUpcomingWhenUpcomingExists_andLeavesTournamentPublishedNull() {
        UUID teamId = UUID.randomUUID();
        UUID tournamentId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID matchId = UUID.randomUUID();
        LocalDate start = LocalDate.of(2026, 10, 24);

        Tournament t = Tournament.builder()
                .id(tournamentId).name("KL 7s").slug("kl-7s").startDate(start)
                .status(TournamentStatus.PUBLISHED).isPublished(true).build();
        TournamentVenue v = TournamentVenue.builder()
                .id(venueId).tournament(t).name("Field A").shortName("A").displayOrder(0).deleted(false).build();
        Match m = Match.builder()
                .id(matchId).tournament(t).matchDate(start).kickOffTime(LocalTime.of(14, 0))
                .tournamentVenue(v).venue("Field A").matchNumber(1).status(MatchStatus.SCHEDULED).build();

        when(teamService.getTeamBySlug("harimau")).thenReturn(TeamResponse.builder().id(teamId).slug("harimau").build());
        when(matchRepository.countTeamMatchesPublic(eq(teamId), any(), any(), any(), eq(null)))
                .thenReturn(new TeamMatchCounts(2L, 5L));
        when(matchRepository.findTeamMatchesUpcomingPublic(eq(teamId), any(), any(), any(), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(m)));
        when(matchRepository.findFixtureRowsByTournamentIdIn(eq(Set.of(tournamentId))))
                .thenReturn(List.of(new FixtureMatchRow(matchId, tournamentId, start, start, LocalTime.of(14, 0), venueId, "Field A", 1)));
        when(venueRepository.findByTournamentIdInAndDeletedFalseOrderByDisplayOrderAscNameAsc(eq(Set.of(tournamentId))))
                .thenReturn(List.of(v));

        TeamMatchesPageResponse resp = service.getPublicTeamMatches("harimau", null, null, 0, null);

        assertThat(resp.view()).isEqualTo("upcoming");
        assertThat(resp.counts()).isEqualTo(new TeamMatchCounts(2L, 5L));
        assertThat(resp.items()).hasSize(1);
        assertThat(resp.items().get(0).getFixtureRef()).isEqualTo("D1-A01");
        assertThat(resp.items().get(0).getTournamentPublished()).isNull();
    }

    @Test
    void publicDefaultView_fallsBackToResultsWhenNoUpcoming_andClampsPageAndSize() {
        UUID teamId = UUID.randomUUID();
        when(teamService.getTeamById(teamId)).thenReturn(TeamResponse.builder().id(teamId).build());
        when(matchRepository.countTeamMatchesPublic(eq(teamId), any(), any(), any(), eq(null)))
                .thenReturn(new TeamMatchCounts(0L, 3L));
        when(matchRepository.findTeamMatchesResultsPublic(eq(teamId), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        TeamMatchesPageResponse resp = service.getPublicTeamMatches(teamId.toString(), null, null, -2, 200);

        assertThat(resp.view()).isEqualTo("results");
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(matchRepository).findTeamMatchesResultsPublic(eq(teamId), eq(null), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(0);
        assertThat(captor.getValue().getPageSize()).isEqualTo(50);
        verify(matchRepository, never()).findFixtureRowsByTournamentIdIn(any());
    }

    @Test
    void publicInvalidView_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> service.getPublicTeamMatches("harimau", "invalid", null, 0, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid view");
    }

    @Test
    void publicUnknownTeam_throwsEntityNotFoundException() {
        when(teamService.getTeamBySlug("missing-team")).thenThrow(new EntityNotFoundException("Team not found"));

        assertThatThrownBy(() -> service.getPublicTeamMatches("missing-team", "upcoming", null, 0, 10))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void adminTeamMatches_usesOrganiserOrAssignedTournamentIds_andSetsTournamentPublished() {
        UUID teamId = UUID.randomUUID();
        UUID draftTournamentId = UUID.randomUUID();
        UUID pubTournamentId = UUID.randomUUID();
        LocalDate start = LocalDate.of(2026, 10, 24);

        Tournament draftT = Tournament.builder()
                .id(draftTournamentId).name("Draft Cup").startDate(start)
                .status(TournamentStatus.DRAFT).isPublished(false).build();
        Tournament pubT = Tournament.builder()
                .id(pubTournamentId).name("Public Cup").startDate(start)
                .status(TournamentStatus.PUBLISHED).isPublished(true).build();

        Match mDraft = Match.builder().id(UUID.randomUUID()).tournament(draftT).matchDate(start.plusDays(1)).status(MatchStatus.SCHEDULED).build();
        Match mPub = Match.builder().id(UUID.randomUUID()).tournament(pubT).matchDate(start.plusDays(2)).status(MatchStatus.SCHEDULED).build();

        when(teamService.getTeamByIdInScope(teamId)).thenReturn(TeamResponse.builder().id(teamId).build());
        when(accessScopeService.getOrganiserOrAssignedTournamentIds()).thenReturn(Set.of(draftTournamentId));
        when(matchRepository.countTeamMatchesAdmin(eq(teamId), any(), any(), any(), eq(null), eq(false), eq(true), eq(Set.of(draftTournamentId))))
                .thenReturn(new TeamMatchCounts(2L, 0L));
        when(matchRepository.findTeamMatchesUpcomingAdmin(eq(teamId), any(), any(), any(), eq(null), eq(false), eq(true), eq(Set.of(draftTournamentId)), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(mDraft, mPub)));
        when(matchRepository.findFixtureRowsByTournamentIdIn(any())).thenReturn(List.of());

        TeamMatchesPageResponse resp = service.getAdminTeamMatches(teamId, "upcoming", null, 0, 10);

        assertThat(resp.items()).hasSize(2);
        assertThat(resp.items().get(0).getTournamentPublished()).isFalse();
        assertThat(resp.items().get(1).getTournamentPublished()).isTrue();
        verify(accessScopeService).getOrganiserOrAssignedTournamentIds();
        verify(accessScopeService, never()).getAccessibleTournamentIds();
    }

    @Test
    void adminUnknownOrOutOfScopeTeam_throwsEntityNotFoundException() {
        UUID teamId = UUID.randomUUID();
        when(teamService.getTeamByIdInScope(teamId)).thenThrow(new EntityNotFoundException("Team not found"));

        assertThatThrownBy(() -> service.getAdminTeamMatches(teamId, "upcoming", null, 0, 10))
                .isInstanceOf(EntityNotFoundException.class);
        verify(matchRepository, never()).countTeamMatchesAdmin(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), any());
    }
}
