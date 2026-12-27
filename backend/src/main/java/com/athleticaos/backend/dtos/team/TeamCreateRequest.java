package com.athleticaos.backend.dtos.team;

import com.athleticaos.backend.enums.TeamType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TeamCreateRequest {
    @NotNull(message = "Organisation ID is required")
    private UUID organisationId;

    @NotBlank(message = "Name is required")
    private String name;

    private String shortName; // Optional, max 5 chars handled by entity/db or validation if needed

    @NotBlank(message = "Category is required")
    private String category;

    @NotBlank(message = "Age group is required")
    private String ageGroup;

    private String division; // Optional

    private String state; // Optional

    private String logoUrl;

    private TeamType teamType; // Optional, defaults to CLUB

    @Pattern(regexp = "^[A-Z]{2}$", message = "Country code must be 2 uppercase letters (ISO 3166-1 alpha-2)")
    private String countryCode; // Optional, defaults to organisation country or MY
}
