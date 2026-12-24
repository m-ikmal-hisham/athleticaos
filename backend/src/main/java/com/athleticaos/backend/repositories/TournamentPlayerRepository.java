package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.TournamentPlayer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TournamentPlayerRepository extends JpaRepository<TournamentPlayer, UUID> {

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp WHERE tp.tournament.id = :tournamentId AND tp.team.id = :teamId AND tp.player.deleted = false")
    List<TournamentPlayer> findByTournamentIdAndTeamId(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId, @org.springframework.data.repository.query.Param("teamId") UUID teamId);

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp WHERE tp.tournament.id = :tournamentId AND tp.team.id = :teamId AND tp.player.id = :playerId AND tp.player.deleted = false")
    Optional<TournamentPlayer> findByTournamentIdAndTeamIdAndPlayerId(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId, @org.springframework.data.repository.query.Param("teamId") UUID teamId, @org.springframework.data.repository.query.Param("playerId") UUID playerId);

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp WHERE tp.tournament.id = :tournamentId AND tp.player.deleted = false")
    List<TournamentPlayer> findByTournamentId(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp WHERE tp.tournament.id = :tournamentId AND tp.isActive = true AND tp.player.deleted = false")
    List<TournamentPlayer> findByTournamentIdAndIsActiveTrue(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp JOIN FETCH tp.player p JOIN FETCH p.person WHERE tp.tournament.id = :tournamentId AND tp.isActive = true AND p.deleted = false")
    List<TournamentPlayer> findByTournamentIdAndIsActiveTrueWithPlayerAndPerson(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp JOIN FETCH tp.tournament t JOIN FETCH tp.player p JOIN FETCH p.person WHERE t.id = :tournamentId AND tp.isActive = true AND p.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T)
    List<TournamentPlayer> findPublicByTournamentIdAndIsActiveTrueWithPlayerAndPerson(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp WHERE tp.tournament.id = :tournamentId AND tp.team.id = :teamId AND tp.isActive = true AND tp.player.deleted = false")
    List<TournamentPlayer> findByTournamentIdAndTeamIdAndIsActiveTrue(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId, @org.springframework.data.repository.query.Param("teamId") UUID teamId);

    List<TournamentPlayer> findByPlayerId(UUID playerId);

    @org.springframework.data.jpa.repository.Query("SELECT tp FROM TournamentPlayer tp LEFT JOIN FETCH tp.tournament LEFT JOIN FETCH tp.team t LEFT JOIN FETCH t.organisation WHERE tp.player.id = :playerId AND tp.isActive = true AND tp.player.deleted = false")
    List<TournamentPlayer> findByPlayerIdAndIsActiveTrue(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

    @org.springframework.data.jpa.repository.Query("SELECT CASE WHEN COUNT(tp) > 0 THEN TRUE ELSE FALSE END FROM TournamentPlayer tp WHERE tp.player.person.id = :personId AND tp.player.deleted = false")
    boolean existsByPlayerPersonId(@org.springframework.data.repository.query.Param("personId") UUID personId);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT t FROM TournamentPlayer tp JOIN tp.tournament t WHERE tp.player.id = :playerId AND tp.isActive = true AND tp.player.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T)
    List<com.athleticaos.backend.entities.Tournament> findActiveTournamentsByPlayerId(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

    @org.springframework.data.jpa.repository.Query("SELECT tp.player.id, COUNT(DISTINCT t.id) FROM TournamentPlayer tp JOIN tp.tournament t WHERE tp.player.id IN :playerIds AND tp.isActive = true AND tp.player.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T + " GROUP BY tp.player.id")
    List<Object[]> countActiveTournamentsGroupedByPlayerIds(@org.springframework.data.repository.query.Param("playerIds") java.util.Collection<UUID> playerIds);
}
