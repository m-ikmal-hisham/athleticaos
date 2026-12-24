package com.athleticaos.backend.utils;

import com.athleticaos.backend.dtos.tournament.TournamentResponse;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.TournamentStatus;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

/**
 * Single shared visibility rule for publicly visible tournaments:
 * published, not deleted, and status present and not Draft (any letter case).
 */
public final class PublicTournamentRules {

    /**
     * JPQL predicate for a tournament alias {@code t} matching {@link #isPublic(Tournament)}.
     */
    public static final String JPQL_IS_PUBLIC_T =
            "t.isPublished = true AND (t.deleted IS NULL OR t.deleted = false) " +
            "AND t.status IS NOT NULL AND t.status <> com.athleticaos.backend.enums.TournamentStatus.DRAFT";

    private PublicTournamentRules() {
    }

    public static boolean isPublic(Tournament tournament) {
        if (tournament == null || !tournament.isPublished() || Boolean.TRUE.equals(tournament.getDeleted())) {
            return false;
        }
        return tournament.getStatus() != null && tournament.getStatus() != TournamentStatus.DRAFT;
    }

    public static boolean isPublic(TournamentResponse tournament) {
        if (tournament == null || !tournament.isPublished()) {
            return false;
        }
        String status = tournament.getStatus();
        return status != null && !status.isBlank() && !"draft".equalsIgnoreCase(status.trim());
    }

    public static Predicate isPublicPredicate(Path<Tournament> tournamentPath, CriteriaBuilder cb) {
        return cb.and(
                cb.isTrue(tournamentPath.get("isPublished")),
                cb.or(cb.isNull(tournamentPath.get("deleted")), cb.isFalse(tournamentPath.get("deleted"))),
                cb.isNotNull(tournamentPath.get("status")),
                cb.notEqual(tournamentPath.get("status"), TournamentStatus.DRAFT)
        );
    }
}
