package com.athleticaos.backend.dtos.team;

import com.athleticaos.backend.enums.TeamType;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeamUpdateRequest {
    private String name;
    private String shortName;
    private String category;
    private String ageGroup;
    private String division;
    private String state;
    private String status;
    private String logoUrl;
    private java.util.UUID organisationId;
    private TeamType teamType;
    @Pattern(regexp = "^[A-Z]{2}$", message = "Country code must be 2 uppercase letters (ISO 3166-1 alpha-2)")
    private String countryCode;
}
