package com.athleticaos.backend.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PublicLogoUrlAndContainmentTest {

    @TempDir
    Path tempDir;

    @Test
    void resolveInRealHttpRequestContextProducesUnencodedQueryAndValid35CharAssetId() {
        PublicLogoUrlResolver resolver = new PublicLogoUrlResolver(List.of("https://api.athleticaos.com"));
        UUID teamId = UUID.randomUUID();

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/public/teams");
        request.setScheme("https");
        request.setServerName("api.athleticaos.com");
        request.setServerPort(443);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            String fromRelative = resolver.resolve(
                    PublicLogoAssetToken.EntityType.TEAM, teamId, "/api/v1/uploads/uuid_crest.png");
            String fromOwnAbsolute = resolver.resolve(
                    PublicLogoAssetToken.EntityType.TEAM, teamId, "https://api.athleticaos.com/api/v1/uploads/uuid_crest.png");

            assertThat(fromRelative).isEqualTo(fromOwnAbsolute);
            assertThat(fromRelative).doesNotContain("%3F").doesNotContain("%3f");
            assertThat(fromRelative).startsWith("https://api.athleticaos.com/api/public/images/logos/");
            assertThat(fromRelative).endsWith("?w=160");

            URI uri = URI.create(fromRelative);
            assertThat(uri.getQuery()).isEqualTo("w=160");
            assertThat(uri.getPath()).startsWith("/api/public/images/logos/");
            String assetId = uri.getPath().substring("/api/public/images/logos/".length());
            assertThat(assetId).hasSize(35);
            assertThat(PublicLogoAssetToken.decode(assetId)).isPresent();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void urlResolverHandlesRelativeOwnOriginForeignProtocolRelativeAndNonOptimisableFormats() {
        PublicLogoUrlResolver resolver = new PublicLogoUrlResolver(
                List.of("https://api.athleticaos.com", "http://localhost:8080"));
        UUID teamId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();

        // Relative /api/v1/uploads PNG -> rewritten to opaque /api/public/images/logos/{id}?w=160
        String relPng = resolver.resolve(PublicLogoAssetToken.EntityType.TEAM, teamId, "/api/v1/uploads/uuid_club.png");
        assertThat(relPng).startsWith("/api/public/images/logos/").endsWith("?w=160");

        // Relative /uploads JPEG -> rewritten
        String relJpg = resolver.resolve(PublicLogoAssetToken.EntityType.TEAM, teamId, "/uploads/uuid_club.jpeg");
        assertThat(relJpg).startsWith("/api/public/images/logos/").endsWith("?w=160");

        // Own configured absolute API URL -> rewritten to exact same token as relative
        String ownAbs = resolver.resolve(
                PublicLogoAssetToken.EntityType.TEAM, teamId, "https://api.athleticaos.com/api/v1/uploads/uuid_club.png");
        assertThat(ownAbs).isEqualTo(relPng);

        // Foreign host -> preserved unchanged (never rewritten)
        String foreign = resolver.resolve(
                PublicLogoAssetToken.EntityType.TEAM, teamId, "https://cdn.example.org/api/v1/uploads/uuid_club.png");
        assertThat(foreign).isEqualTo("https://cdn.example.org/api/v1/uploads/uuid_club.png");

        // Protocol-relative URL -> preserved unchanged (never treated as local)
        String protoRel = resolver.resolve(
                PublicLogoAssetToken.EntityType.TEAM, teamId, "//evil.example/api/v1/uploads/uuid_club.png");
        assertThat(protoRel).isEqualTo("//evil.example/api/v1/uploads/uuid_club.png");

        // Existing SVG / WebP / GIF -> preserved on original URL (no-store), NOT rewritten to public image cache
        assertThat(resolver.resolve(PublicLogoAssetToken.EntityType.TEAM, teamId, "/api/v1/uploads/uuid_logo.svg"))
                .isEqualTo("/api/v1/uploads/uuid_logo.svg");
        assertThat(resolver.resolve(PublicLogoAssetToken.EntityType.TEAM, teamId, "/api/v1/uploads/uuid_logo.webp"))
                .isEqualTo("/api/v1/uploads/uuid_logo.webp");
        assertThat(resolver.resolve(PublicLogoAssetToken.EntityType.TEAM, teamId, "/api/v1/uploads/uuid_logo.gif"))
                .isEqualTo("/api/v1/uploads/uuid_logo.gif");

        // Replacement logo produces a different assetId
        String replaced = resolver.resolve(PublicLogoAssetToken.EntityType.TEAM, teamId, "/api/v1/uploads/uuid2_club.png");
        assertThat(replaced).startsWith("/api/public/images/logos/").isNotEqualTo(relPng);

        // Organisation fallback shares identical assetId across different teams
        UUID teamA = UUID.randomUUID();
        UUID teamB = UUID.randomUUID();
        String fallbackA = resolver.resolveTeamOrOrg(teamA, null, orgId, "/api/v1/uploads/org_crest.png");
        String fallbackB = resolver.resolveTeamOrOrg(teamB, "", orgId, "/api/v1/uploads/org_crest.png");
        String directOrg = resolver.resolve(PublicLogoAssetToken.EntityType.ORGANISATION, orgId, "/api/v1/uploads/org_crest.png");
        assertThat(fallbackA).isEqualTo(fallbackB).isEqualTo(directOrg);
    }

    @Test
    void storageContainmentRejectsTraversalDotfilesSubdirsDirectoriesAndEscapingSymlinks() throws Exception {
        Path uploadsDir = tempDir.resolve("uploads");
        Path outsideDir = tempDir.resolve("outside");
        Files.createDirectories(uploadsDir);
        Files.createDirectories(outsideDir);

        Path validFile = uploadsDir.resolve("uuid_valid.png");
        Files.writeString(validFile, "ok");

        Path dotFile = uploadsDir.resolve(".hidden.png");
        Files.writeString(dotFile, "secret");

        Path subDir = uploadsDir.resolve(".derivatives");
        Files.createDirectories(subDir);
        Files.writeString(subDir.resolve("cached.png"), "cached");

        Path secretOutside = outsideDir.resolve("secret.png");
        Files.writeString(secretOutside, "outside-secret");

        Path escapingSymlink = uploadsDir.resolve("escape.png");
        Files.createSymbolicLink(escapingSymlink, secretOutside);

        FileStorageService storage = new FileStorageService(uploadsDir.toString());

        // Valid flat file resolves
        assertThat(storage.resolveContainedUploadFile("uuid_valid.png")).isPresent();

        // Traversal, dotfiles, subdirs, directory, and escaping symlink all rejected
        assertThat(storage.resolveContainedUploadFile("../outside/secret.png")).isEmpty();
        assertThat(storage.resolveContainedUploadFile(".hidden.png")).isEmpty();
        assertThat(storage.resolveContainedUploadFile(".derivatives/cached.png")).isEmpty();
        assertThat(storage.resolveContainedUploadFile(".derivatives")).isEmpty();
        assertThat(storage.resolveContainedUploadFile("escape.png")).isEmpty();
        assertThat(storage.resolveContainedUploadFile("sub/file.png")).isEmpty();
        assertThat(storage.resolveContainedUploadFile("bad\0name.png")).isEmpty();
    }
}
