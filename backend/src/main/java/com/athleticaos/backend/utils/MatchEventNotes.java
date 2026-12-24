package com.athleticaos.backend.utils;

/**
 * Shared helpers for structured match-event conventions stored in {@code MatchEvent.notes}.
 */
public final class MatchEventNotes {

    public static final String AUTOMATIC_RED_CARD_MARKER = "Automatic red card";
    public static final String AUTOMATIC_RED_CARD_NOTE = "Automatic red card: second yellow card in match";
    private static final String SUBSTITUTION_IN_SEPARATOR = " | IN: ";

    private MatchEventNotes() {
    }

    /** Older substitutions name the player coming on only in the notes ("OUT: A | IN: B"). */
    public static String substitutedOnName(String notes) {
        if (notes == null) {
            return null;
        }
        int idx = notes.indexOf(SUBSTITUTION_IN_SEPARATOR);
        if (idx < 0) {
            return null;
        }
        String name = notes.substring(idx + SUBSTITUTION_IN_SEPARATOR.length()).trim();
        return name.isEmpty() ? null : name;
    }

    /** True when the note marks an automatic red card issued for a second yellow card. */
    public static boolean isAutomaticRedCard(String notes) {
        return notes != null && notes.contains(AUTOMATIC_RED_CARD_MARKER);
    }
}
