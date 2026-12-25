package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.TournamentFormatConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TournamentFormatConfigRepository extends JpaRepository<TournamentFormatConfig, UUID> {
    Optional<TournamentFormatConfig> findByTournamentId(UUID tournamentId);

    Optional<TournamentFormatConfig> findByTournamentIdAndCategoryId(UUID tournamentId, UUID categoryId);

    Optional<TournamentFormatConfig> findByTournamentIdAndCategoryIsNull(UUID tournamentId);

    List<TournamentFormatConfig> findByTournamentIdIn(Collection<UUID> tournamentIds);
}
