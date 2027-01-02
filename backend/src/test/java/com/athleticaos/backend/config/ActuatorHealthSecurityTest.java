package com.athleticaos.backend.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the public actuator health contract: /actuator/health responds 200 without
 * authentication and exposes only status (no probe groups, components or details), while
 * /actuator/health/liveness and /actuator/health/readiness return 403 without signing in.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ActuatorHealthSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Anonymous GET /actuator/health returns 200 with only status UP")
    void actuatorHealth_anonymous_returns200WithOnlyStatus() throws Exception {
        String body = mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.groups").doesNotExist())
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = objectMapper.readTree(body);
        assertThat(root.propertyNames()).containsExactly("status");
    }

    @Test
    @DisplayName("Anonymous GET /actuator/health/liveness returns 403")
    void actuatorHealthLiveness_anonymous_returns403() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Anonymous GET /actuator/health/readiness returns 403")
    void actuatorHealthReadiness_anonymous_returns403() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isForbidden());
    }
}
