package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.services.stats.PlayerStatsCalculator;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface MatchEventRepository extends JpaRepository<MatchEvent, UUID> {
        @org.springframework.data.jpa.repository.Query("SELECT e FROM MatchEvent e LEFT JOIN FETCH e.team LEFT JOIN FETCH e.player p LEFT JOIN FETCH p.person LEFT JOIN FETCH e.relatedPlayer rp LEFT JOIN FETCH rp.person WHERE e.match.id = :matchId")
        List<MatchEvent> findByMatchId(@org.springframework.data.repository.query.Param("matchId") UUID matchId);

        @org.springframework.data.jpa.repository.Query("SELECT e FROM MatchEvent e LEFT JOIN FETCH e.team LEFT JOIN FETCH e.player p LEFT JOIN FETCH p.person LEFT JOIN FETCH e.relatedPlayer rp LEFT JOIN FETCH rp.person WHERE e.match.id = :matchId AND e.team.id = :teamId AND e.eventType = :eventType")
        List<MatchEvent> findByMatchIdAndTeamIdAndEventType(
                @org.springframework.data.repository.query.Param("matchId") UUID matchId,
                @org.springframework.data.repository.query.Param("teamId") UUID teamId,
                @org.springframework.data.repository.query.Param("eventType") com.athleticaos.backend.enums.MatchEventType eventType);

        @org.springframework.data.jpa.repository.Query("SELECT e FROM MatchEvent e LEFT JOIN FETCH e.team LEFT JOIN FETCH e.player p LEFT JOIN FETCH p.person WHERE e.match.tournament.id = :tournamentId AND e.match.deleted = false")
        List<MatchEvent> findByMatch_Tournament_Id(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

        @org.springframework.data.jpa.repository.Query("SELECT e.match.id, e.team.id, " +
                "SUM(CASE WHEN e.eventType IN (com.athleticaos.backend.enums.MatchEventType.TRY, com.athleticaos.backend.enums.MatchEventType.PENALTY_TRY, com.athleticaos.backend.enums.MatchEventType.SUPER_TRY) THEN 1L ELSE 0L END), " +
                "COUNT(e) " +
                "FROM MatchEvent e " +
                "WHERE e.match.tournament.id = :tournamentId AND e.match.deleted = false " +
                "AND e.eventType IN (com.athleticaos.backend.enums.MatchEventType.TRY, com.athleticaos.backend.enums.MatchEventType.PENALTY_TRY, com.athleticaos.backend.enums.MatchEventType.SUPER_TRY, com.athleticaos.backend.enums.MatchEventType.CONVERSION, com.athleticaos.backend.enums.MatchEventType.PENALTY, com.athleticaos.backend.enums.MatchEventType.DROP_GOAL) " +
                "GROUP BY e.match.id, e.team.id")
        List<Object[]> findScoringEventCountsByTournamentId(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

        @org.springframework.data.jpa.repository.Query("SELECT e FROM MatchEvent e WHERE e.player.id = :playerId AND e.match.deleted = false")
        List<MatchEvent> findByPlayer_Id(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

        @org.springframework.data.jpa.repository.Query("SELECT e FROM MatchEvent e WHERE (e.player.id = :playerId OR e.relatedPlayer.id = :playerId) AND e.match.deleted = false")
        List<MatchEvent> findByPlayerIdOrRelatedPlayerId(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

        @org.springframework.data.jpa.repository.Query("SELECT e FROM MatchEvent e WHERE e.match.id = :matchId AND e.match.deleted = false")
        List<MatchEvent> findAllByMatchIdIncludingDeleted(@org.springframework.data.repository.query.Param("matchId") UUID matchId);

        void deleteByMatch_Tournament_Id(UUID tournamentId);

        void deleteByMatchId(UUID matchId);

        void deleteByMatchIdIn(List<UUID> matchIds);

        long countByMatchIdAndPlayerIdAndEventType(UUID matchId, UUID playerId,
                        com.athleticaos.backend.enums.MatchEventType eventType);

        @org.springframework.data.jpa.repository.Query("SELECT COUNT(e) FROM MatchEvent e LEFT JOIN e.match m LEFT JOIN m.stage s LEFT JOIN s.category c WHERE m.tournament.id = :tournamentId AND m.deleted = false AND e.eventType = :eventType AND (:isCategoryIdNull = true OR c.id = :categoryId)")
        long countByTournamentIdAndEventType(
                        @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId,
                        @org.springframework.data.repository.query.Param("eventType") com.athleticaos.backend.enums.MatchEventType eventType,
                        @org.springframework.data.repository.query.Param("categoryId") UUID categoryId,
                        @org.springframework.data.repository.query.Param("isCategoryIdNull") boolean isCategoryIdNull);

        @org.springframework.data.jpa.repository.Query("SELECT COUNT(e) FROM MatchEvent e LEFT JOIN e.match m LEFT JOIN m.stage s LEFT JOIN s.category c WHERE m.tournament.id = :tournamentId AND m.deleted = false AND e.eventType = com.athleticaos.backend.enums.MatchEventType.RED_CARD AND LOWER(COALESCE(e.notes, '')) LIKE '%automatic red card%' AND (:isCategoryIdNull = true OR c.id = :categoryId)")
        long countDoubleYellowRedCardsByTournamentId(
                        @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId,
                        @org.springframework.data.repository.query.Param("categoryId") UUID categoryId,
                        @org.springframework.data.repository.query.Param("isCategoryIdNull") boolean isCategoryIdNull);

        @org.springframework.data.jpa.repository.Query("SELECT COALESCE(SUM(CASE WHEN e.eventType = com.athleticaos.backend.enums.MatchEventType.TRY THEN 5 WHEN e.eventType = com.athleticaos.backend.enums.MatchEventType.SUPER_TRY THEN 7 WHEN e.eventType = com.athleticaos.backend.enums.MatchEventType.PENALTY_TRY THEN 7 WHEN e.eventType = com.athleticaos.backend.enums.MatchEventType.CONVERSION THEN 2 WHEN e.eventType = com.athleticaos.backend.enums.MatchEventType.PENALTY THEN 3 WHEN e.eventType = com.athleticaos.backend.enums.MatchEventType.DROP_GOAL THEN 3 ELSE 0 END), 0) FROM MatchEvent e LEFT JOIN e.match m LEFT JOIN m.stage s LEFT JOIN s.category c WHERE m.tournament.id = :tournamentId AND m.deleted = false AND (:isCategoryIdNull = true OR c.id = :categoryId)")
        long sumPointsByTournamentId(
                        @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId,
                        @org.springframework.data.repository.query.Param("categoryId") UUID categoryId,
                        @org.springframework.data.repository.query.Param("isCategoryIdNull") boolean isCategoryIdNull);

        @org.springframework.data.jpa.repository.Query("SELECT e.player.id, e.eventType, COUNT(e) FROM MatchEvent e WHERE e.team.id = :teamId AND e.player IS NOT NULL AND e.match.deleted = false GROUP BY e.player.id, e.eventType")
        List<Object[]> countEventsByTeamIdAndEventType(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId);

        @org.springframework.data.jpa.repository.Query("SELECT e.player.id, e.eventType, COUNT(e) FROM MatchEvent e WHERE e.team.id = :teamId AND e.match.tournament.id = :tournamentId AND e.player IS NOT NULL AND e.match.deleted = false GROUP BY e.player.id, e.eventType")
        List<Object[]> countEventsByTeamIdAndEventTypeAndTournamentId(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId, @org.springframework.data.repository.query.Param("tournamentId") java.util.UUID tournamentId);

        @org.springframework.data.jpa.repository.Query("SELECT e.eventType, COUNT(e) FROM MatchEvent e WHERE e.team.id = :teamId AND e.match.deleted = false GROUP BY e.eventType")
        List<Object[]> countEventsByTeamIdGroupByEventType(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId);

        @org.springframework.data.jpa.repository.Query("SELECT e.eventType, COUNT(e) FROM MatchEvent e WHERE e.team.id = :teamId AND e.match.tournament.id = :tournamentId AND e.match.deleted = false GROUP BY e.eventType")
        List<Object[]> countEventsByTeamIdAndTournamentIdGroupByEventType(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId, @org.springframework.data.repository.query.Param("tournamentId") java.util.UUID tournamentId);

        @org.springframework.data.jpa.repository.Query("SELECT e.player.id, e.eventType, COUNT(e) FROM MatchEvent e JOIN e.match m JOIN m.tournament t WHERE e.team.id = :teamId AND e.player IS NOT NULL AND m.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " GROUP BY e.player.id, e.eventType")
        List<Object[]> countPublicEventsByTeamIdAndEventType(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId);

        @org.springframework.data.jpa.repository.Query("SELECT e.player.id, e.eventType, COUNT(e) FROM MatchEvent e JOIN e.match m JOIN m.tournament t WHERE e.team.id = :teamId AND t.id = :tournamentId AND e.player IS NOT NULL AND m.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " GROUP BY e.player.id, e.eventType")
        List<Object[]> countPublicEventsByTeamIdAndEventTypeAndTournamentId(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId, @org.springframework.data.repository.query.Param("tournamentId") java.util.UUID tournamentId);

        @org.springframework.data.jpa.repository.Query("SELECT e.eventType, COUNT(e) FROM MatchEvent e JOIN e.match m JOIN m.tournament t WHERE e.team.id = :teamId AND m.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " GROUP BY e.eventType")
        List<Object[]> countPublicEventsByTeamIdGroupByEventType(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId);

        @org.springframework.data.jpa.repository.Query("SELECT e.eventType, COUNT(e) FROM MatchEvent e JOIN e.match m JOIN m.tournament t WHERE e.team.id = :teamId AND t.id = :tournamentId AND m.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " GROUP BY e.eventType")
        List<Object[]> countPublicEventsByTeamIdAndTournamentIdGroupByEventType(@org.springframework.data.repository.query.Param("teamId") java.util.UUID teamId, @org.springframework.data.repository.query.Param("tournamentId") java.util.UUID tournamentId);

        @org.springframework.data.jpa.repository.Query(
                "SELECT e FROM MatchEvent e " +
                "JOIN e.match m " +
                "JOIN m.tournament t " +
                "WHERE e.player.id = :playerId " +
                "AND m.deleted = false " +
                "AND m.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " " +
                "AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " " +
                "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE)")
        List<MatchEvent> findPublicByPlayerId(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

        @org.springframework.data.jpa.repository.Query(
                "SELECT new com.athleticaos.backend.dtos.stats.PlayerMatchEventRow(" +
                "  e.match.id, e.eventType, p.id, rp.id, e.minute" +
                ") FROM MatchEvent e " +
                "LEFT JOIN e.player p " +
                "LEFT JOIN e.relatedPlayer rp " +
                "WHERE e.match.id IN :matchIds " +
                "AND (p.id = :playerId OR (e.eventType = com.athleticaos.backend.enums.MatchEventType.SUBSTITUTION AND rp.id = :playerId))")
        List<com.athleticaos.backend.dtos.stats.PlayerMatchEventRow> findPlayerEventRowsByMatchIdIn(
                @org.springframework.data.repository.query.Param("playerId") UUID playerId,
                @org.springframework.data.repository.query.Param("matchIds") java.util.Collection<UUID> matchIds);

        @org.springframework.data.jpa.repository.Query(
                "SELECT new com.athleticaos.backend.dtos.stats.PlayerCareerEventRow(" +
                "  t.id, t.name, t.slug, t.isPublished, m.matchDate, e.eventType" +
                ") FROM MatchEvent e " +
                "JOIN e.match m " +
                "JOIN m.tournament t " +
                "WHERE e.player.id = :playerId " +
                "AND m.deleted = false " +
                "AND m.status IN " + PlayerStatsCalculator.STARTED_STATUSES_JPQL + " " +
                "AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " " +
                "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE)")
        List<com.athleticaos.backend.dtos.stats.PlayerCareerEventRow> findCareerEventsPublic(
                @org.springframework.data.repository.query.Param("playerId") UUID playerId);

        @org.springframework.data.jpa.repository.Query(
                "SELECT new com.athleticaos.backend.dtos.stats.PlayerCareerEventRow(" +
                "  t.id, t.name, t.slug, t.isPublished, m.matchDate, e.eventType" +
                ") FROM MatchEvent e " +
                "JOIN e.match m " +
                "JOIN m.tournament t " +
                "WHERE e.player.id = :playerId " +
                "AND m.deleted = false " +
                "AND (t.deleted IS NULL OR t.deleted = false) " +
                "AND (t.isPublished = true OR :includeAllDrafts = true OR (:hasDraftTournamentIds = true AND t.id IN :draftTournamentIds)) " +
                "AND (m.resultType IS NULL OR m.resultType <> com.athleticaos.backend.enums.MatchResultType.BYE)")
        List<com.athleticaos.backend.dtos.stats.PlayerCareerEventRow> findCareerEventsAdmin(
                @org.springframework.data.repository.query.Param("playerId") UUID playerId,
                @org.springframework.data.repository.query.Param("includeAllDrafts") boolean includeAllDrafts,
                @org.springframework.data.repository.query.Param("hasDraftTournamentIds") boolean hasDraftTournamentIds,
                @org.springframework.data.repository.query.Param("draftTournamentIds") java.util.Collection<UUID> draftTournamentIds);
}
