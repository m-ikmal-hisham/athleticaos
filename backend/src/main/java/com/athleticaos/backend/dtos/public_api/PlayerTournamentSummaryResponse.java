package com.athleticaos.backend.dtos.public_api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;
import java.util.UUID;

public record PlayerTournamentSummaryResponse(
        UUID tournamentId,
        String name,
        String slug,
        LocalDate firstMatchDate,
        LocalDate lastMatchDate,
        int appearances,
        int tries,
        int points,
        int minutes,
        int yellowCards,
        int redCards,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Boolean tournamentPublished
) {}
