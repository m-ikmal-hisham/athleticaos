package com.athleticaos.backend.utils;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MatchEventNotesTest {

    @Test
    void substitutedOnName_extractsNameFromLegacyNote() {
        assertThat(MatchEventNotes.substitutedOnName("OUT: Ali Ahmad | IN: Bala Subra"))
                .isEqualTo("Bala Subra");
        assertThat(MatchEventNotes.substitutedOnName("OUT: Ali | IN:   Jane Doe  "))
                .isEqualTo("Jane Doe");
    }

    @Test
    void substitutedOnName_returnsNullWhenMissingOrBlank() {
        assertThat(MatchEventNotes.substitutedOnName(null)).isNull();
        assertThat(MatchEventNotes.substitutedOnName("")).isNull();
        assertThat(MatchEventNotes.substitutedOnName("Tactical swap")).isNull();
        assertThat(MatchEventNotes.substitutedOnName("OUT: Ali | IN:   ")).isNull();
    }

    @Test
    void isAutomaticRedCard_detectsAutomaticRedCardText() {
        assertThat(MatchEventNotes.isAutomaticRedCard(MatchEventNotes.AUTOMATIC_RED_CARD_NOTE)).isTrue();
        assertThat(MatchEventNotes.isAutomaticRedCard("Automatic red card")).isTrue();
        assertThat(MatchEventNotes.isAutomaticRedCard("High tackle")).isFalse();
        assertThat(MatchEventNotes.isAutomaticRedCard("")).isFalse();
        assertThat(MatchEventNotes.isAutomaticRedCard(null)).isFalse();
    }
}
