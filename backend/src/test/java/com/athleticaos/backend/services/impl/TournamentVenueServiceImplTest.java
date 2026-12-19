package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.tournament.CreateVenueRequest;
import com.athleticaos.backend.dtos.tournament.TournamentVenueDTO;
import com.athleticaos.backend.dtos.tournament.UpdateVenueRequest;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.repositories.TournamentVenueRepository;
import com.athleticaos.backend.services.fixture.FixtureReferenceCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("null")
class TournamentVenueServiceImplTest {

    @Mock private TournamentVenueRepository venueRepository;
    @Mock private TournamentRepository tournamentRepository;
    @Mock private MatchRepository matchRepository;

    private TournamentVenueServiceImpl service;
    private Tournament tournament;

    @BeforeEach
    void setUp() {
        service = new TournamentVenueServiceImpl(venueRepository, tournamentRepository, matchRepository);
        tournament = Tournament.builder().id(UUID.randomUUID()).name("Cup").build();
        lenient().when(tournamentRepository.findById(tournament.getId())).thenReturn(Optional.of(tournament));
        lenient().when(venueRepository.save(any(TournamentVenue.class))).thenAnswer(inv -> {
            TournamentVenue v = inv.getArgument(0);
            if (v.getId() == null) {
                v.setId(UUID.randomUUID());
            }
            return v;
        });
    }

    @Test
    @DisplayName("createVenue accepts valid 1-3 alphanumeric code and uppercases it, or allows empty")
    void createVenueValidAndEmptyCodes() {
        TournamentVenueDTO created = service.createVenue(tournament.getId(),
                CreateVenueRequest.builder().name("Field 1").shortName(" eva ").build());
        assertThat(created.getShortName()).isEqualTo("EVA");

        TournamentVenueDTO empty = service.createVenue(tournament.getId(),
                CreateVenueRequest.builder().name("Field 2").shortName("   ").build());
        assertThat(empty.getShortName()).isNull();
    }

    @Test
    @DisplayName("createVenue rejects codes longer than 3 chars or containing spaces/symbols")
    void createVenueRejectsInvalidCodes() {
        for (String bad : new String[] { "MAIN", "A 1", "P-1", "F#2" }) {
            assertThatThrownBy(() -> service.createVenue(tournament.getId(),
                    CreateVenueRequest.builder().name("Field X").shortName(bad).build()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(FixtureReferenceCalculator.INVALID_VENUE_CODE_MESSAGE);
        }
    }

    @Test
    @DisplayName("updateVenue allows renaming a venue whose legacy long shortName is unchanged")
    void updateVenueAllowsUnchangedLegacyShortName() {
        UUID venueId = UUID.randomUUID();
        TournamentVenue existing = TournamentVenue.builder()
                .id(venueId)
                .tournament(tournament)
                .name("Old Stadium")
                .shortName("MAIN FIELD")
                .displayOrder(0)
                .deleted(false)
                .build();
        when(venueRepository.findByIdAndTournamentIdAndDeletedFalse(venueId, tournament.getId()))
                .thenReturn(Optional.of(existing));

        TournamentVenueDTO updated = service.updateVenue(tournament.getId(), venueId,
                UpdateVenueRequest.builder().name("New Stadium").shortName("MAIN FIELD").build());

        assertThat(updated.getName()).isEqualTo("New Stadium");
        assertThat(updated.getShortName()).isEqualTo("MAIN FIELD");
    }

    @Test
    @DisplayName("updateVenue validates and uppercases when shortName changes, and allows clearing to empty")
    void updateVenueValidatesChangedShortName() {
        UUID venueId = UUID.randomUUID();
        TournamentVenue existing = TournamentVenue.builder()
                .id(venueId)
                .tournament(tournament)
                .name("Field 1")
                .shortName("MAIN FIELD")
                .displayOrder(0)
                .deleted(false)
                .build();
        when(venueRepository.findByIdAndTournamentIdAndDeletedFalse(venueId, tournament.getId()))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.updateVenue(tournament.getId(), venueId,
                UpdateVenueRequest.builder().name("Field 1").shortName("TOO-LONG").build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(FixtureReferenceCalculator.INVALID_VENUE_CODE_MESSAGE);

        TournamentVenueDTO changed = service.updateVenue(tournament.getId(), venueId,
                UpdateVenueRequest.builder().name("Field 1").shortName("p1").build());
        assertThat(changed.getShortName()).isEqualTo("P1");

        TournamentVenueDTO cleared = service.updateVenue(tournament.getId(), venueId,
                UpdateVenueRequest.builder().name("Field 1").shortName("").build());
        assertThat(cleared.getShortName()).isNull();
    }
}
