package com.athleticaos.backend.config;

import com.athleticaos.backend.dtos.certificate.CertificateSettingsUpdateRequest;
import com.athleticaos.backend.dtos.match.MatchEventUpdateRequest;
import com.athleticaos.backend.dtos.match.MatchRenumberRequest;
import com.athleticaos.backend.dtos.match.MatchUpdateRequest;
import com.athleticaos.backend.dtos.official.RegisterOfficialRequest;
import com.athleticaos.backend.dtos.team.AddTeamStaffRequest;
import com.athleticaos.backend.dtos.tournament.ManualBracketCreateRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that explicit JSON null values for primitive number and boolean fields in request DTOs
 * continue to coerce to 0 or false under Jackson 3 with spring.jackson.use-jackson2-defaults=true.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class JacksonNullPrimitivesDeserializationTest {

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("MatchUpdateRequest accepts null for primitive boolean venueIdSet")
    void matchUpdateRequest_nullVenueIdSet_coercesToFalse() {
        MatchUpdateRequest req = objectMapper.readValue("{\"venueIdSet\":null}", MatchUpdateRequest.class);
        assertThat(req.isVenueIdSet()).isFalse();
    }

    @Test
    @DisplayName("MatchEventUpdateRequest accepts null for primitive boolean playerIdSet")
    void matchEventUpdateRequest_nullPlayerIdSet_coercesToFalse() {
        MatchEventUpdateRequest req = objectMapper.readValue("{\"playerIdSet\":null}", MatchEventUpdateRequest.class);
        assertThat(req.isPlayerIdSet()).isFalse();
    }

    @Test
    @DisplayName("MatchRenumberRequest accepts null for primitive boolean dryRun")
    void matchRenumberRequest_nullDryRun_coercesToFalse() {
        MatchRenumberRequest req = objectMapper.readValue("{\"dryRun\":null}", MatchRenumberRequest.class);
        assertThat(req.isDryRun()).isFalse();
    }

    @Test
    @DisplayName("ManualBracketCreateRequest accepts null for primitive int teamCount")
    void manualBracketCreateRequest_nullTeamCount_coercesToZero() {
        ManualBracketCreateRequest req = objectMapper.readValue("{\"teamCount\":null}", ManualBracketCreateRequest.class);
        assertThat(req.getTeamCount()).isZero();
    }

    @Test
    @DisplayName("CertificateSettingsUpdateRequest accepts null for primitive boolean showVerification")
    void certificateSettingsUpdateRequest_nullShowVerification_coercesToFalse() {
        CertificateSettingsUpdateRequest req = objectMapper.readValue(
                "{\"showVerification\":null}", CertificateSettingsUpdateRequest.class);
        assertThat(req.isShowVerification()).isFalse();
    }

    @Test
    @DisplayName("RegisterOfficialRequest accepts null for primitive boolean worldRugbyCertified")
    void registerOfficialRequest_nullWorldRugbyCertified_coercesToFalse() {
        RegisterOfficialRequest req = objectMapper.readValue(
                "{\"worldRugbyCertified\":null}", RegisterOfficialRequest.class);
        assertThat(req.isWorldRugbyCertified()).isFalse();
    }

    @Test
    @DisplayName("AddTeamStaffRequest accepts null for primitive boolean worldRugbyCertified")
    void addTeamStaffRequest_nullWorldRugbyCertified_coercesToFalse() {
        AddTeamStaffRequest req = objectMapper.readValue(
                "{\"worldRugbyCertified\":null}", AddTeamStaffRequest.class);
        assertThat(req.isWorldRugbyCertified()).isFalse();
    }
}
