package com.athleticaos.backend.services;

import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicLogoClassificationServiceTest {

    @Mock
    private OrganisationRepository organisationRepository;

    @Mock
    private TeamRepository teamRepository;

    @Mock
    private TournamentRepository tournamentRepository;

    @Mock
    private FileStorageService fileStorageService;

    private PublicLogoClassificationService service;

    @BeforeEach
    void setUp() {
        PublicLogoUrlResolver resolver = new PublicLogoUrlResolver(List.of("https://api.athleticaos.com"));
        service = new PublicLogoClassificationService(
                organisationRepository, teamRepository, tournamentRepository, fileStorageService, resolver);
    }

    @Test
    void inactiveDeletedDraftOrReplacedEntitiesAreDeniedBeforeFilesystemTouch() {
        UUID orgId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID tournamentId = UUID.randomUUID();
        String file = "uuid_logo.png";

        // 1. Deleted organisation -> denied without touching FileStorageService
        Organisation deletedOrg = Organisation.builder().id(orgId).deleted(true).status("Active").logoUrl("/api/v1/uploads/" + file).build();
        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(deletedOrg));
        String orgToken = PublicLogoAssetToken.encode(PublicLogoAssetToken.EntityType.ORGANISATION, orgId, file);
        assertThat(service.resolveAuthorizedLogo(orgToken)).isEmpty();

        // 2. Team with inactive parent org -> denied
        Organisation inactiveOrg = Organisation.builder().id(UUID.randomUUID()).deleted(false).status("Inactive").build();
        Team team = Team.builder().id(teamId).status("Active").organisation(inactiveOrg).logoUrl("/api/v1/uploads/" + file).build();
        when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.of(team));
        String teamToken = PublicLogoAssetToken.encode(PublicLogoAssetToken.EntityType.TEAM, teamId, file);
        assertThat(service.resolveAuthorizedLogo(teamToken)).isEmpty();

        // 3. Published tournament still in DRAFT status -> default-deny
        Tournament draftTournament = Tournament.builder()
                .id(tournamentId).isPublished(true).deleted(false).status(TournamentStatus.DRAFT)
                .logoUrl("/api/v1/uploads/" + file).build();
        when(tournamentRepository.findById(tournamentId)).thenReturn(Optional.of(draftTournament));
        String tourToken = PublicLogoAssetToken.encode(PublicLogoAssetToken.EntityType.TOURNAMENT, tournamentId, file);
        assertThat(service.resolveAuthorizedLogo(tourToken)).isEmpty();

        // 4. Replaced logo (token hash no longer matches current DB logoUrl) -> denied
        Organisation activeOrg = Organisation.builder().id(orgId).deleted(false).status("Active").logoUrl("/api/v1/uploads/uuid_new_logo.png").build();
        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(activeOrg));
        assertThat(service.resolveAuthorizedLogo(orgToken)).isEmpty();

        // Crucially: FileStorageService was NEVER touched for any denied entity!
        verify(fileStorageService, never()).resolveContainedUploadFile(anyString());
    }

    @Test
    void activePublicEntitiesResolveAuthorizedFile() {
        UUID orgId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID tournamentId = UUID.randomUUID();
        String file = "uuid_public_crest.png";
        Path fakePath = Path.of("/tmp/uploads/" + file);

        Organisation activeOrg = Organisation.builder().id(orgId).deleted(false).status("Active")
                .logoUrl("/api/v1/uploads/" + file).build();
        Team activeTeam = Team.builder().id(teamId).status("Active").organisation(activeOrg)
                .logoUrl("/api/v1/uploads/" + file).build();
        Tournament publishedTournament = Tournament.builder().id(tournamentId).isPublished(true).deleted(false)
                .status(TournamentStatus.PUBLISHED).logoUrl("/api/v1/uploads/" + file).build();

        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(activeOrg));
        when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.of(activeTeam));
        when(tournamentRepository.findById(tournamentId)).thenReturn(Optional.of(publishedTournament));
        when(fileStorageService.resolveContainedUploadFile(file)).thenReturn(Optional.of(fakePath));

        assertThat(service.resolveAuthorizedLogo(PublicLogoAssetToken.encode(PublicLogoAssetToken.EntityType.ORGANISATION, orgId, file))).isPresent();
        assertThat(service.resolveAuthorizedLogo(PublicLogoAssetToken.encode(PublicLogoAssetToken.EntityType.TEAM, teamId, file))).isPresent();
        assertThat(service.resolveAuthorizedLogo(PublicLogoAssetToken.encode(PublicLogoAssetToken.EntityType.TOURNAMENT, tournamentId, file))).isPresent();
    }
}
