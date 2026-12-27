package com.athleticaos.backend.dtos.team;

import com.athleticaos.backend.enums.TeamType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TeamResponse {
    private UUID id;
    private UUID organisationId;
    private String organisationName;
    private String slug;
    private String name;
    private String shortName;
    private String category;
    private String ageGroup;
    private String division;
    private String level;
    private String state;
    private String status;
    private String logoUrl;
    private String ownLogoUrl;
    private TeamType teamType;
    private String countryCode;
    private String poolNumber;
    private UUID tournamentCategoryId;
    private String organisationLevel;
    private List<com.athleticaos.backend.dtos.playerteam.PlayerInTeamDTO> players;

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TournamentSummary {
        private UUID id;
        private String name;
    }
    private List<TournamentSummary> tournaments;
}
