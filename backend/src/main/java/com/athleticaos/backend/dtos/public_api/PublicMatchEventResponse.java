package com.athleticaos.backend.dtos.public_api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicMatchEventResponse {
    private Integer minute;
    private String teamName;
    private String playerName;
    private boolean playerRemoved;
    private String playerInName;
    private boolean playerInRemoved;
    private boolean secondYellow;
    private String eventType; // TRY, SUPER_TRY, CONVERSION, PENALTY, DROP_GOAL, PENALTY_TRY, YELLOW_CARD, RED_CARD, SUBSTITUTION, SCRUM, LINEOUT
    private Integer points;
}
