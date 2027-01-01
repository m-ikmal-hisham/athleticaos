package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.WebMvcConfig;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.FileStorageService;
import com.athleticaos.backend.services.ImageDerivativeService;
import com.athleticaos.backend.services.PublicLogoAssetToken;
import com.athleticaos.backend.services.PublicLogoClassificationService;
import com.athleticaos.backend.services.PublicLogoUrlResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {PublicImageController.class, FileUploadController.class, ImageController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class, WebMvcConfig.class, PublicImageControllerSecurityTest.TestStorageConfig.class})
@TestPropertySource(properties = {
        "application.security.cors.allowed-origins=http://localhost:5173",
        "app.images.cache-control=public, max-age=86400, must-revalidate"
})
class PublicImageControllerSecurityTest {

    @TempDir
    static Path tempDir;

    @TestConfiguration
    static class TestStorageConfig {
        @Bean
        FileStorageService fileStorageService() {
            return new FileStorageService(tempDir.resolve("uploads").toString());
        }

        @Bean
        ImageDerivativeService imageDerivativeService() {
            return new ImageDerivativeService(
                    tempDir.resolve("image-cache").toString(),
                    10 * 1024 * 1024,
                    5 * 1024 * 1024,
                    4096,
                    16_000_000L,
                    2,
                    16,
                    5000);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FileStorageService fileStorageService;

    @MockitoBean
    private PublicLogoClassificationService classificationService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private String validFilename;
    private Path validFile;
    private String validAssetId;

    @BeforeEach
    void setUp() throws Exception {
        org.mockito.Mockito.doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());

        validFilename = "uuid_team_crest.png";
        validFile = fileStorageService.getStorageRoot().resolve(validFilename);
        Files.write(validFile, createTransparentPng(400, 400));
        validAssetId = PublicLogoAssetToken.encode(
                PublicLogoAssetToken.EntityType.TEAM, UUID.randomUUID(), validFilename);
    }

    @Test
    void getHeadAndConditional304FollowRfcSemanticsAndHeaders() throws Exception {
        when(classificationService.resolveAuthorizedLogo(validAssetId))
                .thenReturn(Optional.of(new PublicLogoClassificationService.ClassifiedLogo(
                        PublicLogoAssetToken.EntityType.TEAM, UUID.randomUUID(), validFilename, validFile)));

        // GET 200
        MvcResult getRes = mockMvc.perform(get("/api/public/images/logos/{id}", validAssetId).param("w", "160"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=86400, must-revalidate"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn();

        String etag = getRes.getResponse().getHeader(HttpHeaders.ETAG);
        byte[] body = getRes.getResponse().getContentAsByteArray();
        assertThat(etag).startsWith("\"").endsWith("\"");
        assertThat(body.length).isGreaterThan(0);
        assertThat(getRes.getResponse().getContentLength()).isEqualTo(body.length);

        // HEAD 200: matching Content-Length, ETag, Cache-Control, empty body
        MvcResult headRes = mockMvc.perform(head("/api/public/images/logos/{id}", validAssetId).param("w", "160"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=86400, must-revalidate"))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, body.length))
                .andReturn();
        assertThat(headRes.getResponse().getContentAsByteArray()).isEmpty();

        // Conditional GET with matching If-None-Match -> 304 Not Modified, empty body
        MvcResult notMod = mockMvc.perform(get("/api/public/images/logos/{id}", validAssetId)
                        .param("w", "160")
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=86400, must-revalidate"))
                .andReturn();
        assertThat(notMod.getResponse().getContentAsByteArray()).isEmpty();

        // Revoked / replaced asset returns 404 + no-store EVEN when client sends previously valid ETag
        when(classificationService.resolveAuthorizedLogo(validAssetId)).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/public/images/logos/{id}", validAssetId)
                        .param("w", "160")
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void allErrorsIncludingFrameworkTypeMismatchReturnNoStore() throws Exception {
        // Unknown width -> 400 + no-store
        mockMvc.perform(get("/api/public/images/logos/{id}", validAssetId).param("w", "640"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // Non-numeric width (Spring MethodArgumentTypeMismatch -> GlobalExceptionHandler) -> 400 + no-store
        mockMvc.perform(get("/api/public/images/logos/{id}", validAssetId).param("w", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // Unknown / unauthorized asset -> 404 + no-store
        when(classificationService.resolveAuthorizedLogo("unknown")).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/public/images/logos/unknown").param("w", "160"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void corsAllowsHeadAndLegacyUploadRoutesRemainNoStoreAndContained() throws Exception {
        // CORS preflight permits HEAD
        mockMvc.perform(options("/api/public/images/logos/{id}", validAssetId)
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "HEAD"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, org.hamcrest.Matchers.containsString("HEAD")));

        // Legacy /api/v1/uploads/{filename} works for valid file AND keeps Spring Security no-store
        mockMvc.perform(get("/api/v1/uploads/{filename}", validFilename))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")));

        // Legacy /uploads/{filename} static handler serves valid file with no-store
        mockMvc.perform(get("/uploads/{filename}", validFilename))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")));

        // Dotfile in uploads root is blocked on BOTH /api/v1/uploads and /uploads/**
        Files.writeString(fileStorageService.getStorageRoot().resolve(".secret.png"), "hidden");
        mockMvc.perform(get("/api/v1/uploads/.secret.png"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(get("/uploads/.secret.png"))
                .andExpect(status().isNotFound());
    }

    @Test
    void emittedAbsoluteUrlInRealRequestContextResolvesDirectlyOnImageEndpoint() throws Exception {
        UUID teamId = UUID.randomUUID();
        PublicLogoUrlResolver resolver = new PublicLogoUrlResolver(List.of("https://api.athleticaos.com"));

        MockHttpServletRequest httpReq = new MockHttpServletRequest("GET", "/api/public/teams");
        httpReq.setScheme("https");
        httpReq.setServerName("api.athleticaos.com");
        httpReq.setServerPort(443);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpReq));
        String emittedUrl;
        try {
            emittedUrl = resolver.resolve(
                    PublicLogoAssetToken.EntityType.TEAM, teamId, "/api/v1/uploads/" + validFilename);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }

        assertThat(emittedUrl).contains("?w=160").doesNotContain("%3F");
        URI parsed = URI.create(emittedUrl);
        String emittedAssetId = parsed.getPath().substring("/api/public/images/logos/".length());
        assertThat(emittedAssetId).hasSize(35);
        assertThat(parsed.getQuery()).isEqualTo("w=160");

        when(classificationService.resolveAuthorizedLogo(emittedAssetId))
                .thenReturn(Optional.of(new PublicLogoClassificationService.ClassifiedLogo(
                        PublicLogoAssetToken.EntityType.TEAM, teamId, validFilename, validFile)));

        mockMvc.perform(get(parsed.getPath() + "?" + parsed.getQuery()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=86400, must-revalidate"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void authenticatedLogoUploadValidatesFormatAndStoresOriginal() throws Exception {
        // Valid PNG accepted
        byte[] png = createTransparentPng(200, 200);
        mockMvc.perform(multipart("/api/v1/uploads/logo")
                        .file(new MockMultipartFile("file", "crest.png", "image/png", png)))
                .andExpect(status().isOk());

        // SVG rejected with 400 + no-store
        mockMvc.perform(multipart("/api/v1/uploads/logo")
                        .file(new MockMultipartFile("file", "bad.svg", "image/svg+xml", "<svg/>".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")));
    }

    private static byte[] createTransparentPng(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.BLUE);
            g.fillOval(w / 4, h / 4, w / 2, h / 2);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
