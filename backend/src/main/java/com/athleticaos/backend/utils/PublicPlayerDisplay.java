package com.athleticaos.backend.utils;

import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;

import java.util.UUID;

/**
 * Single shared helper for producing public player identity/display fields.
 * Soft-deleted players expose no real name, photo, slug, or link/ID, and set {@code removed = true}.
 * Players who merely left a team or changed club are not deleted and keep their details.
 */
public final class PublicPlayerDisplay {

    public record PublicPlayerIdentity(
            boolean removed,
            UUID playerId,
            String fullName,
            String firstName,
            String lastName,
            String slug,
            String photoUrl
    ) {
        public static final PublicPlayerIdentity EMPTY =
                new PublicPlayerIdentity(false, null, null, null, null, null, null);
        public static final PublicPlayerIdentity REMOVED =
                new PublicPlayerIdentity(true, null, null, null, null, null, null);
    }

    private PublicPlayerDisplay() {
    }

    public static boolean isDeleted(Player player) {
        return player != null && Boolean.TRUE.equals(player.getDeleted());
    }

    public static PublicPlayerIdentity from(Player player) {
        if (player == null) {
            return PublicPlayerIdentity.EMPTY;
        }
        if (isDeleted(player)) {
            return PublicPlayerIdentity.REMOVED;
        }
        Person person = player.getPerson();
        String firstName = person != null ? person.getFirstName() : null;
        String lastName = person != null ? person.getLastName() : null;
        String fullName = formatFullName(firstName, lastName);
        return new PublicPlayerIdentity(
                false,
                player.getId(),
                fullName,
                firstName,
                lastName,
                player.getSlug(),
                URLUtils.makeAbsolute(player.getPhotoUrl())
        );
    }

    public static String formatFullName(String firstName, String lastName) {
        String first = firstName != null ? firstName.trim() : "";
        String last = lastName != null ? lastName.trim() : "";
        String combined = (first + " " + last).trim();
        return combined.isEmpty() ? null : combined;
    }
}
