package com.athleticaos.backend.dtos.public_api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record PlayerMatchHistoryItemResponse(
        UUID matchId,
        LocalDate matchDate,
        LocalTime kickOffTime,
        String status,
        String resultType,
        String decidedBy,
        TeamRef team,
        TeamRef opponent,
        Integer scoreFor,
        Integer scoreAgainst,
        String outcome,
        int tries,
        int points,
        int yellowCards,
        int redCards,
        int minutes,
        String role,
        boolean didNotPlay,
        TournamentRef tournament,
        String stageLabel,
        String fixtureRef,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Boolean tournamentPublished
) {
    public record TeamRef(
            UUID id,
            String name,
            String shortName,
            String logoUrl
    ) {}

    public record TournamentRef(
            UUID id,
            String name,
            String slug
    ) {}
}
