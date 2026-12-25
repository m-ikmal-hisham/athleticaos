package com.athleticaos.backend.utils;

import com.athleticaos.backend.dtos.tournament.TournamentResponse;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.TournamentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PublicTournamentRulesTest {

    @Test
    @DisplayName("isPublic(Tournament) requires published, not deleted, and non-null non-DRAFT status")
    void entityRule() {
        assertThat(PublicTournamentRules.isPublic((Tournament) null)).isFalse();
        assertThat(PublicTournamentRules.isPublic(Tournament.builder()
                .isPublished(true).deleted(false).status(TournamentStatus.PUBLISHED).build())).isTrue();
        assertThat(PublicTournamentRules.isPublic(Tournament.builder()
                .isPublished(true).deleted(null).status(TournamentStatus.LIVE).build())).isTrue();
        assertThat(PublicTournamentRules.isPublic(Tournament.builder()
                .isPublished(true).deleted(false).status(TournamentStatus.COMPLETED).build())).isTrue();

        assertThat(PublicTournamentRules.isPublic(Tournament.builder()
                .isPublished(false).deleted(false).status(TournamentStatus.PUBLISHED).build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(Tournament.builder()
                .isPublished(true).deleted(true).status(TournamentStatus.PUBLISHED).build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(Tournament.builder()
                .isPublished(true).deleted(false).status(TournamentStatus.DRAFT).build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(Tournament.builder()
                .isPublished(true).deleted(false).status(null).build())).isFalse();
    }

    @Test
    @DisplayName("isPublic(TournamentResponse) requires published and non-blank non-Draft status in any case")
    void dtoRule() {
        assertThat(PublicTournamentRules.isPublic((TournamentResponse) null)).isFalse();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status("Upcoming").build())).isTrue();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status("Ongoing").build())).isTrue();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status("Completed").build())).isTrue();

        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(false).status("Upcoming").build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status("Draft").build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status("DRAFT").build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status("draft").build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status(" dRaFt ").build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status(null).build())).isFalse();
        assertThat(PublicTournamentRules.isPublic(TournamentResponse.builder()
                .isPublished(true).status("   ").build())).isFalse();
    }
}
