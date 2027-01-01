package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.WebMvcConfig;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.FileStorageService;
import com.athleticaos.backend.services.ImageDerivativeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Access rules for uploaded media: anyone can read a file, only signed-in users can add one. */
@WebMvcTest(controllers = FileUploadController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, WebMvcConfig.class,
        FileUploadControllerSecurityTest.TestStorageConfig.class})
@TestPropertySource(properties = "application.security.cors.allowed-origins=http://localhost:5173")
class FileUploadControllerSecurityTest {

    private static final String EXISTING_FILE = "uuid_photo.png";

    @TempDir
    static Path tempDir;

    @TestConfiguration
    static class TestStorageConfig {
        @Bean
        FileStorageService fileStorageService() {
            return new FileStorageService(tempDir.resolve("uploads").toString());
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FileStorageService fileStorageService;

    @MockitoBean
    private ImageDerivativeService imageDerivativeService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private final MockMultipartFile photo =
            new MockMultipartFile("file", "photo.png", "image/png", new byte[] {1, 2, 3});

    @BeforeEach
    void setUp() throws Exception {
        org.mockito.Mockito.doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());

        for (Path file : storedFiles()) {
            Files.delete(file);
        }
        Files.write(fileStorageService.getStorageRoot().resolve(EXISTING_FILE), new byte[] {9, 8, 7});
    }

    private List<Path> storedFiles() throws IOException {
        try (Stream<Path> files = Files.list(fileStorageService.getStorageRoot())) {
            return files.toList();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/uploads", "/api/v1/uploads/", "/api/v1/uploads/logo"})
    void signedOutUploadIsRefusedAndStoresNothing(String path) throws Exception {
        mockMvc.perform(multipart(path).file(photo))
                .andExpect(status().isForbidden());

        assertThat(storedFiles()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/uploads/" + EXISTING_FILE, "/uploads/" + EXISTING_FILE})
    void signedOutWritesToAnExistingFileAreRefused(String path) throws Exception {
        mockMvc.perform(post(path)).andExpect(status().isForbidden());
        mockMvc.perform(put(path)).andExpect(status().isForbidden());
        mockMvc.perform(delete(path)).andExpect(status().isForbidden());

        assertThat(storedFiles()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/uploads", "/api/v1/uploads/logo"})
    @WithMockUser
    void signedInUploadIsStored(String path) throws Exception {
        mockMvc.perform(multipart(path).file(photo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.startsWith("/api/v1/uploads/")));

        assertThat(storedFiles()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/uploads/" + EXISTING_FILE, "/uploads/" + EXISTING_FILE})
    void signedOutVisitorsCanStillReadFiles(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(content().bytes(new byte[] {9, 8, 7}));
        mockMvc.perform(head(path)).andExpect(status().isOk());
    }

    @Test
    void uploadPreflightFromTheAdminAppStillWorks() throws Exception {
        mockMvc.perform(options("/api/v1/uploads")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
    }
}
