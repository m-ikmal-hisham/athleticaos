package com.athleticaos.backend.dtos.public_api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicMatchLineupsResponse {
    private String homeTeamName;
    private String awayTeamName;
    private List<PublicLineupEntry> homeLineup;
    private List<PublicLineupEntry> awayLineup;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicLineupEntry {
        private UUID playerId;
        private String playerSlug;
        private String playerName;
        private boolean playerRemoved;
        private Integer jerseyNumber;
        private boolean captain;
        private String role; // STARTER, BENCH, RESERVE
        private Integer orderIndex;
        private String positionDisplay;
        private boolean played;
        private List<PublicSubstitutionEntry> substitutions;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicSubstitutionEntry {
        private Integer minute;
        private String direction; // "OFF" | "ON"
        private String otherPlayerName;
        private boolean otherPlayerRemoved;
        private Integer otherJerseyNumber;
    }
}
