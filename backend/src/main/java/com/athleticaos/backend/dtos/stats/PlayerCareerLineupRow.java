package com.athleticaos.backend.dtos.stats;

import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;

import java.time.LocalDate;
import java.util.UUID;

public record PlayerCareerLineupRow(
        UUID matchId,
        UUID tournamentId,
        String tournamentName,
        String tournamentSlug,
        boolean tournamentPublished,
        UUID categoryId,
        LineupRole role,
        boolean isStarter,
        LocalDate matchDate,
        MatchStatus matchStatus,
        MatchResultType resultType
) {}
