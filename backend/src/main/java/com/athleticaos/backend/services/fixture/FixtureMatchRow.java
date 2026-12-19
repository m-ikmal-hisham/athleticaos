package com.athleticaos.backend.services.fixture;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Lightweight projection of the fields needed to compute a match's fixture reference
 * without hydrating full Match entities and their lazy associations.
 */
public record FixtureMatchRow(
        UUID matchId,
        UUID tournamentId,
        LocalDate tournamentStartDate,
        LocalDate matchDate,
        LocalTime kickOffTime,
        UUID venueId,
        String venue,
        Integer matchNumber
) {
}
