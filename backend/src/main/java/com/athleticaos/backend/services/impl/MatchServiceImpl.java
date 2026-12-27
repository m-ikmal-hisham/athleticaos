package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.util.UrlSanitizer;
import com.athleticaos.backend.utils.VenueUtils;

import com.athleticaos.backend.dtos.match.MatchCreateRequest;
import com.athleticaos.backend.dtos.match.MatchResponse;
import com.athleticaos.backend.dtos.match.MatchUpdateRequest;
import com.athleticaos.backend.dtos.match.MatchValidationDTO;
import com.athleticaos.backend.dtos.match.OperationsDashboardDTO;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentFormatConfig;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.services.MatchService;
import com.athleticaos.backend.services.PlayerSuspensionService;
import com.athleticaos.backend.services.ProgressionService;
import com.athleticaos.backend.services.BracketService;
import com.athleticaos.backend.services.UserService;
import com.athleticaos.backend.services.fixture.FixtureMatchRow;
import com.athleticaos.backend.services.fixture.FixtureReferenceCalculator;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
@SuppressWarnings("null")
public class MatchServiceImpl implements MatchService {

    private final MatchRepository matchRepository;
    private final TournamentRepository tournamentRepository;
    private final TeamRepository teamRepository;
    private final com.athleticaos.backend.repositories.MatchEventRepository matchEventRepository;
    private final UserService userService;
    private final AuditLogger auditLogger;
    private final PlayerSuspensionService suspensionService;

    private final com.athleticaos.backend.repositories.MatchLineupRepository matchLineupRepository;
    private final com.athleticaos.backend.repositories.MatchOfficialRepository matchOfficialRepository;
    private final com.athleticaos.backend.repositories.PlayerSuspensionRepository playerSuspensionRepository;
    private final com.athleticaos.backend.repositories.MediaAssetRepository mediaAssetRepository;
    private final com.athleticaos.backend.repositories.EventRepository eventRepository;
    private final com.athleticaos.backend.services.StatisticsService statisticsService;
    private final com.athleticaos.backend.repositories.TournamentStageRepository stageRepository;
    private final ProgressionService progressionService;
    private final BracketService bracketService;
    private final com.athleticaos.backend.repositories.TournamentVenueRepository venueRepository;
    private final PlatformTransactionManager transactionManager;
    private final com.athleticaos.backend.services.AccessScopeService accessScopeService;

    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private TransactionTemplate requiresNewTransactionTemplate;

    void setEntityManager(jakarta.persistence.EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @jakarta.annotation.PostConstruct
    void initTransactionTemplate() {
        this.requiresNewTransactionTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTransactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    private TransactionTemplate getTransactionTemplate() {
        if (requiresNewTransactionTemplate == null) {
            initTransactionTemplate();
        }
        return requiresNewTransactionTemplate;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MatchResponse> getAllMatches() {
        return getAllMatches(null, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MatchResponse> getMatchesByStatus(String status) {
        return getAllMatches(status, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MatchResponse> getAllMatches(String status, UUID tournamentId, UUID teamId) {
        java.util.Set<UUID> accessibleTournamentIds = accessScopeService.getAccessibleTournamentIds();
        List<Match> matches;

        if (accessibleTournamentIds == null) {
            // SUPER_ADMIN sees all
            if (tournamentId != null) {
                matches = matchRepository.findByTournamentIdWithDetails(tournamentId);
            } else {
                matches = matchRepository.findAllWithDetails();
            }
        } else if (accessibleTournamentIds.isEmpty()) {
            matches = java.util.Collections.emptyList();
        } else {
            if (tournamentId != null) {
                if (accessibleTournamentIds.contains(tournamentId)) {
                    matches = matchRepository.findByTournamentIdWithDetails(tournamentId);
                } else {
                    matches = java.util.Collections.emptyList();
                }
            } else {
                matches = matchRepository.findByTournamentIdInWithDetails(accessibleTournamentIds);
            }
        }

        if (teamId != null) {
            matches = matches.stream()
                    .filter(m -> (m.getHomeTeam() != null && teamId.equals(m.getHomeTeam().getId()))
                            || (m.getAwayTeam() != null && teamId.equals(m.getAwayTeam().getId())))
                    .collect(Collectors.toList());
        }

        // Filter by status if provided
        if (status != null && !status.isEmpty() && !"ALL".equalsIgnoreCase(status)) {
            try {
                MatchStatus matchStatus = MatchStatus.valueOf(status.toUpperCase());
                matches = matches.stream()
                        .filter(m -> m.getStatus() == matchStatus)
                        .collect(Collectors.toList());
            } catch (IllegalArgumentException e) {
                return java.util.Collections.emptyList();
            }
        }

        // Final filter to ensure caller can read each match
        matches = matches.stream()
                .filter(accessScopeService::canReadMatch)
                .collect(Collectors.toList());

        Map<UUID, String> fixtureRefs = computeFixtureRefsForMatches(matches);
        return mapMatchesToResponses(matches, fixtureRefs);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MatchResponse> getMatchesByTournament(UUID tournamentId) {
        if (tournamentId == null) {
            throw new IllegalArgumentException("Tournament ID must not be null");
        }
        // Validate tournament exists and obtain startDate in the same lookup
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found with ID: " + tournamentId));
        List<Match> matches = matchRepository.findByTournamentId(tournamentId);
        Map<UUID, String> fixtureRefs = matches.isEmpty()
                ? java.util.Collections.emptyMap()
                : FixtureReferenceCalculator.calculate(
                        tournament.getStartDate(),
                        matches,
                        venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId));
        return mapMatchesToResponses(matches, fixtureRefs);
    }

    @Override
    @Transactional(readOnly = true)
    public MatchResponse getMatchById(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        Match match = matchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + id));
        return mapToResponse(match);
    }

    @Override
    @Transactional(readOnly = true)
    public MatchResponse getMatchByCode(String matchCode) {
        List<Match> matches = matchRepository.findByMatchCode(matchCode);

        if (matches.isEmpty()) {
            throw new EntityNotFoundException("Match not found with code: " + matchCode);
        }

        Match match;
        if (matches.size() == 1) {
            match = matches.get(0);
        } else {
            // Handle duplicates: Prioritize LIVE/ONGOING tournaments
            match = matches.stream()
                    .filter(m -> m.getTournament() != null &&
                            ("LIVE".equalsIgnoreCase(m.getTournament().getStatus().name()) ||
                                    "ONGOING".equalsIgnoreCase(m.getTournament().getStatus().name())))
                    .findFirst()
                    .orElse(matches.get(0)); // Fallback to first match if no active tournament match found
        }

        return mapToResponse(match);
    }

    @Override
    @Transactional(readOnly = true)
    public MatchResponse getPublicMatchByIdOrCode(String idOrSlug) {
        if (idOrSlug == null || idOrSlug.isBlank()) {
            throw new EntityNotFoundException("Match not found");
        }
        try {
            UUID matchId = UUID.fromString(idOrSlug);
            Match match = matchRepository.findPublicById(matchId)
                    .filter(m -> !m.isDeleted() && com.athleticaos.backend.utils.PublicTournamentRules.isPublic(m.getTournament()))
                    .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + matchId));
            return mapToResponse(match);
        } catch (IllegalArgumentException e) {
            List<Match> matches = matchRepository.findPublicByMatchCode(idOrSlug).stream()
                    .filter(m -> !m.isDeleted() && com.athleticaos.backend.utils.PublicTournamentRules.isPublic(m.getTournament()))
                    .toList();
            if (matches.isEmpty()) {
                throw new EntityNotFoundException("Match not found with code: " + idOrSlug);
            }
            Match match = matches.size() == 1
                    ? matches.get(0)
                    : matches.stream()
                            .filter(m -> m.getTournament() != null && m.getTournament().getStatus() != null &&
                                    ("LIVE".equalsIgnoreCase(m.getTournament().getStatus().name()) ||
                                            "ONGOING".equalsIgnoreCase(m.getTournament().getStatus().name())))
                            .findFirst()
                            .orElse(matches.get(0));
            return mapToResponse(match);
        }
    }

    @Override
    @Transactional
    public MatchResponse createMatch(MatchCreateRequest request, HttpServletRequest httpRequest) {
        UUID tournamentId = request.getTournamentId();
        if (tournamentId == null) {
            throw new IllegalArgumentException("Tournament ID must not be null");
        }
        Tournament tournament = tournamentRepository.findByIdForUpdate(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Tournament not found with ID: " + tournamentId));

        if (!accessScopeService.isTournamentInScope(tournament)) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for tournament match creation outside organiser scope: userId={}, tournamentId={}",
                    currentUserId, tournament.getId());
            throw new EntityNotFoundException("Tournament not found");
        }

        Team homeTeam = null;
        UUID homeTeamId = request.getHomeTeamId();
        if (homeTeamId != null) {
            homeTeam = teamRepository.findById(homeTeamId)
                    .orElseThrow(
                            () -> new EntityNotFoundException(
                                    "Home Team not found with ID: " + homeTeamId));
        }

        Team awayTeam = null;
        UUID awayTeamId = request.getAwayTeamId();
        if (awayTeamId != null) {
            awayTeam = teamRepository.findById(awayTeamId)
                    .orElseThrow(
                            () -> new EntityNotFoundException(
                                    "Away Team not found with ID: " + awayTeamId));
        }

        // Validation: Home team != Away team (only if both are present)
        if (homeTeam != null && awayTeam != null && homeTeam.getId().equals(awayTeam.getId())) {
            throw new IllegalArgumentException("Home team and Away team cannot be the same.");
        }

        com.athleticaos.backend.entities.TournamentStage stage = null;
        UUID stageId = request.getStageId();
        if (stageId != null) {
            stage = stageRepository.findById(stageId)
                    .orElseThrow(() -> new EntityNotFoundException("Stage not found with ID: " + stageId));
        }

        // Basic Scheduling Logic: Check if match date is valid (optional soft rule,
        // keeping it simple for now)
        // We could check if matchDate is within tournament start/end dates here.

        // Resolve venue: validate venueId belongs to tournament and is not deleted
        TournamentVenue resolvedVenue = null;
        UUID targetVenueId = request.getVenueId();
        if (targetVenueId != null) {
            resolvedVenue = venueRepository.findByIdAndTournamentIdAndDeletedFalse(targetVenueId, tournament.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Venue does not belong to this tournament or was not found"));
        } else if (request.getVenue() != null && !request.getVenue().trim().isEmpty()) {
            // Legacy callers may still send the venue as a name. Resolve it against the declared
            // venues, but never create one: a venue the organiser has not declared is a typo, and
            // accepting it would put free-text venues back into the registry.
            String vName = request.getVenue().trim();
            resolvedVenue = venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournament.getId()).stream()
                    .filter(v -> v.getName().equalsIgnoreCase(vName))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Unknown venue '" + vName + "'. Declare it on the tournament first, then assign it."));
        }

        UUID resolvedVenueId = resolvedVenue != null ? resolvedVenue.getId() : null;
        String resolvedVenueName = resolvedVenue != null ? resolvedVenue.getName() : null;

        Match.MatchBuilder matchBuilder = Match.builder()
                .tournament(tournament)
                .homeTeam(homeTeam)
                .awayTeam(awayTeam)
                .homeTeamPlaceholder(request.getHomeTeamPlaceholder())
                .awayTeamPlaceholder(request.getAwayTeamPlaceholder())
                .matchDate(request.getMatchDate())
                .kickOffTime(request.getKickOffTime())
                .tournamentVenue(resolvedVenue)
                .venue(resolvedVenueName)
                .pitch(request.getPitch())
                .livestreamUrl(com.athleticaos.backend.util.LivestreamLinks.normaliseUrl(request.getLivestreamUrl()))
                .phase(request.getPhase())
                .stage(stage)
                .matchCode(request.getMatchCode())
                .matchNumber(matchRepository.findMaxMatchNumber(tournament.getId(), resolvedVenueId) + 1)
                .status(MatchStatus.SCHEDULED); // Default status

        if (stage != null && stage.getCategory() != null) {
            matchBuilder.category(stage.getCategory());
        }
        Match match = matchBuilder.build();

        if (match == null) {
            throw new IllegalStateException("Match cannot be null");
        }
        Match savedMatch = matchRepository.save(match);
        auditLogger.logMatchCreated(savedMatch, httpRequest);
        return mapToResponse(savedMatch);
    }

    @Override
    @Transactional
    public MatchResponse updateMatch(UUID id, MatchUpdateRequest request, HttpServletRequest httpRequest) {
        if (id == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        Match match = matchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + id));

        if (match.getTournament() == null || !accessScopeService.isTournamentInScope(match.getTournament())) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for match update outside organiser scope: userId={}, matchId={}",
                    currentUserId, match.getId());
            throw new EntityNotFoundException("Match not found");
        }

        UUID tournamentId = match.getTournament().getId();
        boolean venueRequested = request.isVenueIdSet() || request.getVenue() != null;
        TournamentVenue destinationVenue = null;
        UUID destinationVenueId = null;
        Integer allocatedMatchNumber = null;

        if (venueRequested) {
            // Resolve and validate the requested destination BEFORE mutating any managed entity
            // fields so Hibernate cannot auto-flush a conflicting venue_id ahead of number allocation.
            destinationVenue = resolveRequestedVenueForUpdate(tournamentId, request);
            destinationVenueId = destinationVenue != null ? destinationVenue.getId() : null;

            // Even an apparent same-venue submission can have stale state after a concurrent
            // move or renumber. Lock and refresh before deciding whether it is a genuine move.
            tournamentRepository.findByIdForUpdate(tournamentId)
                    .orElseThrow(() -> new EntityNotFoundException("Tournament not found with ID: " + tournamentId));
            if (entityManager != null && entityManager.contains(match)) {
                entityManager.refresh(match);
            }
            if (match.isDeleted()) {
                throw new EntityNotFoundException("Match not found with ID: " + id);
            }

            UUID refreshedVenueId = match.getVenueId();
            if (!java.util.Objects.equals(refreshedVenueId, destinationVenueId)) {
                Integer currentMatchNumber = match.getMatchNumber();
                if (currentMatchNumber == null
                        || matchRepository.isMatchNumberOccupied(
                                tournamentId, destinationVenueId, currentMatchNumber, match.getId())) {
                    allocatedMatchNumber = matchRepository.findMaxMatchNumber(tournamentId, destinationVenueId) + 1;
                }
            }
        }

        if (request.getMatchDate() != null) {
            match.setMatchDate(request.getMatchDate());
        }
        if (request.getKickOffTime() != null) {
            match.setKickOffTime(request.getKickOffTime());
        }
        if (venueRequested) {
            match.setTournamentVenue(destinationVenue);
            match.setVenue(destinationVenue != null ? destinationVenue.getName() : null);
            if (allocatedMatchNumber != null) {
                match.setMatchNumber(allocatedMatchNumber);
            }
        }
        if (request.getPitch() != null) {
            match.setPitch(request.getPitch());
        }
        if (request.getLivestreamUrl() != null) {
            match.setLivestreamUrl(com.athleticaos.backend.util.LivestreamLinks.normaliseUrl(request.getLivestreamUrl()));
        }
        if (request.getPhase() != null) {
            match.setPhase(request.getPhase());
        }
        UUID stageId = request.getStageId();
        if (stageId != null) {
            com.athleticaos.backend.entities.TournamentStage stage = stageRepository.findById(stageId)
                    .orElseThrow(() -> new EntityNotFoundException("Stage not found with ID: " + stageId));
            match.setStage(stage);
        }
        if (match.getStage() != null && match.getStage().getCategory() != null) {
            if (match.getCategory() == null || !match.getStage().getCategory().getId().equals(match.getCategory().getId())) {
                match.setCategory(match.getStage().getCategory());
            }
        }
        if (request.getMatchCode() != null) {
            match.setMatchCode(request.getMatchCode());
        }

        // A slot is filled either by a fixed team or by a feeder link, never both.
        rejectContradictorySlot("Home", request.getHomeTeamId(),
                request.getHomeFromWinnerOfMatchId(), request.getHomeFromLoserOfMatchId());
        rejectContradictorySlot("Away", request.getAwayTeamId(),
                request.getAwayFromWinnerOfMatchId(), request.getAwayFromLoserOfMatchId());

        // Update Teams if provided
        UUID homeTeamId = request.getHomeTeamId();
        if (homeTeamId != null) {
            Team homeTeam = teamRepository.findById(homeTeamId)
                    .orElseThrow(() -> new EntityNotFoundException("Home Team not found"));
            match.setHomeTeam(homeTeam);
            // Naming a team supersedes any feeder that was pointing at this slot; leaving the
            // old link in place would let a later result overwrite the manual assignment.
            clearIncomingLinksToSlot(match, "HOME");
            // The placeholder was only ever a stand-in for this team, so drop it rather than
            // leave a stale "Seed 3" attached to a slot that is now decided.
            match.setHomeTeamPlaceholder(null);
        }
        if (request.getHomeTeamPlaceholder() != null) {
            match.setHomeTeamPlaceholder(request.getHomeTeamPlaceholder());
            if (homeTeamId == null) {
                // A placeholder means the slot is not decided yet, so it cannot keep holding a
                // team — otherwise the slot would show a team and a "Seed 3" label at once.
                match.setHomeTeam(null);
                clearIncomingLinksToSlot(match, "HOME");
            }
        }

        UUID awayTeamId = request.getAwayTeamId();
        if (awayTeamId != null) {
            Team awayTeam = teamRepository.findById(awayTeamId)
                    .orElseThrow(() -> new EntityNotFoundException("Away Team not found"));
            match.setAwayTeam(awayTeam);
            clearIncomingLinksToSlot(match, "AWAY");
            match.setAwayTeamPlaceholder(null);
        }
        if (request.getAwayTeamPlaceholder() != null) {
            match.setAwayTeamPlaceholder(request.getAwayTeamPlaceholder());
            if (awayTeamId == null) {
                match.setAwayTeam(null);
                clearIncomingLinksToSlot(match, "AWAY");
            }
        }

        // Validation: Home team != Away team (checked against the resulting state,
        // since updates are partial and either side may be unchanged)
        if (match.getHomeTeam() != null && match.getAwayTeam() != null
                && match.getHomeTeam().getId().equals(match.getAwayTeam().getId())) {
            throw new IllegalArgumentException("Home team and Away team cannot be the same.");
        }

        // --- FEEDER LINKS LOGIC ---
        // Handle Home Feeder Match
        UUID homeFromWinnerOfMatchId = request.getHomeFromWinnerOfMatchId();
        UUID homeFromLoserOfMatchId = request.getHomeFromLoserOfMatchId();
        if (homeFromWinnerOfMatchId != null) {
            clearIncomingLinksToSlot(match, "HOME");
            Match feeder = matchRepository.findById(homeFromWinnerOfMatchId).orElseThrow();
            feeder.setNextMatchIdForWinner(match.getId());
            feeder.setWinnerSlot("HOME");
            matchRepository.save(feeder);
            // The slot is now decided by an earlier result, so any team previously pinned to
            // it must go. Leaving it would show a team that the feeder may later contradict.
            match.setHomeTeam(null);
            // Label it the way the generator does. Clearing the label without replacing it left
            // the slot rendering as "EMPTY SPOT", indistinguishable from one nothing feeds.
            match.setHomeTeamPlaceholder(feederPlaceholder("Winner", feeder));
        } else if (homeFromLoserOfMatchId != null) {
            clearIncomingLinksToSlot(match, "HOME");
            Match feeder = matchRepository.findById(homeFromLoserOfMatchId).orElseThrow();
            feeder.setNextMatchIdForLoser(match.getId());
            feeder.setLoserSlot("HOME");
            matchRepository.save(feeder);
            match.setHomeTeam(null);
            match.setHomeTeamPlaceholder(feederPlaceholder("Lose", feeder));
        }

        // Handle Away Feeder Match
        UUID awayFromWinnerOfMatchId = request.getAwayFromWinnerOfMatchId();
        UUID awayFromLoserOfMatchId = request.getAwayFromLoserOfMatchId();
        if (awayFromWinnerOfMatchId != null) {
            clearIncomingLinksToSlot(match, "AWAY");
            Match feeder = matchRepository.findById(awayFromWinnerOfMatchId).orElseThrow();
            feeder.setNextMatchIdForWinner(match.getId());
            feeder.setWinnerSlot("AWAY");
            matchRepository.save(feeder);
            match.setAwayTeam(null);
            match.setAwayTeamPlaceholder(feederPlaceholder("Winner", feeder));
        } else if (awayFromLoserOfMatchId != null) {
            clearIncomingLinksToSlot(match, "AWAY");
            Match feeder = matchRepository.findById(awayFromLoserOfMatchId).orElseThrow();
            feeder.setNextMatchIdForLoser(match.getId());
            feeder.setLoserSlot("AWAY");
            matchRepository.save(feeder);
            match.setAwayTeam(null);
            match.setAwayTeamPlaceholder(feederPlaceholder("Lose", feeder));
        }
        // ------------------------

        // Set scores first if provided in the request
        boolean scoresChanged = false;
        if (request.getHomeScore() != null && !java.util.Objects.equals(request.getHomeScore(), match.getHomeScore())) {
            scoresChanged = true;
        }
        if (request.getAwayScore() != null && !java.util.Objects.equals(request.getAwayScore(), match.getAwayScore())) {
            scoresChanged = true;
        }

        if (scoresChanged && !hasExplicitResult(match)) {
            match.setDecidedBy(null);
            match.setDropKicksHome(null);
            match.setDropKicksAway(null);
            match.setWinnerTeam(null);
        }
        if (request.getHomeScore() != null) {
            match.setHomeScore(request.getHomeScore());
        }
        if (request.getAwayScore() != null) {
            match.setAwayScore(request.getAwayScore());
        }

        boolean statusChangingToCompleted = request.getStatus() == MatchStatus.COMPLETED && match.getStatus() != MatchStatus.COMPLETED;
        boolean completedScoresChanged = match.getStatus() == MatchStatus.COMPLETED && scoresChanged;

        if (statusChangingToCompleted || completedScoresChanged) {
            if (com.athleticaos.backend.rules.MatchStageRules.isKnockoutMatch(match) && !hasExplicitResult(match)) {
                if (match.getHomeScore() != null && match.getAwayScore() != null && match.getHomeScore().equals(match.getAwayScore())) {
                    if (match.getDecidedBy() == null && match.getWinnerTeam() == null) {
                        throw new IllegalArgumentException("Level knockout matches must be decided by a tie-breaker (first try, extra time, drop kicks, or coin toss).");
                    }
                }
            }
        }

        // Status update logic - validate after scores are set
        if (request.getStatus() != null) {
            if (request.getStatus() == MatchStatus.COMPLETED) {
                // Require scores to be set (either from request or already in entity), unless the
                // result is a bye or walkover, which carries an explicit winner instead of scores.
                if (!hasExplicitResult(match)
                        && (match.getHomeScore() == null || match.getAwayScore() == null)) {
                    throw new IllegalArgumentException(
                            "Cannot set status to COMPLETED without home and away scores.");
                }
            }
            match.setStatus(request.getStatus());

            // Decrement suspensions if match is completed
            if (request.getStatus() == MatchStatus.COMPLETED) {
                suspensionService.decrementSuspensions(match);
            }
        }

        deriveWinnerAndResultType(match);

        Match updatedMatch = matchRepository.save(match);
        auditLogger.logMatchUpdated(updatedMatch, httpRequest);
        triggerAutoProgression(updatedMatch);
        return mapToResponse(updatedMatch);
    }

    private TournamentVenue resolveRequestedVenueForUpdate(UUID tournamentId, MatchUpdateRequest request) {
        if (request.isVenueIdSet()) {
            UUID reqVenueId = request.getVenueId();
            if (reqVenueId == null || ZERO_UUID.equals(reqVenueId)) {
                return null;
            }
            return venueRepository.findByIdAndTournamentIdAndDeletedFalse(reqVenueId, tournamentId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Venue does not belong to this tournament or was not found"));
        }

        String requestedVenue = request.getVenue() != null ? request.getVenue().trim() : "";
        if (requestedVenue.isEmpty()) {
            return null;
        }
        // As on create: resolve a legacy venue name against the declared venues, never
        // create one. An undeclared name is a typo, not a new venue.
        return venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId).stream()
                .filter(v -> v.getName().equalsIgnoreCase(requestedVenue))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown venue '" + requestedVenue + "'. Declare it on the tournament first, then assign it."));
    }

    private void clearIncomingLinksToSlot(Match targetMatch, String slot) {
        if (targetMatch == null || targetMatch.getId() == null) return;
        List<Match> winnerFeeders = matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(targetMatch.getId(), slot);
        if (winnerFeeders != null) {
            for(Match m : winnerFeeders) {
                m.setNextMatchIdForWinner(null);
                m.setWinnerSlot(null);
            }
            matchRepository.saveAll(winnerFeeders);
        }
        
        List<Match> loserFeeders = matchRepository.findByNextMatchIdForLoserAndLoserSlot(targetMatch.getId(), slot);
        if (loserFeeders != null) {
            for(Match m : loserFeeders) {
                m.setNextMatchIdForLoser(null);
                m.setLoserSlot(null);
            }
            matchRepository.saveAll(loserFeeders);
        }
    }

    @Override
    @Transactional
    public void deleteMatch(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        Match match = matchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + id));

        if (match.getTournament() == null || !accessScopeService.isTournamentInScope(match.getTournament())) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for match delete outside organiser scope: userId={}, matchId={}",
                    currentUserId, match.getId());
            throw new EntityNotFoundException("Match not found");
        }

        matchEventRepository.deleteByMatchId(id);
        matchLineupRepository.deleteByMatchId(id);
        matchOfficialRepository.deleteByMatchId(id);
        playerSuspensionRepository.deleteByMatchId(id);
        mediaAssetRepository.deleteByMatchId(id);
        eventRepository.deleteByLinkedMatchId(id);

        matchRepository.deleteById(id);
    }

    @Override
    @Transactional
    public void deleteMatches(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (UUID id : ids) {
            Match match = matchRepository.findById(id)
                    .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + id));
            if (match.getTournament() == null || !accessScopeService.isTournamentInScope(match.getTournament())) {
                UUID currentUserId = accessScopeService.getCurrentUserId();
                log.warn("Access denied for match delete outside organiser scope: userId={}, matchId={}",
                        currentUserId, match.getId());
                throw new EntityNotFoundException("Match not found");
            }
        }
        matchEventRepository.deleteByMatchIdIn(ids);
        matchLineupRepository.deleteByMatchIdIn(ids);
        matchOfficialRepository.deleteByMatchIdIn(ids);
        playerSuspensionRepository.deleteByMatchIdIn(ids);
        mediaAssetRepository.deleteByMatchIdIn(ids);
        eventRepository.deleteByLinkedMatchIdIn(ids);

        matchRepository.deleteAllById(ids);
    }

    private MatchResponse mapToResponse(Match match) {
        // Feeder labels are rendered from the feeder's fixture reference (or current number), so a
        // single-match response has to resolve them too — otherwise a match detail page would
        // disagree with the schedule. Only an unassigned slot can carry a feeder label, so an
        // ordinary match with both teams known costs no feeder lookup at all.
        java.util.Map<UUID, Match> feedersById = null;
        if (match.getHomeTeam() == null || match.getAwayTeam() == null) {
            feedersById = new java.util.HashMap<>();
            for (String slot : new String[] { "HOME", "AWAY" }) {
                Match feeder = findFeederForSlot(match, slot);
                if (feeder != null && feeder.getId() != null) {
                    feedersById.put(feeder.getId(), feeder);
                }
            }
        }

        boolean needFixtureRefs = match.getTournament() != null && match.getTournament().getId() != null
                && (isEligibleForFixtureRef(match)
                        || (feedersById != null && feedersById.values().stream()
                                .anyMatch(MatchServiceImpl::isEligibleForFixtureRef)));
        Map<UUID, String> fixtureRefs = needFixtureRefs
                ? computeFixtureRefsForTournament(match.getTournament().getId())
                : java.util.Collections.emptyMap();

        if (feedersById == null || feedersById.isEmpty()) {
            return mapToResponse(match, null, null, null, null, null, null, null, fixtureRefs);
        }

        java.util.Map<Integer, Match> feedersByNumber = new java.util.HashMap<>();
        java.util.Map<String, Match> feedersByCode = new java.util.HashMap<>();
        for (Match feeder : feedersById.values()) {
            if (feeder.getMatchNumber() != null) {
                feedersByNumber.put(feeder.getMatchNumber(), feeder);
            }
            if (feeder.getMatchCode() != null) {
                feedersByCode.put(feeder.getMatchCode().toUpperCase(), feeder);
            }
        }
        return mapToResponse(match, null, null, null, null, feedersById, feedersByNumber, feedersByCode, fixtureRefs);
    }

    private static boolean isEligibleForFixtureRef(Match match) {
        return match != null && match.getId() != null && !match.isDeleted()
                && match.getMatchDate() != null && match.getKickOffTime() != null
                && (match.getVenueId() != null || (match.getVenue() != null && !match.getVenue().isBlank()));
    }

    private Map<UUID, String> computeFixtureRefsForTournament(UUID tournamentId) {
        if (tournamentId == null) {
            return java.util.Collections.emptyMap();
        }
        List<FixtureMatchRow> rows = matchRepository.findFixtureRowsByTournamentId(tournamentId);
        if (rows == null || rows.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        List<TournamentVenue> venues = venueRepository
                .findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId);
        if (venues == null || venues.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        java.time.LocalDate startDate = rows.get(0).tournamentStartDate();
        return FixtureReferenceCalculator.calculateFromRows(startDate, rows, venues);
    }

    private Map<UUID, String> computeFixtureRefsForMatches(List<Match> matches) {
        if (matches == null || matches.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        java.util.Set<UUID> tournamentIds = matches.stream()
                .map(Match::getTournament)
                .filter(java.util.Objects::nonNull)
                .map(Tournament::getId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        if (tournamentIds.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        List<FixtureMatchRow> allRows = matchRepository.findFixtureRowsByTournamentIdIn(tournamentIds);
        if (allRows == null || allRows.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        List<TournamentVenue> allVenues = venueRepository
                .findByTournamentIdInAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentIds);
        if (allVenues == null || allVenues.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        Map<UUID, List<FixtureMatchRow>> rowsByTournament = allRows.stream()
                .filter(r -> r != null && r.tournamentId() != null)
                .collect(Collectors.groupingBy(FixtureMatchRow::tournamentId));
        Map<UUID, List<TournamentVenue>> venuesByTournament = allVenues.stream()
                .filter(v -> v != null && v.getTournament() != null && v.getTournament().getId() != null)
                .collect(Collectors.groupingBy(v -> v.getTournament().getId()));

        Map<UUID, String> refs = new java.util.HashMap<>();
        for (Map.Entry<UUID, List<FixtureMatchRow>> entry : rowsByTournament.entrySet()) {
            List<FixtureMatchRow> rows = entry.getValue();
            List<TournamentVenue> venues = venuesByTournament.get(entry.getKey());
            if (venues == null || venues.isEmpty()) {
                continue;
            }
            java.time.LocalDate startDate = rows.get(0).tournamentStartDate();
            refs.putAll(FixtureReferenceCalculator.calculateFromRows(startDate, rows, venues));
        }
        return refs;
    }

    private MatchResponse mapToResponse(Match match,
            java.util.Map<UUID, UUID> homeWinnerMap,
            java.util.Map<UUID, UUID> homeLoserMap,
            java.util.Map<UUID, UUID> awayWinnerMap,
            java.util.Map<UUID, UUID> awayLoserMap,
            java.util.Map<UUID, Match> matchesById,
            java.util.Map<Integer, Match> matchesByNumber,
            java.util.Map<String, Match> matchesByCode,
            Map<UUID, String> fixtureRefs) {
        String fixtureRef = (fixtureRefs != null && match.getId() != null) ? fixtureRefs.get(match.getId()) : null;
        MatchResponse.MatchResponseBuilder builder = MatchResponse.builder()
                .id(match.getId())
                .tournamentId(match.getTournament() != null ? match.getTournament().getId() : null)
                .tournamentName(match.getTournament() != null ? match.getTournament().getName() : "")
                .tournamentSlug(match.getTournament() != null ? match.getTournament().getSlug() : null)
                .matchDate(match.getMatchDate())
                .kickOffTime(match.getKickOffTime())
                .venue(match.getVenue())
                .venueId(match.getVenueId())
                .venueName(match.getVenueName())
                .pitch(match.getPitch())
                .livestreamUrl(match.getLivestreamUrl())
                .status(match.getStatus().name())
                .homeScore(match.getHomeScore())
                .awayScore(match.getAwayScore())
                .resultType(match.getResultType() != null ? match.getResultType().name() : null)
                .winnerTeamId(match.getWinnerTeam() != null ? match.getWinnerTeam().getId() : null)
                .decidedBy(match.getDecidedBy())
                .dropKicksHome(match.getDropKicksHome())
                .dropKicksAway(match.getDropKicksAway())
                .phase(match.getPhase() != null ? match.getPhase() : (match.getStage() != null ? match.getStage().getName() : null))
                .matchCode(match.getMatchCode())
                .matchNumber(match.getMatchNumber())
                .fixtureRef(fixtureRef);

        if (match.getStage() != null) {
            builder.stage(MatchResponse.StageInfo.builder()
                    .id(match.getStage().getId().toString())
                    .name(match.getStage().getName())
                    .stageType(match.getStage().getStageType() != null ? match.getStage().getStageType().name() : null)
                    .categoryId(match.getStage().getCategory() != null ? match.getStage().getCategory().getId() : null)
                    .knockout(com.athleticaos.backend.rules.MatchStageRules.isKnockoutMatch(match))
                    .build());
        } else if (com.athleticaos.backend.rules.MatchStageRules.isKnockoutMatch(match)) {
            builder.stage(MatchResponse.StageInfo.builder()
                    .name(match.getPhase())
                    .stageType(com.athleticaos.backend.rules.MatchStageRules.isTerminalFinal(match) ? "FINAL" : null)
                    .knockout(true)
                    .build());
        }

        // Populate lineup configuration from tournament format config
        com.athleticaos.backend.utils.LineupConfigHelper.LineupLimits limits =
                com.athleticaos.backend.utils.LineupConfigHelper.resolveLimits(match);
        builder.startersCount(limits.startersCount());
        builder.maxBenchCount(limits.maxBenchCount());

        String homePlaceholder = match.getHomeTeamPlaceholder();
        String awayPlaceholder = match.getAwayTeamPlaceholder();
        if (matchesById != null || matchesByNumber != null || matchesByCode != null) {
            homePlaceholder = VenueUtils.formatFeederPlaceholder(match, homePlaceholder, "HOME", matchesById, matchesByNumber, matchesByCode, fixtureRefs);
            awayPlaceholder = VenueUtils.formatFeederPlaceholder(match, awayPlaceholder, "AWAY", matchesById, matchesByNumber, matchesByCode, fixtureRefs);
        }

        if (match.getHomeTeam() != null) {
            builder.homeTeamId(match.getHomeTeam().getId());
            builder.homeTeamName(match.getHomeTeam().getName());
            
            String homeLogo = match.getHomeTeam().getLogoUrl();
            if (homeLogo == null || homeLogo.isBlank()) {
                homeLogo = match.getHomeTeam().getOrganisation() != null
                        ? match.getHomeTeam().getOrganisation().getLogoUrl()
                        : null;
            }
            if (homeLogo != null && homeLogo.isBlank()) {
                homeLogo = null;
            }
            builder.homeTeamLogoUrl(UrlSanitizer.sanitize(homeLogo));
            
            builder.homeTeamShortName(match.getHomeTeam().getShortName());
            if (match.getHomeTeam().getOrganisation() != null) {
                builder.homeTeamOrgId(match.getHomeTeam().getOrganisation().getId());
            }
        } else {
            builder.homeTeamName(homePlaceholder != null ? homePlaceholder : "TBD");
        }
        builder.homeTeamPlaceholder(homePlaceholder);

        if (match.getAwayTeam() != null) {
            builder.awayTeamId(match.getAwayTeam().getId());
            builder.awayTeamName(match.getAwayTeam().getName());
            
            String awayLogo = match.getAwayTeam().getLogoUrl();
            if (awayLogo == null || awayLogo.isBlank()) {
                awayLogo = match.getAwayTeam().getOrganisation() != null
                        ? match.getAwayTeam().getOrganisation().getLogoUrl()
                        : null;
            }
            if (awayLogo != null && awayLogo.isBlank()) {
                awayLogo = null;
            }
            builder.awayTeamLogoUrl(UrlSanitizer.sanitize(awayLogo));
            
            builder.awayTeamShortName(match.getAwayTeam().getShortName());
            if (match.getAwayTeam().getOrganisation() != null) {
                builder.awayTeamOrgId(match.getAwayTeam().getOrganisation().getId());
            }
        } else {
            builder.awayTeamName(awayPlaceholder != null ? awayPlaceholder : "TBD");
        }
        builder.awayTeamPlaceholder(awayPlaceholder);

        // Resolve Feeder Match References
        UUID matchId = match.getId();
        if (matchId != null) {
            // Home Winner Feeder
            if (homeWinnerMap != null && homeWinnerMap.containsKey(matchId)) {
                builder.homeFromWinnerOfMatchId(homeWinnerMap.get(matchId));
            } else if (homeWinnerMap == null) {
                List<Match> feeders = matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(matchId, "HOME");
                if (feeders != null && !feeders.isEmpty()) {
                    builder.homeFromWinnerOfMatchId(feeders.get(0).getId());
                }
            }

            // Home Loser Feeder
            if (homeLoserMap != null && homeLoserMap.containsKey(matchId)) {
                builder.homeFromLoserOfMatchId(homeLoserMap.get(matchId));
            } else if (homeLoserMap == null) {
                List<Match> feeders = matchRepository.findByNextMatchIdForLoserAndLoserSlot(matchId, "HOME");
                if (feeders != null && !feeders.isEmpty()) {
                    builder.homeFromLoserOfMatchId(feeders.get(0).getId());
                }
            }

            // Away Winner Feeder
            if (awayWinnerMap != null && awayWinnerMap.containsKey(matchId)) {
                builder.awayFromWinnerOfMatchId(awayWinnerMap.get(matchId));
            } else if (awayWinnerMap == null) {
                List<Match> feeders = matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(matchId, "AWAY");
                if (feeders != null && !feeders.isEmpty()) {
                    builder.awayFromWinnerOfMatchId(feeders.get(0).getId());
                }
            }

            // Away Loser Feeder
            if (awayLoserMap != null && awayLoserMap.containsKey(matchId)) {
                builder.awayFromLoserOfMatchId(awayLoserMap.get(matchId));
            } else if (awayLoserMap == null) {
                List<Match> feeders = matchRepository.findByNextMatchIdForLoserAndLoserSlot(matchId, "AWAY");
                if (feeders != null && !feeders.isEmpty()) {
                    builder.awayFromLoserOfMatchId(feeders.get(0).getId());
                }
            }
        }

        return builder.build();
    }

    private List<MatchResponse> mapMatchesToResponses(List<Match> matches, Map<UUID, String> fixtureRefs) {
        if (matches == null || matches.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        
        java.util.Map<UUID, UUID> homeWinnerMap = new java.util.HashMap<>();
        java.util.Map<UUID, UUID> homeLoserMap = new java.util.HashMap<>();
        java.util.Map<UUID, UUID> awayWinnerMap = new java.util.HashMap<>();
        java.util.Map<UUID, UUID> awayLoserMap = new java.util.HashMap<>();

        java.util.Map<UUID, Match> matchesById = new java.util.HashMap<>();
        java.util.Map<Integer, Match> matchesByNumber = new java.util.HashMap<>();
        java.util.Map<String, Match> matchesByCode = new java.util.HashMap<>();

        for (Match m : matches) {
            if (m.getId() == null) continue;
            matchesById.put(m.getId(), m);
            if (m.getMatchNumber() != null) matchesByNumber.put(m.getMatchNumber(), m);
            if (m.getMatchCode() != null) matchesByCode.put(m.getMatchCode().toUpperCase(), m);

            if (m.getNextMatchIdForWinner() != null) {
                if ("HOME".equalsIgnoreCase(m.getWinnerSlot())) {
                    homeWinnerMap.put(m.getNextMatchIdForWinner(), m.getId());
                } else if ("AWAY".equalsIgnoreCase(m.getWinnerSlot())) {
                    awayWinnerMap.put(m.getNextMatchIdForWinner(), m.getId());
                }
            }
            if (m.getNextMatchIdForLoser() != null) {
                if ("HOME".equalsIgnoreCase(m.getLoserSlot())) {
                    homeLoserMap.put(m.getNextMatchIdForLoser(), m.getId());
                } else if ("AWAY".equalsIgnoreCase(m.getLoserSlot())) {
                    awayLoserMap.put(m.getNextMatchIdForLoser(), m.getId());
                }
            }
        }

        Map<UUID, String> refs = fixtureRefs != null ? fixtureRefs : java.util.Collections.emptyMap();
        return matches.stream()
                .map(m -> mapToResponse(m, homeWinnerMap, homeLoserMap, awayWinnerMap, awayLoserMap, matchesById, matchesByNumber, matchesByCode, refs))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void recalculateMatchScores(UUID matchId) {
        if (matchId == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + matchId));

        List<com.athleticaos.backend.entities.MatchEvent> events = matchEventRepository.findByMatchId(matchId);

        int homeScore = 0;
        int awayScore = 0;

        for (com.athleticaos.backend.entities.MatchEvent event : events) {
            int points = statisticsService.getPointsForEventType(event.getEventType());
            if (match.getHomeTeam() != null && event.getTeam() != null
                    && event.getTeam().getId().equals(match.getHomeTeam().getId())) {
                homeScore += points;
            } else if (match.getAwayTeam() != null && event.getTeam() != null
                    && event.getTeam().getId().equals(match.getAwayTeam().getId())) {
                awayScore += points;
            }
        }

        match.setHomeScore(homeScore);
        match.setAwayScore(awayScore);
        deriveWinnerAndResultType(match);
        Match updatedMatch = matchRepository.save(match);
        triggerAutoProgression(updatedMatch);
    }

    @Override
    @Transactional
    public MatchResponse updateMatchStatus(UUID id, String status, HttpServletRequest httpRequest) {
        if (id == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        Match match = matchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + id));

        if (!accessScopeService.canWriteMatch(match)) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for match status update outside permitted scope: userId={}, matchId={}",
                    currentUserId, match.getId());
            throw new EntityNotFoundException("Match not found");
        }

        MatchStatus matchStatus;
        try {
            matchStatus = MatchStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid match status: " + status);
        }

        match.setStatus(matchStatus);

        // Decrement suspensions if match is completed
        if (matchStatus == MatchStatus.COMPLETED) {
            // Byes and walkovers are complete without scores — their winner is recorded explicitly.
            if (!hasExplicitResult(match) && (match.getHomeScore() == null || match.getAwayScore() == null)) {
                throw new IllegalArgumentException("Cannot set status to COMPLETED without home and away scores.");
            }
            if (com.athleticaos.backend.rules.MatchStageRules.isKnockoutMatch(match) && !hasExplicitResult(match)) {
                if (match.getHomeScore() != null && match.getAwayScore() != null && match.getHomeScore().equals(match.getAwayScore())) {
                    if (match.getDecidedBy() == null && match.getWinnerTeam() == null) {
                        throw new IllegalArgumentException("Level knockout matches must be decided by a tie-breaker (first try, extra time, drop kicks, or coin toss).");
                    }
                }
            }
            suspensionService.decrementSuspensions(match);
        }

        deriveWinnerAndResultType(match);

        Match updatedMatch = matchRepository.save(match);
        triggerAutoProgression(updatedMatch);
        return mapToResponse(updatedMatch);
    }

    @Override
    @Transactional
    public MatchResponse recordUnplayedResult(UUID id, com.athleticaos.backend.enums.MatchResultType resultType,
            UUID winnerTeamId, HttpServletRequest httpRequest) {
        if (id == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        if (resultType == null || resultType == com.athleticaos.backend.enums.MatchResultType.NORMAL) {
            throw new IllegalArgumentException(
                    "Result type must be WALKOVER or BYE. Use the normal score update for a played match.");
        }

        Match match = matchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + id));

        if (match.getTournament() == null || !accessScopeService.isTournamentInScope(match.getTournament())) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for match unplayed result outside organiser scope: userId={}, matchId={}",
                    currentUserId, match.getId());
            throw new EntityNotFoundException("Match not found");
        }

        Team winner = resolveUnplayedWinner(match, resultType, winnerTeamId);

        match.setResultType(resultType);
        match.setWinnerTeam(winner);
        match.setStatus(MatchStatus.COMPLETED);

        if (resultType == com.athleticaos.backend.enums.MatchResultType.WALKOVER) {
            // World Rugby awards a forfeited match to the non-offending side as a set scoreline
            // rather than leaving it blank, and standings count it. Without a score the result
            // displayed as 0-0 everywhere with no way to tell who had won.
            boolean homeWon = match.getHomeTeam() != null && winner.getId().equals(match.getHomeTeam().getId());
            match.setHomeScore(homeWon ? WALKOVER_WINNING_SCORE : WALKOVER_LOSING_SCORE);
            match.setAwayScore(homeWon ? WALKOVER_LOSING_SCORE : WALKOVER_WINNING_SCORE);
        }
        // A bye keeps null scores: there was no opponent, so there is no result to record.

        Match updatedMatch = matchRepository.save(match);
        auditLogger.logMatchUpdated(updatedMatch, httpRequest);
        triggerAutoProgression(updatedMatch);
        return mapToResponse(updatedMatch);
    }

    /**
     * Scoreline awarded for a walkover, following the World Rugby convention of 28-0 to the
     * non-offending side. Byes are not scored — they have no opponent.
     */
    private static final int WALKOVER_WINNING_SCORE = 28;
    private static final int WALKOVER_LOSING_SCORE = 0;

    private Team resolveUnplayedWinner(Match match, com.athleticaos.backend.enums.MatchResultType resultType,
            UUID winnerTeamId) {
        Team home = match.getHomeTeam();
        Team away = match.getAwayTeam();

        if (resultType == com.athleticaos.backend.enums.MatchResultType.BYE) {
            // A bye has exactly one team; the winner is whoever is present.
            if (home != null && away != null) {
                throw new IllegalArgumentException(
                        "This match has two teams, so it cannot be a bye. Record it as a walkover instead.");
            }
            Team present = home != null ? home : away;
            if (present == null) {
                throw new IllegalArgumentException("Cannot mark an empty match as a bye - neither slot has a team.");
            }
            return present;
        }

        // WALKOVER: both sides are known, so the winner must be named explicitly.
        if (winnerTeamId == null) {
            throw new IllegalArgumentException("A walkover needs the winning team to be specified.");
        }
        if (home != null && home.getId().equals(winnerTeamId)) {
            return home;
        }
        if (away != null && away.getId().equals(winnerTeamId)) {
            return away;
        }
        throw new IllegalArgumentException("The winning team must be one of the two teams in this match.");
    }

    @Override
    @Transactional
    public MatchResponse decideLevelKnockout(UUID matchId,
            com.athleticaos.backend.dtos.match.DecideLevelKnockoutRequest request,
            HttpServletRequest httpRequest) {
        if (matchId == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        if (request == null || request.getMethod() == null) {
            throw new IllegalArgumentException("Method must not be null");
        }

        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + matchId));

        if (!accessScopeService.canWriteMatch(match)) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for match decide-level outside permitted scope: userId={}, matchId={}",
                    currentUserId, match.getId());
            throw new EntityNotFoundException("Match not found");
        }

        if (!com.athleticaos.backend.rules.MatchStageRules.isKnockoutMatch(match)) {
            throw new IllegalArgumentException("Tie-break decision can only be applied to knockout matches.");
        }

        Team home = match.getHomeTeam();
        Team away = match.getAwayTeam();
        if (home == null || away == null) {
            throw new IllegalArgumentException("Cannot decide tie-break on a match without both teams assigned.");
        }

        UUID winnerId = request.getWinnerTeamId();
        String method = request.getMethod().trim().toUpperCase(java.util.Locale.ROOT);
        if ("JOINT_WINNERS".equals(method)) {
            if (match.getTournament() == null || !accessScopeService.isTournamentInScope(match.getTournament())) {
                throw new EntityNotFoundException("Match not found");
            }
            if (!com.athleticaos.backend.rules.MatchStageRules.isTerminalFinal(match)) {
                throw new IllegalArgumentException("Joint winners are only allowed for a final with no onward matches.");
            }
            if (match.getStatus() == MatchStatus.CANCELLED || match.getStatus() == MatchStatus.SCHEDULED
                    || hasExplicitResult(match) || home.getId().equals(away.getId())
                    || match.getHomeScore() == null || match.getHomeScore() < 0
                    || !match.getHomeScore().equals(match.getAwayScore())) {
                throw new IllegalArgumentException("Joint winners require a played final with level scores.");
            }
            if (winnerId != null) {
                throw new IllegalArgumentException("Joint winners cannot select a single winner.");
            }
            boolean wasCompleted = match.getStatus() == MatchStatus.COMPLETED;
            match.setDecidedBy("JOINT_WINNERS");
            match.setWinnerTeam(null);
            match.setDropKicksHome(null);
            match.setDropKicksAway(null);
            match.setResultType(MatchResultType.NORMAL);
            match.setStatus(MatchStatus.COMPLETED);
            if (!wasCompleted) suspensionService.decrementSuspensions(match);
            Match saved = matchRepository.save(match);
            auditLogger.logMatchJointWinners(saved, httpRequest);
            // Both teams share the terminal result; neither is routed as a single winner/loser.
            return mapToResponse(saved);
        }
        if (winnerId == null) {
            throw new IllegalArgumentException("Winner team ID is required for a single-winner decision.");
        }
        if (!winnerId.equals(home.getId()) && !winnerId.equals(away.getId())) {
            throw new IllegalArgumentException("Winner team must be one of the two competing teams.");
        }
        Team winner = winnerId.equals(home.getId()) ? home : away;

        int hScore = match.getHomeScore() != null ? match.getHomeScore() : 0;
        int aScore = match.getAwayScore() != null ? match.getAwayScore() : 0;

        Tournament tournament = match.getTournament();
        UUID categoryId = match.getCategory() != null ? match.getCategory().getId()
                : (match.getStage() != null && match.getStage().getCategory() != null
                        ? match.getStage().getCategory().getId() : null);
        TournamentFormatConfig catConfig = tournament != null ? tournament.getFormatConfig(categoryId) : null;
        TournamentFormatConfig tourConfig = tournament != null ? tournament.getFormatConfig(null) : null;
        String configuredSetting = com.athleticaos.backend.rules.KnockoutTieBreakResolver.resolveTieBreaker(catConfig, tourConfig);

        switch (method) {
            case "FIRST_TRY" -> {
                if (hScore != aScore) {
                    throw new IllegalArgumentException("First try decision requires scores to be level.");
                }
                if (!"FIRST_TRY".equalsIgnoreCase(configuredSetting)) {
                    throw new IllegalArgumentException("First try decision is not allowed for this category format.");
                }
                match.setDecidedBy("FIRST_TRY");
                match.setWinnerTeam(winner);
                match.setDropKicksHome(null);
                match.setDropKicksAway(null);
            }
            case "EXTRA_TIME" -> {
                if (hScore == aScore) {
                    throw new IllegalArgumentException("Extra time golden score requires scores to no longer be level.");
                }
                Team scoreWinner = hScore > aScore ? home : away;
                if (!winner.getId().equals(scoreWinner.getId())) {
                    throw new IllegalArgumentException("Winner must be the team ahead on score after extra time.");
                }
                match.setDecidedBy("EXTRA_TIME");
                match.setWinnerTeam(scoreWinner);
                match.setDropKicksHome(null);
                match.setDropKicksAway(null);
            }
            case "DROP_KICKS" -> {
                if (hScore != aScore) {
                    throw new IllegalArgumentException("Drop kicks decision requires scores to be level.");
                }
                Integer dkH = request.getDropKicksHome();
                Integer dkA = request.getDropKicksAway();
                if (dkH == null || dkA == null) {
                    throw new IllegalArgumentException("Drop kick tallies must be provided for both teams.");
                }
                if (dkH < 0 || dkH > 20 || dkA < 0 || dkA > 20) {
                    throw new IllegalArgumentException("Drop kick tallies must be between 0 and 20.");
                }
                if (dkH.equals(dkA)) {
                    throw new IllegalArgumentException("Drop kick tallies cannot be equal. Winner's tally must be strictly higher.");
                }
                Team dkWinner = dkH > dkA ? home : away;
                if (!winner.getId().equals(dkWinner.getId())) {
                    throw new IllegalArgumentException("Winner must be the team with the higher drop kick tally.");
                }
                match.setDecidedBy("DROP_KICKS");
                match.setDropKicksHome(dkH);
                match.setDropKicksAway(dkA);
                match.setWinnerTeam(winner);
            }
            case "COIN_TOSS" -> {
                if (hScore != aScore) {
                    throw new IllegalArgumentException("Coin toss decision requires scores to be level.");
                }
                Integer dkH = request.getDropKicksHome();
                Integer dkA = request.getDropKicksAway();
                if (dkH != null && dkA != null && !dkH.equals(dkA)) {
                    throw new IllegalArgumentException("Coin toss cannot override an unequal drop kick tally.");
                }
                match.setDecidedBy("COIN_TOSS");
                if (dkH != null && dkA != null) {
                    match.setDropKicksHome(dkH);
                    match.setDropKicksAway(dkA);
                } else {
                    match.setDropKicksHome(null);
                    match.setDropKicksAway(null);
                }
                match.setWinnerTeam(winner);
            }
            default -> throw new IllegalArgumentException("Unknown tie-break method: " + method);
        }

        // "Decide level match" can run on a match that was already completed (scores typed in
        // earlier); its suspensions were counted down then, so only count them down once.
        boolean wasCompleted = match.getStatus() == MatchStatus.COMPLETED;
        match.setStatus(MatchStatus.COMPLETED);
        if (!wasCompleted) {
            suspensionService.decrementSuspensions(match);
        }
        Match updatedMatch = matchRepository.save(match);
        auditLogger.logMatchUpdated(updatedMatch, httpRequest);
        triggerAutoProgression(updatedMatch);
        return mapToResponse(updatedMatch);
    }

    @Override
    @Transactional(readOnly = true)
    public com.athleticaos.backend.dtos.match.FirstTrySuggestionResponse getFirstTrySuggestion(UUID matchId) {
        if (matchId == null) {
            throw new IllegalArgumentException("Match ID must not be null");
        }
        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new EntityNotFoundException("Match not found with ID: " + matchId));

        List<com.athleticaos.backend.entities.MatchEvent> events = matchEventRepository.findByMatchId(matchId);
        List<com.athleticaos.backend.entities.MatchEvent> tryEvents = events.stream()
                .filter(e -> e.getEventType() == com.athleticaos.backend.enums.MatchEventType.TRY
                        || e.getEventType() == com.athleticaos.backend.enums.MatchEventType.PENALTY_TRY
                        || e.getEventType() == com.athleticaos.backend.enums.MatchEventType.SUPER_TRY)
                .sorted(java.util.Comparator.comparing(
                                (com.athleticaos.backend.entities.MatchEvent e) -> e.getMinute(),
                                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                        .thenComparing(
                                (com.athleticaos.backend.entities.MatchEvent e) -> e.getCreatedAt(),
                                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .toList();

        if (tryEvents.isEmpty()) {
            return com.athleticaos.backend.dtos.match.FirstTrySuggestionResponse.builder()
                    .hasTryEvents(false)
                    .build();
        }

        com.athleticaos.backend.entities.MatchEvent first = tryEvents.get(0);
        return com.athleticaos.backend.dtos.match.FirstTrySuggestionResponse.builder()
                .hasTryEvents(true)
                .suggestedWinnerTeamId(first.getTeam() != null ? first.getTeam().getId() : null)
                .suggestedWinnerTeamName(first.getTeam() != null ? first.getTeam().getName() : null)
                .minute(first.getMinute())
                .eventType(first.getEventType().name())
                .build();
    }

    @Override
    @Transactional
    public int applyByesForTournament(UUID tournamentId) {
        if (tournamentId == null) {
            throw new IllegalArgumentException("Tournament ID must not be null");
        }

        List<Match> candidates = matchRepository.findByTournamentId(tournamentId).stream()
                .filter(m -> m.getStage() != null && Boolean.TRUE.equals(m.getStage().getIsKnockoutStage()))
                .filter(m -> m.getStatus() == MatchStatus.SCHEDULED)
                // Exactly one side filled: two teams is a real match, neither is simply undecided.
                .filter(m -> (m.getHomeTeam() == null) != (m.getAwayTeam() == null))
                .toList();

        int applied = 0;
        for (Match match : candidates) {
            String emptySlot = match.getHomeTeam() == null ? "HOME" : "AWAY";
            if (hasPendingFeeder(match, emptySlot)) {
                // Still waiting on an earlier result, so the slot is undecided, not empty.
                continue;
            }

            Team present = match.getHomeTeam() != null ? match.getHomeTeam() : match.getAwayTeam();
            match.setResultType(com.athleticaos.backend.enums.MatchResultType.BYE);
            match.setWinnerTeam(present);
            match.setStatus(MatchStatus.COMPLETED);
            Match saved = matchRepository.save(match);
            triggerAutoProgression(saved);
            applied++;
        }

        log.info("Applied {} bye(s) for tournament {}", applied, tournamentId);
        return applied;
    }

    /**
     * A slot can be filled by a fixed team or fed from an earlier match, but not both — the
     * two would contradict each other as soon as that earlier match finished.
     */
    private void rejectContradictorySlot(String slotLabel, UUID teamId, UUID fromWinnerId, UUID fromLoserId) {
        if (teamId != null && (fromWinnerId != null || fromLoserId != null)) {
            throw new IllegalArgumentException(slotLabel
                    + " cannot be both a specific team and fed from another match. Choose one.");
        }
        if (fromWinnerId != null && fromLoserId != null) {
            throw new IllegalArgumentException(slotLabel
                    + " cannot be fed by both the winner and the loser of a match. Choose one.");
        }
    }

    /**
     * Label for a slot fed from an earlier match, matching the wording the bracket generator
     * uses ("Winner MATCH-CODE") so a manually rewired slot reads the same as a generated one.
     *
     * The stored text carries the feeder's match CODE, never its number: numbers run per venue and
     * an organiser can renumber a tournament at any time, which would leave stored text pointing at
     * a different match. VenueUtils.formatFeederPlaceholder renders the current number, and the
     * feeder's venue when it differs, at display time.
     */

    private String feederPlaceholder(String outcome, Match feeder) {
        String code = feeder.getMatchCode() != null ? feeder.getMatchCode() : "match";
        String label = outcome + " " + code;
        return label.length() > 255 ? label.substring(0, 255) : label;
    }

    /**
     * Finds the match that feeds one slot of this match, if any. Two indexed lookups on the link
     * columns, so resolving a single match's labels costs far less than loading its tournament.
     */
    private Match findFeederForSlot(Match match, String slot) {
        if (match.getId() == null) {
            return null;
        }
        List<Match> byWinner = matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(match.getId(), slot);
        if (!byWinner.isEmpty()) {
            return byWinner.get(0);
        }
        List<Match> byLoser = matchRepository.findByNextMatchIdForLoserAndLoserSlot(match.getId(), slot);
        return byLoser.isEmpty() ? null : byLoser.get(0);
    }

    /** Byes and walkovers are decided by an explicit winner rather than by scores. */
    private boolean hasExplicitResult(Match match) {
        return match.getResultType() == MatchResultType.BYE
                || match.getResultType() == MatchResultType.WALKOVER;
    }

    /**
     * Automatically derives the winner and result type for completed matches, or clears
     * them if a match is moved out of COMPLETED status (unless it is an unplayed WALKOVER/BYE).
     */
    private void deriveWinnerAndResultType(Match match) {
        if (match == null || hasExplicitResult(match)) {
            return;
        }
        if ("JOINT_WINNERS".equals(match.getDecidedBy())) {
            match.setWinnerTeam(null);
            if (match.getStatus() == MatchStatus.COMPLETED && match.getHomeScore() != null
                    && match.getHomeScore().equals(match.getAwayScore())) {
                match.setResultType(MatchResultType.NORMAL);
                return;
            }
            match.setDecidedBy(null);
        }
        if (match.getStatus() == MatchStatus.COMPLETED) {
            if (match.getHomeScore() != null && match.getAwayScore() != null) {
                match.setResultType(MatchResultType.NORMAL);
                if (match.getHomeScore() > match.getAwayScore()) {
                    match.setWinnerTeam(match.getHomeTeam());
                } else if (match.getAwayScore() > match.getHomeScore()) {
                    match.setWinnerTeam(match.getAwayTeam());
                } else if (match.getDecidedBy() != null && match.getWinnerTeam() != null) {
                    // Retain explicit tie-break winner for level match (FIRST_TRY, DROP_KICKS, COIN_TOSS)
                } else {
                    match.setWinnerTeam(null);
                }
            }
        } else {
            if (match.getResultType() == MatchResultType.NORMAL) {
                match.setResultType(null);
            }
            match.setWinnerTeam(null);
            match.setDecidedBy(null);
            match.setDropKicksHome(null);
            match.setDropKicksAway(null);
        }
    }

    /** True when another match is scheduled to feed the given slot, so it is not truly empty. */
    private boolean hasPendingFeeder(Match match, String slot) {
        List<Match> winnerFeeders = matchRepository.findByNextMatchIdForWinnerAndWinnerSlot(match.getId(), slot);
        if (winnerFeeders != null && !winnerFeeders.isEmpty()) {
            return true;
        }
        List<Match> loserFeeders = matchRepository.findByNextMatchIdForLoserAndLoserSlot(match.getId(), slot);
        return loserFeeders != null && !loserFeeders.isEmpty();
    }

    @Override
    @Transactional(readOnly = true)
    public OperationsDashboardDTO getOperationsDashboard() {
        // Reuse getAllMatches to ensure we only count accessible matches
        List<MatchResponse> allMatches = getAllMatches();

        long live = 0;
        long pending = 0;
        long completed = 0;
        List<MatchValidationDTO> attentionRequired = new java.util.ArrayList<>();

        java.time.LocalDateTime now = java.time.LocalDateTime.now();

        for (MatchResponse m : allMatches) {
            String status = m.getStatus();
            if ("LIVE".equalsIgnoreCase(status) || "ONGOING".equalsIgnoreCase(status)) {
                live++;
            } else if ("COMPLETED".equalsIgnoreCase(status)) {
                completed++;
            } else {
                pending++;
                // Check if overdue (Scheduled but in the past)
                if ("SCHEDULED".equalsIgnoreCase(status) && m.getMatchDate() != null) {
                    java.time.LocalDateTime startDateTime = m.getMatchDate().atTime(
                            m.getKickOffTime() != null ? m.getKickOffTime() : java.time.LocalTime.MIN);

                    if (startDateTime.isBefore(now)) {
                        attentionRequired.add(MatchValidationDTO.builder()
                                .matchId(m.getId())
                                .matchCode(m.getMatchCode())
                                .homeTeamName(m.getHomeTeamName())
                                .awayTeamName(m.getAwayTeamName())
                                .issues(java.util.Collections.singletonList("Match is SCHEDULED but past start time."))
                                .build());
                    }
                }
            }
        }

        return OperationsDashboardDTO.builder()
                .totalMatches(allMatches.size())
                .liveMatches(live)
                .pendingMatches(pending)
                .completedMatches(completed)
                .attentionRequired(attentionRequired)
                .build();
    }

    /**
     * Schedules auto-progression to run AFTER the current transaction commits.
     * 
     * This is critical for PostgreSQL: if progression logic fails with a SQL error
     * (e.g., constraint violation, NPE during query), PostgreSQL marks the entire
     * transaction as aborted. A Java try-catch cannot heal the DB transaction state,
     * so all subsequent SQL in the same transaction would fail with:
     * "ERROR: current transaction is aborted, commands ignored until end of transaction block"
     * 
     * By deferring to afterCommit, the match update always succeeds, and progression
     * failures are isolated in their own transaction.
     */
    private void triggerAutoProgression(Match match) {
        if (match == null || match.getStatus() != MatchStatus.COMPLETED
                || "JOINT_WINNERS".equals(match.getDecidedBy())) {
            return;
        }

        com.athleticaos.backend.entities.TournamentStage stage = match.getStage();
        if (stage == null) {
            return;
        }

        // Capture IDs before afterCommit (entities may be detached after commit)
        final UUID matchId = match.getId();
        // A pool match that explicitly feeds a bracket must progress its winner too, so treat
        // "has an outgoing link" the same as "is in a knockout stage". Keying off the stage alone
        // left such winners stranded until someone noticed.
        final boolean isRoundRobin = Boolean.TRUE.equals(stage.getIsRoundRobin());
        final boolean isKnockout = !isRoundRobin && (Boolean.TRUE.equals(stage.getIsKnockoutStage())
                || match.getNextMatchIdForWinner() != null
                || match.getNextMatchIdForLoser() != null);
        final UUID tournamentId = match.getTournament() != null ? match.getTournament().getId() : null;
        final boolean isPoolMatch = !isRoundRobin && (Boolean.TRUE.equals(stage.getIsGroupStage()) || !isKnockout);
        final UUID categoryId = stage.getCategory() != null ? stage.getCategory().getId() : null;

        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }

        org.springframework.transaction.support.TransactionSynchronizationManager
                .registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        performAutoProgression(matchId, isKnockout, isPoolMatch, tournamentId, categoryId);
                    }
                });
    }

    /**
     * Executes the actual auto-progression logic. Runs inside a new transaction (REQUIRES_NEW)
     * isolated from the committed match update, so that progression changes are committed
     * independently and failures do not affect the match update.
     */
    private void performAutoProgression(UUID matchId, boolean isKnockout, boolean isPoolMatch,
            UUID tournamentId, UUID categoryId) {
        TransactionTemplate txTemplate = getTransactionTemplate();

        if (isKnockout) {
            log.info("Triggering auto-progression for knockout match {}", matchId);
            try {
                txTemplate.executeWithoutResult(status -> progressionService.processMatchCompletion(matchId));
            } catch (Exception e) {
                log.error("Failed to auto-progress knockout match {}", matchId, e);
            }
        }
        if (isPoolMatch && tournamentId != null) {
            // Seed this match's own category as soon as its pools are finished. Waiting for every
            // pool in the tournament left early-finishing categories unseeded while their
            // knockouts were already due (JRC 2026: U11 pools end Sat 09:45, knockouts 11:12,
            // but the last Girls pool match is at 16:30).
            log.info("Checking whether pools are complete for category {} of tournament {}", categoryId, tournamentId);
            try {
                txTemplate.executeWithoutResult(status -> bracketService.seedCategoryIfPoolsComplete(tournamentId, categoryId));
            } catch (Exception e) {
                log.error("Failed to auto-seed category {} of tournament {}", categoryId, tournamentId, e);
            }
        }
    }

    @Override
    @Transactional
    public com.athleticaos.backend.dtos.match.MatchRenumberResponse renumberMatches(
            UUID tournamentId, boolean dryRun, HttpServletRequest httpRequest) {
        if (dryRun) {
            tournamentRepository.findById(tournamentId)
                    .orElseThrow(() -> new EntityNotFoundException("Tournament not found: " + tournamentId));
        } else {
            tournamentRepository.findByIdForUpdate(tournamentId)
                    .orElseThrow(() -> new EntityNotFoundException("Tournament not found: " + tournamentId));
        }

        List<Match> matches = matchRepository.findByTournamentId(tournamentId);
        int totalMatches = matches.size();

        // Index original positions to preserve relative order of unscheduled or tied matches
        Map<UUID, Integer> originalOrder = new java.util.HashMap<>();
        for (int i = 0; i < matches.size(); i++) {
            originalOrder.put(matches.get(i).getId(), i);
        }

        Map<UUID, String> venueNames = venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId).stream()
                .collect(Collectors.toMap(TournamentVenue::getId, TournamentVenue::getName, (a, b) -> a));

        // Group non-deleted matches by venue_id (null represents unassigned / Venue TBC)
        Map<UUID, List<Match>> groups = new java.util.LinkedHashMap<>();
        for (Match match : matches) {
            groups.computeIfAbsent(match.getVenueId(), k -> new java.util.ArrayList<>()).add(match);
        }

        List<com.athleticaos.backend.dtos.match.MatchRenumberResponse.MatchRenumberChange> changes = new java.util.ArrayList<>();
        List<com.athleticaos.backend.dtos.match.MatchRenumberResponse.VenueBreakdown> breakdown = new java.util.ArrayList<>();
        Map<Match, Integer> targetNumbers = new java.util.IdentityHashMap<>();

        for (Map.Entry<UUID, List<Match>> entry : groups.entrySet()) {
            UUID venueId = entry.getKey();
            List<Match> groupMatches = entry.getValue();

            // Order within group: scheduled matches first by date, then kick-off time, then current matchNumber tie-break.
            // Unscheduled matches come last, keeping their current relative order.
            groupMatches.sort((m1, m2) -> {
                boolean m1Scheduled = m1.getMatchDate() != null && m1.getKickOffTime() != null;
                boolean m2Scheduled = m2.getMatchDate() != null && m2.getKickOffTime() != null;
                if (m1Scheduled && m2Scheduled) {
                    int c = m1.getMatchDate().compareTo(m2.getMatchDate());
                    if (c != 0) return c;
                    c = m1.getKickOffTime().compareTo(m2.getKickOffTime());
                    if (c != 0) return c;
                    // Pitch is an intentional secondary ordering: two matches can kick off at the
                    // same time at one venue on different pitches, and the printed schedule reads
                    // pitch by pitch. Matches with no pitch sort first.
                    String p1 = m1.getPitch() != null ? m1.getPitch().trim() : "";
                    String p2 = m2.getPitch() != null ? m2.getPitch().trim() : "";
                    c = p1.compareToIgnoreCase(p2);
                    if (c != 0) return c;
                    Integer n1 = m1.getMatchNumber();
                    Integer n2 = m2.getMatchNumber();
                    if (n1 != null && n2 != null) {
                        c = n1.compareTo(n2);
                        if (c != 0) return c;
                    } else if (n1 != null) {
                        return -1;
                    } else if (n2 != null) {
                        return 1;
                    }
                    return Integer.compare(originalOrder.get(m1.getId()), originalOrder.get(m2.getId()));
                } else if (m1Scheduled) {
                    return -1;
                } else if (m2Scheduled) {
                    return 1;
                } else {
                    return Integer.compare(originalOrder.get(m1.getId()), originalOrder.get(m2.getId()));
                }
            });

            // Derive a user-facing label for the venue
            String displayVenue = venueId != null
                    ? venueNames.getOrDefault(venueId, groupMatches.isEmpty() ? "Unknown" : (groupMatches.get(0).getVenue() != null ? groupMatches.get(0).getVenue() : "Venue"))
                    : "Unassigned";
            breakdown.add(com.athleticaos.backend.dtos.match.MatchRenumberResponse.VenueBreakdown.builder()
                    .venueId(venueId)
                    .venueName(displayVenue)
                    .venue(displayVenue)
                    .matchCount(groupMatches.size())
                    .build());

            for (int i = 0; i < groupMatches.size(); i++) {
                Match m = groupMatches.get(i);
                int targetNumber = i + 1;
                if (m.getMatchNumber() == null || m.getMatchNumber() != targetNumber) {
                    changes.add(com.athleticaos.backend.dtos.match.MatchRenumberResponse.MatchRenumberChange.builder()
                            .matchId(m.getId())
                            .venueId(venueId)
                            .venueName(displayVenue)
                            .venue(m.getVenue() != null ? m.getVenue() : displayVenue)
                            .currentNumber(m.getMatchNumber())
                            .newNumber(targetNumber)
                            .build());
                    targetNumbers.put(m, targetNumber);
                }
            }
        }

        if (!dryRun && !changes.isEmpty()) {
            // Two phases are required due to the unique index uq_matches_tournament_venue_match_number
            // on (tournament_id, venue, match_number). Because PostgreSQL unique indexes are checked
            // immediately, in-place permutations or reassignment of numbers within the same venue group
            // would cause unique constraint violations. In Phase 1, all matches changing numbers are
            // temporarily moved to numbers above the tournament's maximum existing match number and flushed.
            // In Phase 2, the final sequential numbers (1..K) are safely applied and flushed.
            int maxExisting = matches.stream()
                    .map(Match::getMatchNumber)
                    .filter(java.util.Objects::nonNull)
                    .max(Integer::compareTo)
                    .orElse(0);

            int tempOffset = maxExisting + 1;
            for (Match m : targetNumbers.keySet()) {
                m.setMatchNumber(tempOffset++);
                matchRepository.save(m);
            }
            matchRepository.flush();

            for (Map.Entry<Match, Integer> entry : targetNumbers.entrySet()) {
                Match m = entry.getKey();
                m.setMatchNumber(entry.getValue());
                matchRepository.save(m);
            }
            matchRepository.flush();

            auditLogger.logMatchesRenumbered(tournamentId, changes.size(), httpRequest);
        }

        return com.athleticaos.backend.dtos.match.MatchRenumberResponse.builder()
                .matchesTotal(totalMatches)
                .matchesChanged(changes.size())
                .changes(changes)
                .venueBreakdown(breakdown)
                .build();
    }
}
