package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.match.MatchResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.MatchRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MatchServicePublicLookupTest {

    @Mock private MatchRepository matchRepository;

    @InjectMocks
    private MatchServiceImpl matchService;

    private Match matchIn(Tournament tournament, String code, boolean deleted) {
        return Match.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .homeTeam(Team.builder().id(UUID.randomUUID()).name("Home").build())
                .awayTeam(Team.builder().id(UUID.randomUUID()).name("Away").build())
                .matchCode(code)
                .status(MatchStatus.SCHEDULED)
                .deleted(deleted)
                .build();
    }

    @Test
    @DisplayName("Duplicate match code shared by hidden and visible tournament returns the visible match")
    void duplicateCodePrefersVisibleOverHidden() {
        Tournament hidden = Tournament.builder().id(UUID.randomUUID()).name("Hidden Cup")
                .isPublished(false).deleted(false).status(TournamentStatus.LIVE).build();
        Tournament visible = Tournament.builder().id(UUID.randomUUID()).name("Public Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.PUBLISHED).build();

        Match hiddenMatch = matchIn(hidden, "M01", false);
        Match visibleMatch = matchIn(visible, "M01", false);

        when(matchRepository.findPublicByMatchCode("M01")).thenReturn(List.of(hiddenMatch, visibleMatch));

        MatchResponse result = matchService.getPublicMatchByIdOrCode("M01");

        assertThat(result.getId()).isEqualTo(visibleMatch.getId());
        assertThat(result.getTournamentId()).isEqualTo(visible.getId());
    }

    @Test
    @DisplayName("Duplicate match code across visible tournaments prefers LIVE tournament")
    void duplicateCodePrefersLiveTournament() {
        Tournament upcoming = Tournament.builder().id(UUID.randomUUID()).name("Upcoming Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.PUBLISHED).build();
        Tournament live = Tournament.builder().id(UUID.randomUUID()).name("Live Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.LIVE).build();

        Match upcomingMatch = matchIn(upcoming, "FINAL-1", false);
        Match liveMatch = matchIn(live, "FINAL-1", false);

        when(matchRepository.findPublicByMatchCode("FINAL-1")).thenReturn(List.of(upcomingMatch, liveMatch));

        MatchResponse result = matchService.getPublicMatchByIdOrCode("FINAL-1");

        assertThat(result.getId()).isEqualTo(liveMatch.getId());
        assertThat(result.getTournamentId()).isEqualTo(live.getId());
    }

    @Test
    @DisplayName("Hidden tournament or deleted match by ID throws EntityNotFoundException")
    void hiddenOrDeletedByIdThrowsNotFound() {
        Tournament hidden = Tournament.builder().id(UUID.randomUUID()).name("Draft Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.DRAFT).build();
        Tournament visible = Tournament.builder().id(UUID.randomUUID()).name("Public Cup")
                .isPublished(true).deleted(false).status(TournamentStatus.PUBLISHED).build();

        Match hiddenMatch = matchIn(hidden, "M1", false);
        Match deletedMatch = matchIn(visible, "M2", true);
        UUID missingId = UUID.randomUUID();

        when(matchRepository.findPublicById(hiddenMatch.getId())).thenReturn(Optional.of(hiddenMatch));
        when(matchRepository.findPublicById(deletedMatch.getId())).thenReturn(Optional.of(deletedMatch));
        when(matchRepository.findPublicById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> matchService.getPublicMatchByIdOrCode(hiddenMatch.getId().toString()))
                .isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> matchService.getPublicMatchByIdOrCode(deletedMatch.getId().toString()))
                .isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> matchService.getPublicMatchByIdOrCode(missingId.toString()))
                .isInstanceOf(EntityNotFoundException.class);
    }
}
