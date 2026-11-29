package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentCategory;
import com.athleticaos.backend.entities.TournamentStage;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentStageType;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.repositories.TournamentStageRepository;
import com.athleticaos.backend.services.ProgressionService;
import com.athleticaos.backend.utils.MatchCodeUtils;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProgressionServiceImpl implements ProgressionService {

    private final MatchRepository matchRepository;
    private final TournamentRepository tournamentRepository;
    private final TournamentStageRepository stageRepository;
    private final com.athleticaos.backend.repositories.TournamentVenueRepository venueRepository;

    @Override
    @Transactional
    @SuppressWarnings("null")
    public void processMatchCompletion(UUID matchId) {
        log.info("Processing match completion for match: {}", matchId);

        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new EntityNotFoundException("Match not found"));

        if (!canProgress(matchId)) {
            log.warn("Match {} cannot progress - not completed or no winner determined", matchId);
            return;
        }

        TournamentStage currentStage = match.getStage();
        if (currentStage == null) {
            log.warn("Match {} has no stage assigned, cannot progress", matchId);
            return;
        }

        // A group match normally has nowhere to send anyone, but one wired straight into a
        // bracket does. This is the third place the knockout-stage check appeared; the other
        // two are canProgress() and progressTournament(), and all three had to agree or the
        // winner silently stopped here after passing the earlier gates.
        boolean hasExplicitLink = match.getNextMatchIdForWinner() != null
                || match.getNextMatchIdForLoser() != null;
        if (!com.athleticaos.backend.rules.MatchStageRules.isKnockoutMatch(match) && !hasExplicitLink) {
            log.debug("Match {} is not a knockout match and has no onward link, no progression needed", matchId);
            return;
        }

        // Determine winner
        Team winner = determineWinner(match);
        if (winner == null) {
            log.warn("Could not determine winner for match {}", matchId);
            return;
        }

        // Check for explicit progression (new model)
        if (hasExplicitLink) {
            tournamentRepository.findByIdForUpdate(match.getTournament().getId());
            if (match.getNextMatchIdForWinner() != null) {
                progressWinnerExplicitly(match, winner);
            }

            // Handle loser explicit progression if configured
            Team loser = determineLoser(match);
            if (loser != null && match.getNextMatchIdForLoser() != null) {
                progressLoserExplicitly(match, loser);
            }
            return;
        }

        // Category brackets require explicit feeders; stage order is not a bracket path.
        if (effectiveCategoryId(match) != null) {
            log.warn("Progression skipped without explicit category link: matchId={}", matchId);
            return;
        }
        // Only unambiguous uncategorised legacy rounds may infer progression.
        if (match.getTournament() != null && match.getTournament().getId() != null) {
            tournamentRepository.findByIdForUpdate(match.getTournament().getId());
        }
        TournamentStage nextStage = findNextStage(currentStage);
        if (nextStage == null) {
            log.info("Match {} is in final stage, no further progression", matchId);
            return;
        }

        // Progress winner to next stage
        progressWinnerToNextStage(match, winner, nextStage);

        // Route loser to placement stage if tournament has placement stages enabled
        Team loser = determineLoser(match);
        if (loser != null && Boolean.TRUE.equals(match.getTournament().getHasPlacementStages())) {
            routeLoserToPlacementStage(match, loser, currentStage);
        }
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public int progressTournament(UUID tournamentId) {
        log.info("Processing tournament progression for tournament: {}", tournamentId);

        // Verify tournament exists and lock it before any stage reads or implicit match creation
        tournamentRepository.findByIdForUpdate(tournamentId)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        List<TournamentStage> stages = stageRepository.findByTournamentIdOrderByDisplayOrderAsc(tournamentId);
        int progressedCount = 0;

        for (TournamentStage stage : stages) {
            List<Match> stageMatches = matchRepository.findByStageId(stage.getId());

            // A knockout stage waits until every match in it is done, so the implicit
            // stage-order progression has a complete picture to work from. Other stages are
            // still scanned, because a pool match can carry an explicit link into a bracket and
            // that winner should advance as soon as its own match is decided.
            boolean waitForStage = Boolean.TRUE.equals(stage.getIsKnockoutStage());
            if (waitForStage && !isStageComplete(stage.getId())) {
                log.debug("Stage {} is not complete yet, skipping progression", stage.getName());
                continue;
            }

            for (Match match : stageMatches) {
                if (!waitForStage && match.getNextMatchIdForWinner() == null
                        && match.getNextMatchIdForLoser() == null) {
                    continue; // Group match with nowhere to send anyone.
                }
                if (canProgress(match.getId())) {
                    processMatchCompletion(match.getId());
                    progressedCount++;
                }
            }
        }

        log.info("Progressed {} matches in tournament {}", progressedCount, tournamentId);
        return progressedCount;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isStageComplete(UUID stageId) {
        List<Match> matches = matchRepository.findByStageId(stageId);

        if (matches.isEmpty()) {
            return false;
        }

        return matches.stream()
                .allMatch(match -> match.getStatus() == MatchStatus.COMPLETED);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canProgress(UUID matchId) {
        if (matchId == null)
            return false;
        Match match = matchRepository.findById(java.util.Objects.requireNonNull(matchId))
                .orElseThrow(() -> new EntityNotFoundException("Match not found"));

        // Match must be completed
        if (match.getStatus() != MatchStatus.COMPLETED || "JOINT_WINNERS".equals(match.getDecidedBy())) {
            return false;
        }

        // Byes and walkovers are decided without scores, so they only need an explicit winner.
        if (hasExplicitResult(match)) {
            if (match.getWinnerTeam() == null) {
                return false;
            }
        } else {
            // Must have scores
            if (match.getHomeScore() == null || match.getAwayScore() == null) {
                return false;
            }

            // Cannot be a draw unless decided by tie-break
            if (match.getHomeScore().equals(match.getAwayScore())) {
                if (match.getWinnerTeam() == null && match.getDecidedBy() == null) {
                    return false;
                }
            }
        }

        // An explicit "winner goes to match X" link is a deliberate instruction and is honoured
        // wherever it appears. Requiring a knockout stage here stranded pool matches that feed a
        // bracket directly: their winner could never advance, and re-running progression reported
        // nothing to do. The stage check still applies to the implicit fallback below, which
        // infers the next match from stage order and is only meaningful inside a bracket.
        if (match.getNextMatchIdForWinner() != null || match.getNextMatchIdForLoser() != null) {
            return true;
        }

        if (!com.athleticaos.backend.rules.MatchStageRules.isKnockoutMatch(match)) {
            return false;
        }

        return true;
    }

    /**
     * Byes and walkovers carry no scores, so their winner is read from the explicit
     * {@code winnerTeam} rather than derived.
     */
    private boolean hasExplicitResult(Match match) {
        return match.getResultType() == MatchResultType.BYE
                || match.getResultType() == MatchResultType.WALKOVER;
    }

    private Team determineWinner(Match match) {
        if ("JOINT_WINNERS".equals(match.getDecidedBy())) return null;
        if (hasExplicitResult(match)) {
            return match.getWinnerTeam();
        }

        if (match.getWinnerTeam() != null) {
            return match.getWinnerTeam();
        }

        if (match.getHomeScore() == null || match.getAwayScore() == null) {
            return null;
        }

        if (match.getHomeScore() > match.getAwayScore()) {
            return match.getHomeTeam();
        } else if (match.getAwayScore() > match.getHomeScore()) {
            return match.getAwayTeam();
        }

        return null; // Draw
    }

    private Team determineLoser(Match match) {
        if ("JOINT_WINNERS".equals(match.getDecidedBy())) return null;
        if (hasExplicitResult(match)) {
            Team winner = match.getWinnerTeam();
            if (winner == null) {
                return null;
            }
            // A bye has no opponent, so it produces no loser to route onwards.
            Team home = match.getHomeTeam();
            Team away = match.getAwayTeam();
            if (home != null && away != null) {
                return winner.getId().equals(home.getId()) ? away : home;
            }
            return null;
        }

        if (match.getWinnerTeam() != null) {
            Team winner = match.getWinnerTeam();
            Team home = match.getHomeTeam();
            Team away = match.getAwayTeam();
            if (home != null && away != null) {
                return winner.getId().equals(home.getId()) ? away : home;
            }
            return null;
        }

        if (match.getHomeScore() == null || match.getAwayScore() == null) {
            return null;
        }

        if (match.getHomeScore() < match.getAwayScore()) {
            return match.getHomeTeam();
        } else if (match.getAwayScore() < match.getHomeScore()) {
            return match.getAwayTeam();
        }

        return null; // Draw
    }

    @Transactional
    protected void routeLoserToPlacementStage(Match completedMatch, Team loser, TournamentStage currentStage) {
        log.info("Routing loser {} from stage {} to placement stage",
                loser.getName(), currentStage.getName());

        // Determine which placement stage based on current stage type
        TournamentStageType placementStageType = determinePlacementStageType(currentStage.getStageType());
        if (placementStageType == null) {
            log.debug("No placement stage defined for losers of {}", currentStage.getStageType());
            return;
        }

        // Find placement stage
        TournamentStage placementStage = findPlacementStage(currentStage, placementStageType);
        if (placementStage == null) {
            log.warn("Placement stage {} not found for tournament", placementStageType);
            return;
        }

        // Find or create match in placement stage
        List<Match> placementMatches = matchRepository.findByStageId(placementStage.getId());
        Match targetMatch = findOrCreatePlacementMatch(completedMatch, placementStage, placementMatches, loser);

        // Assign loser to match
        if (validTarget(completedMatch, targetMatch)) assignLoserToMatch(targetMatch, loser, completedMatch);
    }

    private TournamentStageType determinePlacementStageType(TournamentStageType currentStageType) {
        return switch (currentStageType) {
            case QUARTER_FINAL -> TournamentStageType.BOWL; // QF losers go to Bowl
            case SEMI_FINAL -> TournamentStageType.PLATE; // SF losers go to Plate (or 3rd place)
            default -> null; // No placement for other stages
        };
    }

    private TournamentStage findPlacementStage(TournamentStage currentStage, TournamentStageType stageType) {
        List<TournamentStage> allStages = stageRepository.findByTournamentIdOrderByDisplayOrderAsc(currentStage.getTournament().getId());

        List<TournamentStage> candidates = allStages.stream()
                .filter(stage -> stage.getStageType() == stageType && sameCategory(currentStage, stage))
                .filter(stage -> stage.getDisplayOrder() != null && currentStage.getDisplayOrder() != null
                        && stage.getDisplayOrder() > currentStage.getDisplayOrder()).toList();
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    @SuppressWarnings("null")
    private Match findOrCreatePlacementMatch(Match completedMatch, TournamentStage placementStage,
            List<Match> existingMatches, Team loser) {

        // Find first match with empty slot
        for (Match match : existingMatches) {
            if (match.getHomeTeam() == null || match.getAwayTeam() == null) {
                return match;
            }
        }

        // Create new placement match if needed
        Tournament tournament = completedMatch.getTournament();
        TournamentVenue defaultVenue = venueRepository
                .findFirstByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournament.getId())
                .orElse(null);
        UUID defaultVenueId = defaultVenue != null ? defaultVenue.getId() : null;
        // No declared venue means the match is Venue TBC. Never fall back to tournaments.venue:
        // that is free text, has no tournament_venues row, and would reappear in venue lists
        // as an unregistered venue — the exact problem the registry removes.
        String defaultVenueName = defaultVenue != null ? defaultVenue.getName() : null;

        Match newMatch = Match.builder()
                .tournament(tournament)
                .stage(placementStage)
                .matchDate(tournament.getEndDate().minusDays(1))
                .kickOffTime(LocalTime.of(12, 0))
                .tournamentVenue(defaultVenue)
                .venue(defaultVenueName)
                .status(MatchStatus.SCHEDULED)
                .phase(placementStage.getName())
                .matchCode(String.format("%s-%s-M%d", matchCodePrefix(tournament, placementStage.getCategory()),
                        MatchCodeUtils.stageToken(placementStage.getStageType(), placementStage.getName()),
                        existingMatches.size() + 1))
                .matchNumber(matchRepository.findMaxMatchNumber(tournament.getId(), defaultVenueId) + 1)
                .build();

        return matchRepository.save(newMatch);
    }

    private void assignLoserToMatch(Match targetMatch, Team loser, Match completedMatch) {
        if (targetMatch.getHomeTeam() == null) {
            targetMatch.setHomeTeam(loser);
            log.info("Assigned loser {} as home team in placement match {}",
                    loser.getName(), targetMatch.getMatchCode());
        } else if (targetMatch.getAwayTeam() == null) {
            targetMatch.setAwayTeam(loser);
            log.info("Assigned loser {} as away team in placement match {}",
                    loser.getName(), targetMatch.getMatchCode());
        }

        matchRepository.save(targetMatch);
    }

    private TournamentStage findNextStage(TournamentStage currentStage) {
        List<TournamentStage> allStages = stageRepository.findByTournamentIdOrderByDisplayOrderAsc(
                currentStage.getTournament().getId());

        TournamentStageType nextType = currentStage.getStageType() == null ? null : switch (currentStage.getStageType()) {
            case ROUND_OF_16 -> TournamentStageType.QUARTER_FINAL;
            case QUARTER_FINAL -> TournamentStageType.SEMI_FINAL;
            case SEMI_FINAL -> TournamentStageType.FINAL;
            default -> null;
        };
        if (nextType == null || currentStage.getDisplayOrder() == null) return null;
        List<TournamentStage> candidates = allStages.stream()
                .filter(stage -> Boolean.TRUE.equals(stage.getIsKnockoutStage()))
                .filter(stage -> stage.getStageType() == nextType && sameCategory(currentStage, stage))
                .filter(stage -> stage.getDisplayOrder() != null
                        && stage.getDisplayOrder() > currentStage.getDisplayOrder()).toList();
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    private UUID effectiveCategoryId(Match match) {
        if (match.getCategory() != null) return match.getCategory().getId();
        return match.getStage() != null && match.getStage().getCategory() != null
                ? match.getStage().getCategory().getId() : null;
    }

    private boolean sameCategory(TournamentStage first, TournamentStage second) {
        return Objects.equals(first.getCategory() == null ? null : first.getCategory().getId(),
                second.getCategory() == null ? null : second.getCategory().getId());
    }

    private boolean consistentCategory(Match match) {
        return match.getCategory() == null || match.getStage() == null || match.getStage().getCategory() == null
                || Objects.equals(match.getCategory().getId(), match.getStage().getCategory().getId());
    }

    private boolean validTarget(Match source, Match target) {
        boolean valid = !target.isDeleted() && !Objects.equals(source.getId(), target.getId())
                && source.getTournament() != null && target.getTournament() != null
                && Objects.equals(source.getTournament().getId(), target.getTournament().getId())
                && Objects.equals(effectiveCategoryId(source), effectiveCategoryId(target))
                && consistentCategory(source) && consistentCategory(target)
                && target.getStatus() == MatchStatus.SCHEDULED;
        if (!valid) log.warn("Progression target rejected: sourceId={}, targetId={}", source.getId(), target.getId());
        return valid;
    }

    private List<Match> orderedMatches(UUID stageId) {
        return matchRepository.findByStageId(stageId).stream().filter(match -> !match.isDeleted())
                .sorted(Comparator.comparing(Match::getMatchCode, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Match::getId)).toList();
    }

    @Transactional
    protected void progressWinnerToNextStage(Match completedMatch, Team winner, TournamentStage nextStage) {
        log.info("Progressing winner {} from stage {} to stage {}",
                winner.getName(), completedMatch.getStage().getName(), nextStage.getName());

        // Find or create match in next stage for this winner
        List<Match> nextStageMatches = orderedMatches(nextStage.getId());

        // Determine which position in the next stage this winner should occupy
        Match targetMatch = findOrCreateNextStageMatch(completedMatch, nextStage, nextStageMatches);

        // Assign winner to appropriate position in next match
        if (validTarget(completedMatch, targetMatch)) assignWinnerToMatch(targetMatch, winner, completedMatch);
    }

    @SuppressWarnings("null")
    private Match findOrCreateNextStageMatch(Match completedMatch, TournamentStage nextStage,
            List<Match> existingMatches) {
        // Calculate which match in the next stage this winner should go to
        // For a standard knockout bracket: QF1 & QF2 winners → SF1, QF3 & QF4 winners →
        // SF2

        List<Match> currentStageMatches = orderedMatches(completedMatch.getStage().getId());
        int matchIndex = currentStageMatches.indexOf(completedMatch);
        int nextStageMatchIndex = matchIndex / 2; // Two matches feed into one

        // Find existing match at this index or create new one
        if (nextStageMatchIndex < existingMatches.size()) {
            return existingMatches.get(nextStageMatchIndex);
        }

        // Create new match in next stage
        Tournament tournament = completedMatch.getTournament();
        TournamentVenue defaultVenue = venueRepository
                .findFirstByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournament.getId())
                .orElse(null);
        UUID defaultVenueId = defaultVenue != null ? defaultVenue.getId() : null;
        // No declared venue means the match is Venue TBC. Never fall back to tournaments.venue:
        // that is free text, has no tournament_venues row, and would reappear in venue lists
        // as an unregistered venue — the exact problem the registry removes.
        String defaultVenueName = defaultVenue != null ? defaultVenue.getName() : null;

        Match newMatch = Match.builder()
                .tournament(tournament)
                .stage(nextStage)
                .matchDate(tournament.getStartDate().plusDays(1)) // Next day
                .kickOffTime(LocalTime.of(15, 0))
                .tournamentVenue(defaultVenue)
                .venue(defaultVenueName)
                .status(MatchStatus.SCHEDULED)
                .phase(nextStage.getName())
                .matchCode(String.format("%s-%s-M%d", matchCodePrefix(tournament, nextStage.getCategory()),
                        MatchCodeUtils.stageToken(nextStage.getStageType(), nextStage.getName()),
                        nextStageMatchIndex + 1))
                .matchNumber(matchRepository.findMaxMatchNumber(tournament.getId(), defaultVenueId) + 1)
                .build();

        return matchRepository.save(newMatch);
    }

    private void assignWinnerToMatch(Match targetMatch, Team winner, Match completedMatch) {
        // Determine if winner should be home or away based on bracket position
        List<Match> currentStageMatches = orderedMatches(completedMatch.getStage().getId());
        int matchIndex = currentStageMatches.indexOf(completedMatch);

        if (matchIndex % 2 == 0) {
            // Even index (0, 2, 4...) → home team
            if (targetMatch.getHomeTeam() == null) {
                targetMatch.setHomeTeam(winner);
                log.info("Assigned {} as home team in match {}", winner.getName(), targetMatch.getMatchCode());
            }
        } else {
            // Odd index (1, 3, 5...) → away team
            if (targetMatch.getAwayTeam() == null) {
                targetMatch.setAwayTeam(winner);
                log.info("Assigned {} as away team in match {}", winner.getName(), targetMatch.getMatchCode());
            }
        }

        matchRepository.save(targetMatch);
    }

    @SuppressWarnings("null")
    private void progressWinnerExplicitly(Match completedMatch, Team winner) {
        UUID nextMatchId = completedMatch.getNextMatchIdForWinner();
        String slot = completedMatch.getWinnerSlot();

        log.info("Explicitly progressing winner {} to match {} slot {}",
                winner.getName(), nextMatchId, slot);

        matchRepository.findById(nextMatchId).ifPresent(nextMatch -> {
            if (!validTarget(completedMatch, nextMatch)) return;
            boolean updated = false;

            if ("HOME".equalsIgnoreCase(slot)) {
                if (nextMatch.getHomeTeam() == null) {
                    nextMatch.setHomeTeam(winner);
                    updated = true;
                } else {
                    log.warn("Target match {} home slot already occupied by {}",
                            nextMatchId, nextMatch.getHomeTeam().getName());
                }
            } else if ("AWAY".equalsIgnoreCase(slot)) {
                if (nextMatch.getAwayTeam() == null) {
                    nextMatch.setAwayTeam(winner);
                    updated = true;
                } else {
                    log.warn("Target match {} away slot already occupied by {}",
                            nextMatchId, nextMatch.getAwayTeam().getName());
                }
            }

            if (updated) {
                matchRepository.save(nextMatch);
            }
        });
    }

    @SuppressWarnings("null")
    private void progressLoserExplicitly(Match completedMatch, Team loser) {
        UUID nextMatchId = completedMatch.getNextMatchIdForLoser();
        String slot = completedMatch.getLoserSlot();

        log.info("Explicitly progressing loser {} to match {} slot {}",
                loser.getName(), nextMatchId, slot);

        matchRepository.findById(nextMatchId).ifPresent(nextMatch -> {
            if (!validTarget(completedMatch, nextMatch)) return;
            boolean updated = false;

            if ("HOME".equalsIgnoreCase(slot)) {
                if (nextMatch.getHomeTeam() == null) {
                    nextMatch.setHomeTeam(loser);
                    updated = true;
                }
            } else if ("AWAY".equalsIgnoreCase(slot)) {
                if (nextMatch.getAwayTeam() == null) {
                    nextMatch.setAwayTeam(loser);
                    updated = true;
                }
            }

            if (updated) {
                matchRepository.save(nextMatch);
            }
        });
    }

    private String categoryAbbr(TournamentCategory category) {
        return MatchCodeUtils.categoryAbbr(category);
    }

    private String matchCodePrefix(Tournament tournament, TournamentCategory category) {
        String slug = tournament != null && tournament.getSlug() != null ? tournament.getSlug() : "";
        String catAbbr = categoryAbbr(category);
        if (catAbbr.isEmpty()) {
            return slug;
        }
        return slug + "-" + catAbbr;
    }
}
