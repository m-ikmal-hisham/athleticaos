package com.athleticaos.backend.services;

import com.athleticaos.backend.controllers.PublicOrganisationController;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/**
 * Classifies whether an opaque {@code assetId} refers to a currently public logo belonging
 * to an active/public organisation, active public team, or published non-draft tournament.
 *
 * <p>Permission and current-logo-hash verification ALWAYS run against the database before
 * any filesystem lookup occurs. Player photos, user avatars, certificate signatures,
 * unreferenced uploads, inactive/deleted/draft entities, and replaced/removed logos are
 * unconditionally denied.
 */
@Service
@RequiredArgsConstructor
public class PublicLogoClassificationService {

    private final OrganisationRepository organisationRepository;
    private final TeamRepository teamRepository;
    private final TournamentRepository tournamentRepository;
    private final FileStorageService fileStorageService;
    private final PublicLogoUrlResolver publicLogoUrlResolver;

    public record ClassifiedLogo(
            PublicLogoAssetToken.EntityType entityType,
            UUID entityId,
            String canonicalFilename,
            Path resolvedFile) {
    }

    /**
     * Strict public visibility rule for tournaments on the public image route (default-deny):
     * must be published, not deleted, and not in {@link TournamentStatus#DRAFT}.
     */
    public static boolean isTournamentPublicForLogo(Tournament tournament) {
        if (tournament == null) {
            return false;
        }
        if (!tournament.isPublished() || Boolean.TRUE.equals(tournament.getDeleted())) {
            return false;
        }
        return tournament.getStatus() != TournamentStatus.DRAFT;
    }

    @Transactional(readOnly = true)
    public Optional<ClassifiedLogo> resolveAuthorizedLogo(String assetId) {
        Optional<PublicLogoAssetToken.DecodedToken> decodedOpt = PublicLogoAssetToken.decode(assetId);
        if (decodedOpt.isEmpty()) {
            return Optional.empty();
        }
        PublicLogoAssetToken.DecodedToken token = decodedOpt.get();

        // 1. Classify permission in DB BEFORE any filesystem touch.
        Optional<String> authorizedRawUrl = lookupAuthorizedLogoUrl(token.entityType(), token.entityId());
        if (authorizedRawUrl.isEmpty()) {
            return Optional.empty();
        }

        // 2. Verify URL is a local upload and matches the exact filename digest in the token.
        Optional<String> canonicalFilenameOpt = FileStorageService.extractLocalUploadFilename(
                authorizedRawUrl.get(), publicLogoUrlResolver.getAllowedOwnOrigins());
        if (canonicalFilenameOpt.isEmpty()) {
            return Optional.empty();
        }
        String canonicalFilename = canonicalFilenameOpt.get();
        if (!token.matchesFilename(canonicalFilename)) {
            return Optional.empty();
        }

        // 3. Only after permission + token hash succeed, resolve contained file on disk.
        Optional<Path> resolvedFile = fileStorageService.resolveContainedUploadFile(canonicalFilename);
        if (resolvedFile.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new ClassifiedLogo(
                token.entityType(),
                token.entityId(),
                canonicalFilename,
                resolvedFile.get()));
    }

    private Optional<String> lookupAuthorizedLogoUrl(PublicLogoAssetToken.EntityType entityType, UUID entityId) {
        return switch (entityType) {
            case ORGANISATION -> organisationRepository.findById(entityId)
                    .filter(PublicOrganisationController::isOrganisationPublic)
                    .map(Organisation::getLogoUrl)
                    .filter(url -> url != null && !url.isBlank());
            case TEAM -> teamRepository.findByIdWithOrganisation(entityId)
                    .filter(PublicOrganisationController::isTeamPublic)
                    .map(Team::getLogoUrl)
                    .filter(url -> url != null && !url.isBlank());
            case TOURNAMENT -> tournamentRepository.findById(entityId)
                    .filter(PublicLogoClassificationService::isTournamentPublicForLogo)
                    .map(Tournament::getLogoUrl)
                    .filter(url -> url != null && !url.isBlank());
        };
    }
}
