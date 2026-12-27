package com.athleticaos.backend.entities;

import com.athleticaos.backend.enums.TeamType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "teams")
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organisation_id", nullable = false)
    private Organisation organisation;

    @Column(unique = true, length = 255)
    private String slug;

    @Column(name = "logo_url")
    private String logoUrl;

    @Column(nullable = false)
    private String name;

    @Column(name = "short_name", length = 5)
    private String shortName;

    @Column(nullable = false)
    private String category; // MENS, WOMENS, MIXED

    @Column(name = "age_group", nullable = false)
    private String ageGroup;

    @Column
    private String division; // Premier, Division 1, Division 2, School

    @Column
    private String state; // State/Region

    @Column
    @Builder.Default
    private String status = "Active"; // Active, Inactive

    @Enumerated(EnumType.STRING)
    @Column(name = "team_type", nullable = false, length = 20)
    @Builder.Default
    private TeamType teamType = TeamType.CLUB;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
