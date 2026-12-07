package com.athleticaos.backend.services;

import com.athleticaos.backend.utils.URLUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rewrites eligible local public logo URLs to the dedicated cached derivative endpoint
 * ({@code /api/public/images/logos/{assetId}?w=160}) without performing disk or database I/O.
 *
 * <p>Phase 1 only rewrites local PNG/JPEG uploads. Existing SVG, WebP, animated GIF, or
 * unknown-extension uploads stay on their original URL ({@code no-store}) so they keep
 * rendering without broken fallbacks and never enter the public image cache.
 * Genuinely external third-party URLs are returned unchanged.
 */
@Service
public class PublicLogoUrlResolver {

    public static final int DEFAULT_WIDTH = 160;
    public static final String PUBLIC_LOGO_PATH_PREFIX = "/api/public/images/logos/";

    private static final Set<String> OPTIMISABLE_EXTENSIONS = Set.of(".png", ".jpg", ".jpeg");

    private final List<String> allowedOwnOrigins;

    public PublicLogoUrlResolver() {
        this(List.of());
    }

    @Autowired
    public PublicLogoUrlResolver(@Value("${app.images.own-origins:}") String ownOriginsCsv) {
        this(parseOrigins(ownOriginsCsv));
    }

    public PublicLogoUrlResolver(List<String> allowedOwnOrigins) {
        this.allowedOwnOrigins = allowedOwnOrigins == null ? List.of() : List.copyOf(allowedOwnOrigins);
    }

    public List<String> getAllowedOwnOrigins() {
        return allowedOwnOrigins;
    }

    /**
     * Resolves a raw entity {@code logoUrl} into either the opaque public derivative URL
     * (when it is an eligible local PNG/JPEG upload) or the absolute original URL otherwise.
     */
    public String resolve(PublicLogoAssetToken.EntityType entityType, UUID entityId, String rawLogoUrl) {
        if (rawLogoUrl == null || rawLogoUrl.isBlank()) {
            return rawLogoUrl;
        }
        if (entityType == null || entityId == null) {
            return URLUtils.makeAbsolute(rawLogoUrl);
        }
        Optional<String> localFileName = FileStorageService.extractLocalUploadFilename(rawLogoUrl, allowedOwnOrigins);
        if (localFileName.isEmpty() || !hasOptimisableExtension(localFileName.get())) {
            return URLUtils.makeAbsolute(rawLogoUrl);
        }
        String assetId = PublicLogoAssetToken.encode(entityType, entityId, localFileName.get());
        // Build the absolute path FIRST, then append the validated numeric query parameter.
        // Passing "?w=160" into URLUtils.makeAbsolute() causes ServletUriComponentsBuilder.path()
        // to URI-encode '?' as "%3F" inside a real HTTP request context.
        String absolutePath = URLUtils.makeAbsolute(PUBLIC_LOGO_PATH_PREFIX + assetId);
        return absolutePath + "?w=" + DEFAULT_WIDTH;
    }

    /**
     * Resolves a team logo with organisation fallback. When the team has no logo of its own,
     * the returned token is bound to the {@link PublicLogoAssetToken.EntityType#ORGANISATION}
     * so all teams sharing that organisation logo share a single cacheable identity.
     */
    public String resolveTeamOrOrg(UUID teamId, String teamLogoUrl, UUID orgId, String orgLogoUrl) {
        if (teamLogoUrl != null && !teamLogoUrl.isBlank()) {
            return resolve(PublicLogoAssetToken.EntityType.TEAM, teamId, teamLogoUrl);
        }
        if (orgLogoUrl != null && !orgLogoUrl.isBlank()) {
            return resolve(PublicLogoAssetToken.EntityType.ORGANISATION, orgId, orgLogoUrl);
        }
        return null;
    }

    public static boolean hasOptimisableExtension(String fileName) {
        if (fileName == null) {
            return false;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (String ext : OPTIMISABLE_EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    static List<String> parseOrigins(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
    }
}
