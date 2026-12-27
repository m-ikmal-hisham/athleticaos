package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.MatchLineup;
import com.athleticaos.backend.services.stats.PlayerStatsCalculator;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface MatchLineupRepository extends JpaRepository<MatchLineup, UUID> {
    List<MatchLineup> findByMatchId(UUID matchId);

    @org.springframework.data.jpa.repository.Query("SELECT l FROM MatchLineup l JOIN FETCH l.player p LEFT JOIN FETCH p.person WHERE l.match.id = :matchId AND l.team.id = :teamId")
    List<MatchLineup> findByMatchIdAndTeamId(@org.springframework.data.repository.query.Param("matchId") UUID matchId, @org.springframework.data.repository.query.Param("teamId") UUID teamId);

    void deleteByMatchIdAndTeamId(UUID matchId, UUID teamId);

        @org.springframework.data.jpa.repository.Query("SELECT COUNT(l) FROM MatchLineup l WHERE l.player.id = :playerId AND l.match.tournament.id = :tournamentId AND l.match.deleted = false")
        long countByPlayerIdAndMatch_TournamentId(@org.springframework.data.repository.query.Param("playerId") UUID playerId, @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

        @org.springframework.data.jpa.repository.Query("SELECT l FROM MatchLineup l JOIN FETCH l.match m LEFT JOIN FETCH l.team LEFT JOIN FETCH l.player p LEFT JOIN FETCH p.person WHERE m.tournament.id = :tournamentId AND m.deleted = false")
        List<MatchLineup> findByMatch_Tournament_Id(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    void deleteByMatch_Tournament_Id(UUID tournamentId);

        @org.springframework.data.jpa.repository.Query("SELECT l FROM MatchLineup l JOIN FETCH l.match m JOIN FETCH m.tournament LEFT JOIN FETCH l.team t LEFT JOIN FETCH t.organisation WHERE l.player.id = :playerId AND m.deleted = false")
        List<MatchLineup> findByPlayerId(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

    List<MatchLineup> findByMatchIdAndPlayerIdIn(UUID matchId, List<UUID> playerIds);

    void deleteByMatchId(UUID matchId);

    void deleteByMatchIdIn(List<UUID> matchIds);

    @org.springframework.data.jpa.repository.Query("SELECT COUNT(DISTINCT l.player.id) FROM MatchLineup l LEFT JOIN l.match m LEFT JOIN m.stage s LEFT JOIN s.category c WHERE m.tournament.id = :tournamentId AND m.deleted = false AND (:isCategoryIdNull = true OR c.id = :categoryId)")
    long countDistinctPlayersByTournamentId(
            @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId,
            @org.springframework.data.repository.query.Param("categoryId") UUID categoryId,
            @org.springframework.data.repository.query.Param("isCategoryIdNull") boolean isCategoryIdNull);

    @org.springframework.data.jpa.repository.Query("SELECT l.player.id, COUNT(l) FROM MatchLineup l WHERE l.team.id = :teamId AND l.match.deleted = false AND l.match.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " AND (l.match.resultType IS NULL OR l.match.resultType NOT IN " + PlayerStatsCalculator.UNPLAYED_RESULT_TYPES_JPQL + ") AND (l.role = com.athleticaos.backend.enums.LineupRole.STARTER OR l.role = com.athleticaos.backend.enums.LineupRole.BENCH) GROUP BY l.player.id")
    List<Object[]> countAppearancesByTeamId(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId);

    @org.springframework.data.jpa.repository.Query("SELECT l.player.id, COUNT(l) FROM MatchLineup l WHERE l.team.id = :teamId AND l.match.tournament.id = :tournamentId AND l.match.deleted = false AND l.match.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " AND (l.match.resultType IS NULL OR l.match.resultType NOT IN " + PlayerStatsCalculator.UNPLAYED_RESULT_TYPES_JPQL + ") AND (l.role = com.athleticaos.backend.enums.LineupRole.STARTER OR l.role = com.athleticaos.backend.enums.LineupRole.BENCH) GROUP BY l.player.id")
    List<Object[]> countAppearancesByTeamIdAndTournamentId(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId, @org.springframework.data.repository.query.Param("tournamentId") java.util.UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT l.player.id, COUNT(l) FROM MatchLineup l JOIN l.match m JOIN m.tournament t WHERE l.team.id = :teamId AND m.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " AND m.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " AND (m.resultType IS NULL OR m.resultType NOT IN " + PlayerStatsCalculator.UNPLAYED_RESULT_TYPES_JPQL + ") AND (l.role = com.athleticaos.backend.enums.LineupRole.STARTER OR l.role = com.athleticaos.backend.enums.LineupRole.BENCH) GROUP BY l.player.id")
    List<Object[]> countPublicAppearancesByTeamId(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId);

    @org.springframework.data.jpa.repository.Query("SELECT l.player.id, COUNT(l) FROM MatchLineup l JOIN l.match m JOIN m.tournament t WHERE l.team.id = :teamId AND t.id = :tournamentId AND m.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " AND m.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " AND (m.resultType IS NULL OR m.resultType NOT IN " + PlayerStatsCalculator.UNPLAYED_RESULT_TYPES_JPQL + ") AND (l.role = com.athleticaos.backend.enums.LineupRole.STARTER OR l.role = com.athleticaos.backend.enums.LineupRole.BENCH) GROUP BY l.player.id")
    List<Object[]> countPublicAppearancesByTeamIdAndTournamentId(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId, @org.springframework.data.repository.query.Param("tournamentId") java.util.UUID tournamentId);

    @org.springframework.data.jpa.repository.Query(
            "SELECT l FROM MatchLineup l " +
            "JOIN FETCH l.match m " +
            "JOIN FETCH m.tournament t " +
            "LEFT JOIN FETCH l.team team " +
            "LEFT JOIN FETCH team.organisation " +
            "WHERE l.player.id = :playerId " +
            "AND m.deleted = false " +
            "AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " " +
            "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE)")
    List<MatchLineup> findPublicByPlayerId(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

    // -------------------------------------------------------------------------
    // Player Match History (Public & Admin) queries
    // -------------------------------------------------------------------------

    @org.springframework.data.jpa.repository.Query(
            value = "SELECT l FROM MatchLineup l " +
                    "JOIN FETCH l.match m " +
                    "JOIN FETCH m.tournament t " +
                    "LEFT JOIN FETCH l.team lt " +
                    "LEFT JOIN FETCH lt.organisation lto " +
                    "LEFT JOIN FETCH m.homeTeam ht " +
                    "LEFT JOIN FETCH ht.organisation hto " +
                    "LEFT JOIN FETCH m.awayTeam at " +
                    "LEFT JOIN FETCH at.organisation ato " +
                    "LEFT JOIN FETCH m.winnerTeam wt " +
                    "LEFT JOIN FETCH m.stage s " +
                    "LEFT JOIN FETCH s.category sc " +
                    "LEFT JOIN FETCH m.category c " +
                    "LEFT JOIN FETCH m.tournamentVenue tv " +
                    "WHERE l.player.id = :playerId " +
                    "AND m.deleted = false " +
                    "AND m.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " " +
                    "AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " " +
                    "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE) " +
                    "AND (:tournamentId IS NULL OR t.id = :tournamentId) " +
                    "ORDER BY m.matchDate DESC NULLS LAST, m.kickOffTime DESC NULLS LAST, m.id DESC",
            countQuery = "SELECT COUNT(l) FROM MatchLineup l JOIN l.match m JOIN m.tournament t " +
                    "WHERE l.player.id = :playerId " +
                    "AND m.deleted = false " +
                    "AND m.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " " +
                    "AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " " +
                    "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE) " +
                    "AND (:tournamentId IS NULL OR t.id = :tournamentId)"
    )
    org.springframework.data.domain.Page<MatchLineup> findPlayerMatchHistoryPublic(
            @org.springframework.data.repository.query.Param("playerId") UUID playerId,
            @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId,
            org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query(
            value = "SELECT l FROM MatchLineup l " +
                    "JOIN FETCH l.match m " +
                    "JOIN FETCH m.tournament t " +
                    "LEFT JOIN FETCH l.team lt " +
                    "LEFT JOIN FETCH lt.organisation lto " +
                    "LEFT JOIN FETCH m.homeTeam ht " +
                    "LEFT JOIN FETCH ht.organisation hto " +
                    "LEFT JOIN FETCH m.awayTeam at " +
                    "LEFT JOIN FETCH at.organisation ato " +
                    "LEFT JOIN FETCH m.winnerTeam wt " +
                    "LEFT JOIN FETCH m.stage s " +
                    "LEFT JOIN FETCH s.category sc " +
                    "LEFT JOIN FETCH m.category c " +
                    "LEFT JOIN FETCH m.tournamentVenue tv " +
                    "WHERE l.player.id = :playerId " +
                    "AND m.deleted = false " +
                    "AND (t.deleted IS NULL OR t.deleted = false) " +
                    "AND (t.isPublished = true OR :includeAllDrafts = true OR (:hasDraftTournamentIds = true AND t.id IN :draftTournamentIds)) " +
                    "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE) " +
                    "AND (:tournamentId IS NULL OR t.id = :tournamentId) " +
                    "ORDER BY m.matchDate DESC NULLS LAST, m.kickOffTime DESC NULLS LAST, m.id DESC",
            countQuery = "SELECT COUNT(l) FROM MatchLineup l JOIN l.match m JOIN m.tournament t " +
                    "WHERE l.player.id = :playerId " +
                    "AND m.deleted = false " +
                    "AND (t.deleted IS NULL OR t.deleted = false) " +
                    "AND (t.isPublished = true OR :includeAllDrafts = true OR (:hasDraftTournamentIds = true AND t.id IN :draftTournamentIds)) " +
                    "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE) " +
                    "AND (:tournamentId IS NULL OR t.id = :tournamentId)"
    )
    org.springframework.data.domain.Page<MatchLineup> findPlayerMatchHistoryAdmin(
            @org.springframework.data.repository.query.Param("playerId") UUID playerId,
            @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId,
            @org.springframework.data.repository.query.Param("includeAllDrafts") boolean includeAllDrafts,
            @org.springframework.data.repository.query.Param("hasDraftTournamentIds") boolean hasDraftTournamentIds,
            @org.springframework.data.repository.query.Param("draftTournamentIds") java.util.Collection<UUID> draftTournamentIds,
            org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query(
            "SELECT new com.athleticaos.backend.dtos.stats.PlayerCareerLineupRow(" +
            "  m.id, t.id, t.name, t.slug, t.isPublished, COALESCE(sc.id, c.id), l.role, l.isStarter, m.matchDate, m.status, m.resultType" +
            ") FROM MatchLineup l " +
            "JOIN l.match m " +
            "JOIN m.tournament t " +
            "LEFT JOIN m.stage s " +
            "LEFT JOIN s.category sc " +
            "LEFT JOIN m.category c " +
            "WHERE l.player.id = :playerId " +
            "AND m.deleted = false " +
            "AND m.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " " +
            "AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " " +
            "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE)")
    List<com.athleticaos.backend.dtos.stats.PlayerCareerLineupRow> findCareerLineupsPublic(
            @org.springframework.data.repository.query.Param("playerId") UUID playerId);

    @org.springframework.data.jpa.repository.Query(
            "SELECT new com.athleticaos.backend.dtos.stats.PlayerCareerLineupRow(" +
            "  m.id, t.id, t.name, t.slug, t.isPublished, COALESCE(sc.id, c.id), l.role, l.isStarter, m.matchDate, m.status, m.resultType" +
            ") FROM MatchLineup l " +
            "JOIN l.match m " +
            "JOIN m.tournament t " +
            "LEFT JOIN m.stage s " +
            "LEFT JOIN s.category sc " +
            "LEFT JOIN m.category c " +
            "WHERE l.player.id = :playerId " +
            "AND m.deleted = false " +
            "AND (t.deleted IS NULL OR t.deleted = false) " +
            "AND (t.isPublished = true OR :includeAllDrafts = true OR (:hasDraftTournamentIds = true AND t.id IN :draftTournamentIds)) " +
            "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE)")
    List<com.athleticaos.backend.dtos.stats.PlayerCareerLineupRow> findCareerLineupsAdmin(
            @org.springframework.data.repository.query.Param("playerId") UUID playerId,
            @org.springframework.data.repository.query.Param("includeAllDrafts") boolean includeAllDrafts,
            @org.springframework.data.repository.query.Param("hasDraftTournamentIds") boolean hasDraftTournamentIds,
            @org.springframework.data.repository.query.Param("draftTournamentIds") java.util.Collection<UUID> draftTournamentIds);
}
