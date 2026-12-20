package com.athleticaos.backend.dtos.stats;

import com.athleticaos.backend.enums.MatchEventType;

import java.util.UUID;

public record PlayerMatchEventRow(
        UUID matchId,
        MatchEventType eventType,
        UUID playerId,
        UUID relatedPlayerId,
        Integer minute
) {}
