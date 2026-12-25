package com.athleticaos.backend.dtos.stats;

import com.athleticaos.backend.enums.MatchEventType;

import java.time.LocalDate;
import java.util.UUID;

public record PlayerCareerEventRow(
        UUID tournamentId,
        String tournamentName,
        String tournamentSlug,
        boolean tournamentPublished,
        LocalDate matchDate,
        MatchEventType eventType
) {}
