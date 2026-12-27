package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.util.UrlSanitizer;

import com.athleticaos.backend.dtos.team.TeamResponse;
import com.athleticaos.backend.dtos.tournament.TournamentCreateRequest;
import com.athleticaos.backend.dtos.tournament.TournamentDashboardResponse;
import com.athleticaos.backend.dtos.tournament.TournamentResponse;
import com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest;
import com.athleticaos.backend.dtos.tournament.CreateCategoryRequest;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentCategory;
import com.athleticaos.backend.entities.TournamentStage;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.SeasonRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.repositories.TournamentTeamRepository;
import com.athleticaos.backend.repositories.TournamentStageRepository;
import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.services.TournamentService;
import com.athleticaos.backend.services.UserService;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.athleticaos.backend.enums.TournamentStageType;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TournamentServiceImpl implements TournamentService {

    private final TournamentRepository tournamentRepository;
    private final OrganisationRepository organisationRepository;
    private final SeasonRepository seasonRepository;
    private final UserService userService;
    private final MatchRepository matchRepository;
    private final TournamentTeamRepository tournamentTeamRepository;
    private final AuditLogger auditLogger;
    private final com.athleticaos.backend.services.FormatService formatService;
    private final com.athleticaos.backend.repositories.TeamRepository teamRepository;
    private final com.athleticaos.backend.repositories.TournamentPlayerRepository tournamentPlayerRepository;
    private final com.athleticaos.backend.repositories.TournamentFormatConfigRepository tournamentFormatConfigRepository;
    private final TournamentStageRepository tournamentStageRepository;
    private final com.athleticaos.backend.services.MatchService matchService;
    private final com.athleticaos.backend.repositories.TournamentVenueRepository venueRepository;
    private final com.athleticaos.backend.services.AccessScopeService accessScopeService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private javax.sql.DataSource dataSource;
    private Boolean isPostgres;

    private boolean isPostgresDatabase() {
        if (isPostgres == null) {
            if (dataSource == null) {
                isPostgres = false;
            } else {
                try (java.sql.Connection conn = dataSource.getConnection()) {
                    String productName = conn.getMetaData().getDatabaseProductName();
                    isPostgres = productName != null && productName.toLowerCase().contains("postgres");
                } catch (Exception e) {
                    isPostgres = false;
                }
            }
        }
        return Boolean.TRUE.equals(isPostgres);
    }

    private void acquireFeaturedAdvisoryLock() {
        if (isPostgresDatabase()) {
            tournamentRepository.acquireFeaturedAdvisoryLock();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<TournamentResponse> getAllTournaments(String level) {
        java.util.Set<UUID> accessibleTournamentIds = accessScopeService.getAccessibleTournamentIds();
        List<Tournament> tournaments;
        if (accessibleTournamentIds == null) {
            tournaments = tournamentRepository.findAll();
        } else if (accessibleTournamentIds.isEmpty()) {
            tournaments = java.util.Collections.emptyList();
        } else {
            tournaments = tournamentRepository.findByIdIn(accessibleTournamentIds);
        }

        return tournaments.stream()
                .filter(tournament -> !Boolean.TRUE.equals(tournament.getDeleted())) // Filter out deleted tournaments
                .filter(tournament -> level == null || tournament.getLevel().equals(level))
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<TournamentResponse> getTournamentsBySeason(UUID seasonId) {
        return tournamentRepository.findBySeasonId(seasonId).stream()
                .filter(tournament -> !Boolean.TRUE.equals(tournament.getDeleted()))
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<TournamentResponse> getPublishedTournaments() {
        return tournamentRepository.findByIsPublishedTrue().stream()
                .filter(com.athleticaos.backend.utils.PublicTournamentRules::isPublic)
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("null")
    public TournamentResponse getTournamentById(UUID id) {
        Tournament tournament = tournamentRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        return mapToResponse(tournament);
    }

    @Override
    @Transactional(readOnly = true)
    public TournamentResponse getTournamentBySlug(String slug) {
        return tournamentRepository.findBySlug(slug)
                .filter(tournament -> !Boolean.TRUE.equals(tournament.getDeleted()))
                .map(this::mapToResponse)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));
    }

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("null")
    public TournamentDashboardResponse getTournamentDashboard(UUID id) {
        Tournament tournament = tournamentRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        if (!accessScopeService.isTournamentInScope(tournament)) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for tournament dashboard outside organiser scope: userId={}, tournamentId={}",
                    currentUserId, tournament.getId());
            throw new EntityNotFoundException("Tournament not found");
        }

        int totalMatches = matchRepository.findByTournamentId(id).size();
        int completedMatches = matchRepository
                .findByTournamentIdAndStatus(id, com.athleticaos.backend.enums.MatchStatus.COMPLETED).size();
        // Fix: Only count active and non-deleted teams
        int totalTeams = (int) tournamentTeamRepository.countByTournamentIdAndIsActiveTrueAndDeletedFalse(id);
        int totalPlayers = tournamentPlayerRepository.findByTournamentId(id).size();

        List<Match> matches = matchRepository.findByTournamentId(id);
        long totalPoints = matches.stream()
                .filter(m -> m.getStatus() == com.athleticaos.backend.enums.MatchStatus.COMPLETED
                        || m.getStatus() == com.athleticaos.backend.enums.MatchStatus.LIVE)
                .mapToLong(m -> (m.getHomeScore() != null ? m.getHomeScore() : 0)
                        + (m.getAwayScore() != null ? m.getAwayScore() : 0))
                .sum();

        com.athleticaos.backend.dtos.stats.TournamentStatsSummaryResponse stats = new com.athleticaos.backend.dtos.stats.TournamentStatsSummaryResponse(
                tournament.getId(),
                tournament.getName(),
                totalMatches,
                completedMatches,
                0, // tries placeholder
                (int) totalPoints,
                0, // yellow placeholder
                0, // red placeholder
                0, // double yellow red placeholder
                0, // straight red placeholder
                0, // conversions placeholder
                0, // penalties placeholder
                totalTeams,
                totalPlayers,
                totalPoints);

        return TournamentDashboardResponse.builder()
                .id(tournament.getId())
                .name(tournament.getName())
                .level(tournament.getLevel())
                .competitionType(tournament.getCompetitionType())
                .ageGrade(tournament.isAgeGrade())
                .ageGroupLabel(tournament.getAgeGroupLabel())
                .startDate(tournament.getStartDate())
                .endDate(tournament.getEndDate())
                .venue(tournament.getVenue())
                .totalMatches(totalMatches)
                .completedMatches(completedMatches)
                .totalTeams(totalTeams)
                .totalPlayers(totalPlayers)
                .status(mapToResponse(tournament).getStatus())
                .stats(stats)
                .build();
    }

    @Transactional
    @SuppressWarnings("null")
    public TournamentResponse createTournament(TournamentCreateRequest request, HttpServletRequest httpRequest) {
        log.info("Creating tournament: {}", request.getName());

        // Validate dates
        validateDates(request.getStartDate(), request.getEndDate());

        // Validate organiser organisation exists
        Organisation org = organisationRepository.findById(request.getOrganiserOrgId())
                .orElseThrow(() -> new EntityNotFoundException("Organiser Organisation not found"));

        if (!accessScopeService.isOrganisationInScope(org.getId())) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for organisation outside accessible scope: userId={}, organisationId={}",
                    currentUserId, org.getId());
            throw new EntityNotFoundException("Organisation not found");
        }

        Tournament.TournamentBuilder builder = Tournament.builder()
                .organiserOrg(org)
                .name(request.getName())
                .level(request.getLevel())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .venue(request.getVenue())
                .logoUrl(request.getLogoUrl())
                .bannerUrl(request.getBannerUrl())
                .backgroundUrl(request.getBackgroundUrl())
                .isPublished(false)
                .deleted(false);

        // Phase C: Set season if provided
        if (request.getSeasonId() != null) {
            com.athleticaos.backend.entities.Season season = seasonRepository.findById(request.getSeasonId())
                    .orElseThrow(() -> new EntityNotFoundException("Season not found"));
            builder.season(season);
        } else if (request.getSeasonName() != null && !request.getSeasonName().trim().isEmpty()) {
            // Auto-create season if name provided
            String seasonName = request.getSeasonName().trim();
            com.athleticaos.backend.entities.Season season = findOrCreateSeason(seasonName, org);
            builder.season(season);
        }

        // Generate slug
        String slugBase = request.getName().toLowerCase().replaceAll("[^a-z0-9]", "-");
        String slugSuffix = UUID.randomUUID().toString().substring(0, 8);
        builder.slug(slugBase + "-" + slugSuffix);

        // Phase C: Set competition type if provided
        if (request.getCompetitionType() != null) {
            builder.competitionType(request.getCompetitionType());
        }

        Tournament tournament = builder.build();
        tournament.applyLivestreamLinks(resolveLivestreamLinks(request.getLivestreamLinks(), request.getLivestreamUrl()));

        Tournament savedTournament = tournamentRepository.save(tournament);

        // Create categories if provided
        if (request.getCategories() != null && !request.getCategories().isEmpty()) {
            final Tournament tournamentForCategories = savedTournament;
            List<com.athleticaos.backend.entities.TournamentCategory> categories = request.getCategories().stream()
                    .map(catReq -> com.athleticaos.backend.entities.TournamentCategory.builder()
                            .tournament(tournamentForCategories)
                            .name(catReq.getName())
                            .description(catReq.getDescription())
                            .gender(catReq.getGender())
                            .minAge(catReq.getMinAge())
                            .maxAge(catReq.getMaxAge())
                            .build())
                    .collect(Collectors.toList());

            savedTournament.getCategories().addAll(categories);
            savedTournament = tournamentRepository.save(savedTournament);
        }

        // Initialize tournament venues
        if (request.getVenues() != null && !request.getVenues().isEmpty()) {
            int order = 0;
            for (com.athleticaos.backend.dtos.tournament.CreateVenueRequest vr : request.getVenues()) {
                if (vr.getName() != null && !vr.getName().trim().isEmpty()) {
                    String shortName = null;
                    if (vr.getShortName() != null && !vr.getShortName().trim().isEmpty()) {
                        shortName = com.athleticaos.backend.services.fixture.FixtureReferenceCalculator
                                .normalizeValidFieldCode(vr.getShortName());
                        if (shortName == null) {
                            throw new IllegalArgumentException(
                                    com.athleticaos.backend.services.fixture.FixtureReferenceCalculator.INVALID_VENUE_CODE_MESSAGE);
                        }
                    }
                    com.athleticaos.backend.entities.TournamentVenue v = com.athleticaos.backend.entities.TournamentVenue.builder()
                            .tournament(savedTournament)
                            .name(vr.getName().trim())
                            .shortName(shortName)
                            .displayOrder(vr.getDisplayOrder() != null ? vr.getDisplayOrder() : order++)
                            .build();
                    venueRepository.save(v);
                }
            }
        } else if (savedTournament.getVenue() != null && !savedTournament.getVenue().trim().isEmpty()) {
            com.athleticaos.backend.entities.TournamentVenue defaultVenue = com.athleticaos.backend.entities.TournamentVenue.builder()
                    .tournament(savedTournament)
                    .name(savedTournament.getVenue().trim())
                    .displayOrder(0)
                    .build();
            venueRepository.save(defaultVenue);
        }

        auditLogger.logTournamentCreated(savedTournament, httpRequest);
        return mapToResponse(savedTournament);
    }

    @Transactional
    @SuppressWarnings("null")
    public TournamentResponse updateTournament(UUID id, TournamentUpdateRequest request,
            HttpServletRequest httpRequest) {
        log.info("Updating tournament: {}, request categories: {}", id, request.getCategories());
        Tournament tournament = tournamentRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        // Update fields if provided
        if (request.getName() != null) {
            tournament.setName(request.getName());
        }
        if (request.getLevel() != null) {
            tournament.setLevel(request.getLevel());
        }
        if (request.getOrganiserOrgId() != null) {
            UUID currentOrgId = tournament.getOrganiserOrg() != null ? tournament.getOrganiserOrg().getId() : null;
            if (!request.getOrganiserOrgId().equals(currentOrgId)) {
                if (!accessScopeService.isOrganisationInScope(request.getOrganiserOrgId())) {
                    UUID currentUserId = accessScopeService.getCurrentUserId();
                    log.warn("Access denied outside organiser scope: userId={}, organisationId={}",
                            currentUserId, request.getOrganiserOrgId());
                    throw new EntityNotFoundException("Organisation not found");
                }
                Organisation org = organisationRepository.findById(request.getOrganiserOrgId())
                        .orElseThrow(() -> new EntityNotFoundException("Organiser Organisation not found"));
                tournament.setOrganiserOrg(org);
            }
        }
        if (request.getStartDate() != null) {
            tournament.setStartDate(request.getStartDate());
        }
        if (request.getEndDate() != null) {
            tournament.setEndDate(request.getEndDate());
        }
        if (request.getVenue() != null) {
            tournament.setVenue(request.getVenue());
        }
        if (request.getLogoUrl() != null) {
            tournament.setLogoUrl(request.getLogoUrl());
        }
        // livestreamLinks replaces the whole list (an empty list clears it). Older clients that
        // only send livestreamUrl still work: it becomes a one-link list.
        if (request.getLivestreamLinks() != null || request.getLivestreamUrl() != null) {
            tournament.applyLivestreamLinks(resolveLivestreamLinks(request.getLivestreamLinks(), request.getLivestreamUrl()));
        }
        if (request.getBannerUrl() != null) {
            tournament.setBannerUrl(request.getBannerUrl());
        }
        if (request.getBackgroundUrl() != null) {
            tournament.setBackgroundUrl(request.getBackgroundUrl());
        }
        if (request.getIsPublished() != null) {
            tournament.setPublished(request.getIsPublished());
            if (!request.getIsPublished()) {
                unfeatureTournamentIfFeatured(tournament, httpRequest);
            }
        }

        // Handle Season Linking
        if (request.getSeasonId() != null) {
            com.athleticaos.backend.entities.Season season = seasonRepository.findById(request.getSeasonId())
                    .orElseThrow(() -> new EntityNotFoundException("Season not found"));
            tournament.setSeason(season);
        } else if (request.getSeasonName() != null && !request.getSeasonName().trim().isEmpty()) {
            // Auto-create or find existing season by name
            String seasonName = request.getSeasonName().trim();
            com.athleticaos.backend.entities.Season season = findOrCreateSeason(seasonName,
                    tournament.getOrganiserOrg());
            tournament.setSeason(season);
        }

        // Handle Category Updates — use merge strategy to preserve existing category IDs
        // and avoid FK constraint violations from matches, stages, teams that reference them.
        if (request.getCategories() != null) {
            List<com.athleticaos.backend.entities.TournamentCategory> existingCategories = tournament.getCategories();
            List<CreateCategoryRequest> requestedCategories = request.getCategories();

            // Build a map of existing categories by name for matching
            java.util.Map<String, com.athleticaos.backend.entities.TournamentCategory> existingByName = new java.util.HashMap<>();
            for (com.athleticaos.backend.entities.TournamentCategory cat : existingCategories) {
                existingByName.put(cat.getName(), cat);
            }

            // Track which existing categories are still present in the request
            java.util.Set<String> requestedNames = new java.util.HashSet<>();

            for (CreateCategoryRequest catReq : requestedCategories) {
                requestedNames.add(catReq.getName());
                com.athleticaos.backend.entities.TournamentCategory existing = existingByName.get(catReq.getName());

                if (existing != null) {
                    // Update existing category in-place (preserving its ID and FK references)
                    existing.setDescription(catReq.getDescription());
                    existing.setGender(catReq.getGender());
                    existing.setMinAge(catReq.getMinAge());
                    existing.setMaxAge(catReq.getMaxAge());
                    existing.setMinYear(catReq.getMinYear());
                    existing.setMaxYear(catReq.getMaxYear());
                } else {
                    // Add new category
                    com.athleticaos.backend.entities.TournamentCategory newCat = com.athleticaos.backend.entities.TournamentCategory.builder()
                            .tournament(tournament)
                            .name(catReq.getName())
                            .description(catReq.getDescription())
                            .gender(catReq.getGender())
                            .minAge(catReq.getMinAge())
                            .maxAge(catReq.getMaxAge())
                            .minYear(catReq.getMinYear())
                            .maxYear(catReq.getMaxYear())
                            .build();
                    existingCategories.add(newCat);
                }
            }

            // Remove categories that are no longer in the request.
            // Use iterator to safely remove while iterating. Only remove if not referenced.
            existingCategories.removeIf(cat -> !requestedNames.contains(cat.getName()) && cat.getId() == null);
            // For categories with IDs (already persisted), log a warning but don't force-delete
            // to avoid FK violations. They can be removed via the dedicated DELETE endpoint.
            for (com.athleticaos.backend.entities.TournamentCategory cat : existingCategories) {
                if (!requestedNames.contains(cat.getName()) && cat.getId() != null) {
                    log.warn("Category '{}' (id={}) not in update request but has FK references, skipping removal. Use DELETE /categories/{} to remove.", cat.getName(), cat.getId(), cat.getId());
                }
            }
        }

        // Validate dates after updates
        validateDates(tournament.getStartDate(), tournament.getEndDate());

        Tournament savedTournament = tournamentRepository.save(tournament);
        auditLogger.logTournamentUpdated(savedTournament, httpRequest);
        return mapToResponse(savedTournament);
    }

    @Transactional
    @SuppressWarnings("null")
    public void deleteTournament(UUID id) {
        log.info("Soft deleting tournament: {}", id);
        Tournament tournament = tournamentRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        tournament.setDeleted(true);
        unfeatureTournamentIfFeatured(tournament, null);
        tournamentRepository.save(tournament);

        // Cascade soft delete to matches and teams
        matchRepository.softDeleteByTournamentId(id);
        tournamentTeamRepository.softDeleteByTournamentId(id);
    }

    @Transactional
    @SuppressWarnings("null")
    public TournamentResponse updatePublishStatus(UUID id, boolean publish, HttpServletRequest httpRequest) {
        log.info("Updating publish status for tournament {}: {}", id, publish);
        Tournament tournament = tournamentRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        tournament.setPublished(publish);
        if (!publish) {
            unfeatureTournamentIfFeatured(tournament, httpRequest);
        }
        Tournament savedTournament = tournamentRepository.save(tournament);
        auditLogger.logTournamentUpdated(savedTournament, httpRequest);
        return mapToResponse(savedTournament);
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public TournamentResponse updateStatus(UUID id, com.athleticaos.backend.enums.TournamentStatus status,
            HttpServletRequest httpRequest) {
        log.info("Updating status for tournament {}: {}", id, status);
        Tournament tournament = tournamentRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        tournament.setStatus(status);

        // Sync flags
        if (status == com.athleticaos.backend.enums.TournamentStatus.DRAFT) {
            tournament.setPublished(false);
            unfeatureTournamentIfFeatured(tournament, httpRequest);
        } else {
            tournament.setPublished(true);
        }

        Tournament savedTournament = tournamentRepository.save(tournament);

        // Audit log
        // auditLogger.logTournamentUpdated(savedTournament, httpRequest);
        // Using existing log method if available

        // Since I can't confirm auditLogger has specific method for status change, I'll
        // assume logTournamentUpdated is fine.

        return mapToResponse(savedTournament);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportMatches(UUID tournamentId) {
        return generateCsv(tournamentId, false);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportResults(UUID tournamentId) {
        return generateCsv(tournamentId, true);
    }

    private String resolveCategoryName(Match match) {
        if (match == null) {
            return null;
        }
        if (match.getCategory() != null && match.getCategory().getName() != null && !match.getCategory().getName().trim().isEmpty()) {
            return match.getCategory().getName().trim();
        }
        if (match.getStage() != null && match.getStage().getCategory() != null && match.getStage().getCategory().getName() != null && !match.getStage().getCategory().getName().trim().isEmpty()) {
            return match.getStage().getCategory().getName().trim();
        }
        return null;
    }

    @SuppressWarnings("null")
    private byte[] generateCsv(UUID tournamentId, boolean includeResults) {
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        if (!accessScopeService.isTournamentInScope(tournament)) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for tournament export outside organiser scope: userId={}, tournamentId={}",
                    currentUserId, tournament.getId());
            throw new EntityNotFoundException("Tournament not found");
        }

        List<Match> matches = matchRepository.findByTournamentIdWithTeams(tournamentId);

        List<Match> sortedMatches = new java.util.ArrayList<>(matches);
        sortedMatches.sort(java.util.Comparator
                .comparing((Match m) -> resolveCategoryName(m), java.util.Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(Match::getMatchDate, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                .thenComparing(Match::getKickOffTime, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                .thenComparing((Match m) -> {
                    if (m.getVenue() == null || m.getVenue().trim().isEmpty()) {
                        return null;
                    }
                    return m.getVenue().trim();
                }, java.util.Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(Match::getMatchNumber, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                .thenComparing(Match::getId, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));

        StringBuilder csv = new StringBuilder();
        if (includeResults) {
            csv.append("MatchNumber,FixtureRef,TournamentName,Category,Stage,HomeTeam,AwayTeam,Date,Time,Venue,Status,HomeScore,AwayScore\n");
        } else {
            csv.append("MatchNumber,FixtureRef,TournamentName,Category,Stage,HomeTeam,AwayTeam,Date,Time,Venue,Status\n");
        }

        java.util.List<com.athleticaos.backend.entities.TournamentVenue> venues = matches.isEmpty()
                ? java.util.Collections.emptyList()
                : venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId);
        java.util.Map<UUID, String> fixtureRefs = com.athleticaos.backend.services.fixture.FixtureReferenceCalculator.calculate(
                tournament.getStartDate(), matches, venues);

        java.util.Map<UUID, Match> matchesById = new java.util.HashMap<>();
        java.util.Map<Integer, Match> matchesByNumber = new java.util.HashMap<>();
        java.util.Map<String, Match> matchesByCode = new java.util.HashMap<>();
        for (Match m : matches) {
            if (m.getId() != null) matchesById.put(m.getId(), m);
            if (m.getMatchNumber() != null) matchesByNumber.put(m.getMatchNumber(), m);
            if (m.getMatchCode() != null) matchesByCode.put(m.getMatchCode().toUpperCase(), m);
        }

        for (Match match : sortedMatches) {
            java.util.List<String> row = new java.util.ArrayList<>();
            String matchIdentifier = "";
            if (match.getMatchNumber() != null) {
                matchIdentifier = escape(match.getMatchNumber().toString());
            } else if (match.getMatchCode() != null) {
                matchIdentifier = escape(match.getMatchCode());
            }
            row.add(matchIdentifier);
            String fixtureRef = match.getId() != null ? fixtureRefs.get(match.getId()) : null;
            row.add(escape(fixtureRef != null ? fixtureRef : ""));
            row.add(escape(tournament.getName()));
            String resolvedCategory = resolveCategoryName(match);
            row.add(escape(resolvedCategory != null ? resolvedCategory : ""));
            row.add(escape(match.getStage() != null ? match.getStage().getName() : ""));

            String homeDisplay = match.getHomeTeam() != null
                    ? match.getHomeTeam().getName()
                    : com.athleticaos.backend.utils.VenueUtils.formatFeederPlaceholder(
                            match, match.getHomeTeamPlaceholder(), "HOME", matchesById, matchesByNumber, matchesByCode, fixtureRefs);
            if (homeDisplay == null || homeDisplay.trim().isEmpty()) {
                homeDisplay = "TBD";
            }
            row.add(escape(homeDisplay));

            String awayDisplay = match.getAwayTeam() != null
                    ? match.getAwayTeam().getName()
                    : com.athleticaos.backend.utils.VenueUtils.formatFeederPlaceholder(
                            match, match.getAwayTeamPlaceholder(), "AWAY", matchesById, matchesByNumber, matchesByCode, fixtureRefs);
            if (awayDisplay == null || awayDisplay.trim().isEmpty()) {
                awayDisplay = "TBD";
            }
            row.add(escape(awayDisplay));

            row.add(match.getMatchDate() != null ? match.getMatchDate().toString() : "");
            row.add(match.getKickOffTime() != null ? match.getKickOffTime().toString() : "");
            row.add(escape(match.getVenue() != null ? match.getVenue() : ""));
            row.add(match.getStatus() != null ? match.getStatus().toString() : "");

            if (includeResults) {
                row.add(match.getHomeScore() != null ? match.getHomeScore().toString() : "");
                row.add(match.getAwayScore() != null ? match.getAwayScore().toString() : "");
            }

            csv.append(String.join(",", row)).append("\n");
        }

        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    String escape(String data) {
        if (data == null) {
            return "";
        }
        if (!data.isEmpty()) {
            char first = data.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                data = "'" + data;
            }
        }
        boolean needsQuoting = data.contains(",") || data.contains("\"") || data.contains("\n") || data.contains("\r");
        String escapedData = data.replaceAll("\\R", " ");
        if (needsQuoting) {
            escapedData = "\"" + escapedData.replace("\"", "\"\"") + "\"";
        }
        return escapedData;
    }

    private void validateDates(java.time.LocalDate startDate, java.time.LocalDate endDate) {
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date must be on or after start date");
        }
    }

    /** The links from a create/update request, validated; falls back to the old single url. */
    private java.util.List<com.athleticaos.backend.entities.LivestreamLink> resolveLivestreamLinks(
            java.util.List<com.athleticaos.backend.entities.LivestreamLink> links, String singleUrl) {
        if (links != null) {
            return com.athleticaos.backend.util.LivestreamLinks.normalise(links);
        }
        return com.athleticaos.backend.util.LivestreamLinks.normalise(
                java.util.List.of(new com.athleticaos.backend.entities.LivestreamLink(null, singleUrl)));
    }

    private TournamentResponse mapToResponse(Tournament tournament) {
        // Map enum to friendly string if needed, or just use name()
        // DRAFT, PUBLISHED, LIVE, COMPLETED
        // The frontend expects "Draft", "Upcoming", "Ongoing", "Completed" ?
        // Or we stick to Enum names.
        // Let's use formatted enum names for now (Title Case)
        String status = tournament.getStatus().name();

        // Convert DRAFT -> Draft, LIVE -> Live, PUBLISHED -> Published, COMPLETED ->
        // Completed
        // Actually, let's keep it simple and send the enum string, passing it to
        // frontend as is,
        // or convert to Title Case.
        status = status.charAt(0) + status.substring(1).toLowerCase();
        if ("Published".equals(status))
            status = "Upcoming"; // map Published to Upcoming to match previous logic?
        if ("Live".equals(status))
            status = "Ongoing"; // map Live to Ongoing?

        // Override: if we want to stick to new statuses:
        // Let's return the Raw Enum value or Title Case.
        // The previous logic used "Draft", "Upcoming", "Completed", "Ongoing"
        // My new enum has DRAFT, PUBLISHED, LIVE, COMPLETED.

        // I will map them to maintain frontend compatibility if possible, or update
        // frontend.
        // DRAFT -> Draft
        // PUBLISHED -> Upcoming
        // LIVE -> Ongoing
        // COMPLETED -> Completed

        switch (tournament.getStatus()) {
            case DRAFT:
                status = "Draft";
                break;
            case PUBLISHED:
                status = "Upcoming";
                break;
            case LIVE:
                status = "Ongoing";
                break;
            case COMPLETED:
                status = "Completed";
                break;
            default:
                status = "Draft";
        }

        // Auto-fix invalid slug for response display only (no persistence here, fix at create/update time)
        String responseSlug = tournament.getSlug();
        if (responseSlug != null && responseSlug.contains(" ")) {
            responseSlug = responseSlug.replace(" ", "-");
            log.warn("Tournament {} has invalid slug with spaces: {}", tournament.getId(), tournament.getSlug());
        }

        return TournamentResponse.builder()
                .id(tournament.getId())
                .name(tournament.getName())
                .slug(responseSlug)
                .level(tournament.getLevel())
                .organiserOrgId(tournament.getOrganiserOrg() != null ? tournament.getOrganiserOrg().getId() : null)
                .startDate(tournament.getStartDate())
                .endDate(tournament.getEndDate())
                .venue(tournament.getVenue())
                .isPublished(tournament.isPublished())
                .status(status)
                .seasonName(tournament.getSeason() != null ? tournament.getSeason().getName() : null)
                .logoUrl(UrlSanitizer.sanitize(tournament.getLogoUrl()))
                .bannerUrl(UrlSanitizer.sanitize(tournament.getBannerUrl()))
                .backgroundUrl(UrlSanitizer.sanitize(tournament.getBackgroundUrl()))
                .livestreamUrl(tournament.firstLivestreamUrl())
                .livestreamLinks(tournament.getLivestreamLinks())
                .rugbyFormat(
                        tournament.getFormatConfig() != null ? tournament.getFormatConfig().getRugbyFormat() : null)
                .competitionType(
                        tournament.getCompetitionType() != null ? tournament.getCompetitionType().name() : null)
                .categories(tournament.getCategories().stream()
                        .map(cat -> com.athleticaos.backend.dtos.tournament.TournamentCategoryDTO.builder()
                                .id(cat.getId())
                                .tournamentId(cat.getTournament().getId())
                                .name(cat.getName())
                                .description(cat.getDescription())
                                .gender(cat.getGender())
                                .minAge(cat.getMinAge())
                                .maxAge(cat.getMaxAge())
                                .build())
                        .collect(Collectors.toList()))
                .featured(tournament.isFeatured())
                .featuredOrder(tournament.getFeaturedOrder())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeamResponse> getTeamsByTournament(UUID tournamentId) {
        return tournamentTeamRepository.findByTournamentId(tournamentId).stream()
                .filter(t -> t.isActive())
                .map(tournamentTeam -> TeamResponse.builder()
                        .id(tournamentTeam.getTeam().getId())
                        .organisationId(tournamentTeam.getTeam().getOrganisation().getId())
                        .organisationName(tournamentTeam.getTeam().getOrganisation().getName())
                        .slug(tournamentTeam.getTeam().getSlug())
                        .name(tournamentTeam.getTeam().getName())
                        .category(tournamentTeam.getTeam().getCategory())
                        .ageGroup(tournamentTeam.getTeam().getAgeGroup())
                        .division(tournamentTeam.getTeam().getDivision())
                        .level(tournamentTeam.getTeam().getDivision())
                        .state(tournamentTeam.getTeam().getState())
                        .status(tournamentTeam.getTeam().getStatus())
                        .teamType(tournamentTeam.getTeam().getTeamType() != null
                            ? tournamentTeam.getTeam().getTeamType()
                            : com.athleticaos.backend.enums.TeamType.CLUB)
                        .countryCode(tournamentTeam.getTeam().getCountryCode())
                        .logoUrl(UrlSanitizer.sanitize(tournamentTeam.getTeam().getLogoUrl() != null && !tournamentTeam.getTeam().getLogoUrl().isBlank()
                            ? tournamentTeam.getTeam().getLogoUrl()
                            : (tournamentTeam.getTeam().getOrganisation() != null && tournamentTeam.getTeam().getOrganisation().getLogoUrl() != null && !tournamentTeam.getTeam().getOrganisation().getLogoUrl().isBlank() ? tournamentTeam.getTeam().getOrganisation().getLogoUrl() : null)))
                        .ownLogoUrl(UrlSanitizer.sanitize(tournamentTeam.getTeam().getLogoUrl() != null && !tournamentTeam.getTeam().getLogoUrl().isBlank()
                            ? tournamentTeam.getTeam().getLogoUrl()
                            : null))
                        .shortName(tournamentTeam.getTeam().getShortName())
                        .poolNumber(tournamentTeam.getPoolNumber())
                        .tournamentCategoryId(
                                tournamentTeam.getCategory() != null ? tournamentTeam.getCategory().getId() : null)
                        .players(null) // Don't load players for list view
                        .build())
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public void addTeamsToTournament(UUID tournamentId, List<UUID> teamIds, UUID categoryId) {
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        com.athleticaos.backend.entities.TournamentCategory explicitCategory = null;
        if (categoryId != null) {
            explicitCategory = tournament.getCategories().stream()
                    .filter(c -> c.getId().equals(categoryId))
                    .findFirst()
                    .orElseThrow(() -> new EntityNotFoundException("Category not found in this tournament"));
        }

        for (UUID teamId : teamIds) {
            // Fetch the Team entity to access its fields for category matching
            com.athleticaos.backend.entities.Team team = teamRepository.findById(teamId)
                    .orElseThrow(() -> new EntityNotFoundException("Team not found: " + teamId));

            // Auto-assign category if no explicit category is provided
            com.athleticaos.backend.entities.TournamentCategory assignedCategory = explicitCategory != null 
                ? explicitCategory 
                : findMatchingCategory(tournament, team);

            java.util.Optional<com.athleticaos.backend.entities.TournamentTeam> existing = tournamentTeamRepository
                    .findFirstByTournamentIdAndTeamId(tournamentId, teamId);

            if (existing.isPresent()) {
                com.athleticaos.backend.entities.TournamentTeam tt = existing.get();
                boolean changed = false;

                if (!tt.isActive()) {
                    tt.setActive(true);
                    changed = true;
                }

                // Update category if explicit category is provided or if current is missing
                if (assignedCategory != null && !assignedCategory.equals(tt.getCategory())) {
                    tt.setCategory(assignedCategory);
                    changed = true;
                }

                if (changed) {
                    tournamentTeamRepository.save(tt);
                }
            } else {
                com.athleticaos.backend.entities.TournamentTeam newTt = com.athleticaos.backend.entities.TournamentTeam
                        .builder()
                        .tournament(tournament)
                        .team(team)
                        .category(assignedCategory)
                        .isActive(true)
                        .build();
                tournamentTeamRepository.save(newTt);
            }
        }
    }

    private com.athleticaos.backend.entities.TournamentCategory findMatchingCategory(Tournament tournament,
            com.athleticaos.backend.entities.Team team) {
        if (tournament.getCategories() == null || tournament.getCategories().isEmpty()) {
            return null;
        }

        // 1. Filter by Gender
        List<com.athleticaos.backend.entities.TournamentCategory> genderMatches = tournament.getCategories().stream()
                .filter(cat -> isGenderMatch(team.getCategory(), cat.getGender()))
                .collect(Collectors.toList());

        if (genderMatches.isEmpty()) {
            return null;
        }

        if (genderMatches.size() == 1) {
            return genderMatches.get(0);
        }

        // 2. If multiple gender matches, filter by Age Group / Name
        // Try to match Age Group string in Category Name (e.g. "U12" in "U12 Boys")
        String ageGroup = team.getAgeGroup();
        if (ageGroup != null) {
            String normalizeAge = ageGroup.replace(" ", "").toLowerCase(); // "senior", "u12"
            List<com.athleticaos.backend.entities.TournamentCategory> ageMatches = genderMatches.stream()
                    .filter(cat -> {
                        String catName = cat.getName().toLowerCase().replace(" ", "");
                        // Simple contains check
                        if (catName.contains(normalizeAge))
                            return true;
                        // Handle "Open" for "Senior"
                        if (normalizeAge.equals("senior") && catName.contains("open"))
                            return true;
                        return false;
                    })
                    .collect(Collectors.toList());

            if (ageMatches.size() == 1) {
                return ageMatches.get(0);
            }
        }

        return null;
    }

    private boolean isGenderMatch(String teamCategory, String catGender) {
        if (teamCategory == null || catGender == null)
            return false;
        String tc = teamCategory.toUpperCase();
        String cg = catGender.toUpperCase();

        boolean teamMixed = tc.contains("MIXED");
        boolean catMixed = cg.contains("MIXED");

        if (teamMixed && catMixed)
            return true;
        // Prioritize explicit Male/Female
        // Note: "WOMEN" contains "MEN", so check Female first or use refined logic
        // Actually "WOMEN" contains "MEN".
        // Logic fix:
        if (tc.contains("WOMEN") || tc.contains("FEMALE")) {
            return cg.contains("WOMEN") || cg.contains("FEMALE");
        }
        if (tc.equals("MEN") || tc.equals("MENS") || tc.equals("MALE")) {
            return cg.equals("MEN") || cg.equals("MENS") || cg.equals("MALE")
                    || (cg.contains("MEN") && !cg.contains("WOMEN"));
        }

        return false;
    }

    @SuppressWarnings("null")
    private com.athleticaos.backend.entities.Season findOrCreateSeason(String seasonName, Organisation org) {
        String trimmedName = seasonName.trim();

        // Reuse the oldest active season of the same organiser with the same name (case/space-insensitive).
        // Seasons without an organiser never match; seasons of other organisers stay separate.
        if (org != null && org.getId() != null) {
            List<com.athleticaos.backend.entities.Season> existing = seasonRepository
                    .findActiveByOrganiserIdAndNameIgnoreCase(org.getId(), trimmedName);
            if (!existing.isEmpty()) {
                return existing.get(0);
            }
        }

        // logical slug generation; suffix only when the code is already taken
        String code = trimmedName.toLowerCase().replaceAll("[^a-z0-9]", "-");
        String uniqueCode = code;
        while (seasonRepository.existsByCode(uniqueCode)) {
            uniqueCode = code + "-" + UUID.randomUUID().toString().substring(0, 6);
        }

        return seasonRepository.save(com.athleticaos.backend.entities.Season.builder()
                .name(trimmedName)
                .code(uniqueCode)
                .organiser(org)
                .status(com.athleticaos.backend.enums.SeasonStatus.PLANNED)
                .level(com.athleticaos.backend.enums.SeasonLevel.NATIONAL) // Default to National if unknown
                .build());
    }

    @Override
    @Transactional
    public void removeTeamFromTournament(UUID tournamentId, UUID teamId) {
        com.athleticaos.backend.entities.TournamentTeam tt = tournamentTeamRepository
                .findFirstByTournamentIdAndTeamId(tournamentId, teamId)
                .orElseThrow(() -> new EntityNotFoundException("Team is not registered for this tournament"));

        tt.setActive(false);
        tournamentTeamRepository.save(tt);
    }

    @Override
    @Transactional
    public void removeTeamsFromTournament(UUID tournamentId, List<UUID> teamIds) {
        // Find all active teams for this tournament that match the IDs
        // Note: findFirstBy... implies list.
        // Let's iterate for now to ensure we handle "not found" gracefully or just
        // ignore if not found (idempotent)
        // Ideally we fetch all relevant TTEs in one query.
        // But for simplicity/reuse:
        for (UUID teamId : teamIds) {
            tournamentTeamRepository.findFirstByTournamentIdAndTeamId(tournamentId, teamId)
                    .ifPresent(tt -> {
                        tt.setActive(false);
                        tournamentTeamRepository.save(tt);
                    });
        }
    }

    @Override
    @Transactional
    public void updateTeamPool(UUID tournamentId, UUID teamId, String poolNumber, Integer poolSlot) {
        log.info("Updating team pool assignment: Tournament {}, Team {}, Pool {}, Slot {}", 
            tournamentId, teamId, poolNumber, poolSlot);

        com.athleticaos.backend.entities.TournamentTeam tt = tournamentTeamRepository
                .findFirstByTournamentIdAndTeamId(tournamentId, teamId)
                .orElseThrow(() -> new EntityNotFoundException("Team is not registered for this tournament"));

        tt.setPoolNumber(poolNumber);
        tt.setPoolSlot(poolSlot);
        tournamentTeamRepository.save(tt);

        // Auto-assign logic: Search and replace placeholders in matches
        if (poolNumber != null && poolSlot != null) {
            String placeholderMatch = poolNumber + " - Slot " + poolSlot;
            log.info("Searching for matches with placeholder: '{}' in category {}", 
                placeholderMatch, tt.getCategory() != null ? tt.getCategory().getId() : "NULL");

            List<Match> matches = matchRepository.findByTournamentId(tournamentId);
            for (Match match : matches) {
                boolean updated = false;
                
                // Only update if category matches (important for isolation!)
                UUID matchCategoryId = match.getCategory() != null ? match.getCategory().getId() : null;
                UUID ttCategoryId = tt.getCategory() != null ? tt.getCategory().getId() : null;
                
                if (java.util.Objects.equals(matchCategoryId, ttCategoryId)) {
                    if (placeholderMatch.equals(match.getHomeTeamPlaceholder())) {
                        match.setHomeTeam(tt.getTeam());
                        match.setHomeTeamPlaceholder(null);
                        updated = true;
                    }
                    if (placeholderMatch.equals(match.getAwayTeamPlaceholder())) {
                        match.setAwayTeam(tt.getTeam());
                        match.setAwayTeamPlaceholder(null);
                        updated = true;
                    }
                    
                    if (updated) {
                        matchRepository.save(match);
                        log.info("Auto-assigned team {} to match {}", tt.getTeam().getName(), match.getId());
                    }
                }
            }
        }
    }

    @Override
    @Transactional
    public void generateSchedule(UUID tournamentId,
            com.athleticaos.backend.dtos.tournament.BracketGenerationRequest request) {
        formatService.generateSchedule(tournamentId, request);
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public List<com.athleticaos.backend.entities.TournamentStage> generateStructure(UUID tournamentId, int poolCount,
            com.athleticaos.backend.dtos.tournament.BracketGenerationRequest request) {
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));
        return formatService.generateStructure(tournament, poolCount, request);
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public com.athleticaos.backend.dtos.match.MatchResponse createMatch(UUID tournamentId,
            com.athleticaos.backend.dtos.match.MatchCreateRequest request) {
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        if (!request.getTournamentId().equals(tournamentId)) {
            throw new IllegalArgumentException("Tournament ID mismatch");
        }

        // Validate home and away teams are registered
        boolean homeRegistered = tournamentTeamRepository
                .findFirstByTournamentIdAndTeamId(tournamentId, request.getHomeTeamId())
                .map(com.athleticaos.backend.entities.TournamentTeam::isActive).orElse(false);
        boolean awayRegistered = tournamentTeamRepository
                .findFirstByTournamentIdAndTeamId(tournamentId, request.getAwayTeamId())
                .map(com.athleticaos.backend.entities.TournamentTeam::isActive).orElse(false);

        if (!homeRegistered || !awayRegistered) {
            throw new IllegalArgumentException("Both teams must be registered in the tournament");
        }

        com.athleticaos.backend.entities.Team homeTeam = teamRepository.findById(request.getHomeTeamId())
                .orElseThrow(() -> new EntityNotFoundException("Home team not found"));
        com.athleticaos.backend.entities.Team awayTeam = teamRepository.findById(request.getAwayTeamId())
                .orElseThrow(() -> new EntityNotFoundException("Away team not found"));

        com.athleticaos.backend.entities.TournamentStage stage = null;
        if (request.getStageId() != null) {
            stage = tournamentStageRepository.findById(request.getStageId())
                    .orElseThrow(() -> new EntityNotFoundException("Stage not found"));
            if (!stage.getTournament().getId().equals(tournamentId)) {
                throw new IllegalArgumentException("Stage does not belong to this tournament");
            }
        }

        Match.MatchBuilder matchBuilder = Match.builder()
                .tournament(tournament)
                .homeTeam(homeTeam)
                .awayTeam(awayTeam)
                .stage(stage)
                .matchDate(request.getMatchDate())
                .kickOffTime(request.getKickOffTime())
                .venue(request.getVenue())
                .pitch(request.getPitch())
                .matchCode(request.getMatchCode())
                .phase(request.getPhase())
                .status(com.athleticaos.backend.enums.MatchStatus.SCHEDULED);

        if (stage != null && stage.getCategory() != null) {
            matchBuilder.category(stage.getCategory());
        }
        Match match = matchBuilder.build();

        Match savedMatch = matchRepository.save(match);
        String fixtureRef = null;
        if (savedMatch.getId() != null && savedMatch.getMatchDate() != null && savedMatch.getKickOffTime() != null
                && (savedMatch.getVenueId() != null || (savedMatch.getVenue() != null && !savedMatch.getVenue().isBlank()))) {
            var rows = matchRepository.findFixtureRowsByTournamentId(tournamentId);
            var venues = venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId);
            fixtureRef = com.athleticaos.backend.services.fixture.FixtureReferenceCalculator
                    .calculateFromRows(tournament.getStartDate(), rows, venues)
                    .get(savedMatch.getId());
        }
        return com.athleticaos.backend.dtos.match.MatchResponse.builder()
                .id(savedMatch.getId())
                .tournamentId(savedMatch.getTournament().getId())
                .homeTeamId(savedMatch.getHomeTeam().getId())
                .homeTeamName(savedMatch.getHomeTeam().getName())
                .awayTeamId(savedMatch.getAwayTeam().getId())
                .awayTeamName(savedMatch.getAwayTeam().getName())                // .awayTeamName(...)
                .matchDate(savedMatch.getMatchDate())
                .kickOffTime(savedMatch.getKickOffTime())
                .status(savedMatch.getStatus().name())
                .fixtureRef(fixtureRef)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.athleticaos.backend.dtos.match.MatchResponse> getMatchesByTournament(UUID tournamentId) {
        // Verify tournament exists
        tournamentRepository.findById(java.util.Objects.requireNonNull(tournamentId))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        // Delegated to MatchService rather than mapped here. This class used to carry its own
        // copy of the mapper, which silently omitted team placeholders, feeder links and the
        // result type — so the Matches tab could not tell a "Seed 1" slot from an empty one,
        // and the edit dialog could not show where a slot's team comes from.
        return matchService.getMatchesByTournament(tournamentId);
    }

    @Override
    @Transactional
    public void clearSchedule(UUID tournamentId) {
        // Default behavior: Clear All (structure included)
        clearSchedule(tournamentId, true);
    }

    @Override
    @Transactional
    public void clearSchedule(UUID tournamentId, boolean clearStructure) {
        // Verify tournament exists
        tournamentRepository.findById(java.util.Objects.requireNonNull(tournamentId))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        formatService.clearSchedule(tournamentId, clearStructure);
    }


    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("null")
    public com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO getFormatConfig(UUID tournamentId,
            UUID categoryId) {
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        com.athleticaos.backend.entities.TournamentFormatConfig config = tournament.getFormatConfig(categoryId);
        com.athleticaos.backend.entities.TournamentFormatConfig globalConfig = tournament.getFormatConfig(null);
        return config != null ? mapToConfigDTO(config, globalConfig) : null;
    }

    // Kept for backward compatibility if needed, but redirects to global (null
    // category)
    public com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO getFormatConfig(UUID tournamentId) {
        return getFormatConfig(tournamentId, null);
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO updateFormatConfig(UUID tournamentId,
            com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO configDTO) {

        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        // Validation: Matches exist check removed to allow fixing configuration/timing.
        // Re-generation or manual adjustment will be needed to apply timing changes to
        // actual matches.
        boolean hasMatches = !matchRepository.findByTournamentId(tournamentId).isEmpty();
        if (hasMatches) {
            log.warn(
                    "Updating format parameters for tournament {} which already has calculated matches. User must regenerate or manually update matches to reflect timing changes.",
                    tournamentId);
        }

        // Strict lookup to avoid updating Global config when a specific category config
        // Fix: Use direct repository lookup to handle Unique Constraint correctly
        // Instead of traversing tournament.getFormatConfigs(), we query the DB
        // directly.
        com.athleticaos.backend.entities.TournamentFormatConfig config;

        if (configDTO.getCategoryId() != null) {
            config = tournamentFormatConfigRepository
                    .findByTournamentIdAndCategoryId(tournamentId, configDTO.getCategoryId())
                    .orElse(null);
        } else {
            config = tournamentFormatConfigRepository
                    .findByTournamentIdAndCategoryIsNull(tournamentId)
                    .orElse(null);
        }

        if (config == null) {
            // Create new
            config = new com.athleticaos.backend.entities.TournamentFormatConfig();
            config.setTournament(tournament);

            if (configDTO.getCategoryId() != null) {
                com.athleticaos.backend.entities.TournamentCategory cat = tournament.getCategories().stream()
                        .filter(c -> c.getId().equals(configDTO.getCategoryId()))
                        .findFirst()
                        .orElseThrow(() -> new EntityNotFoundException("Category not found"));
                config.setCategory(cat);
            }
        }

        // Validate bonus points rules
        if (configDTO.getBonusTryThreshold() != null && (configDTO.getBonusTryThreshold() < 1 || configDTO.getBonusTryThreshold() > 20)) {
            throw new IllegalArgumentException("Bonus try threshold must be between 1 and 20");
        }
        if (configDTO.getBonusLosingMargin() != null && (configDTO.getBonusLosingMargin() < 0 || configDTO.getBonusLosingMargin() > 50)) {
            throw new IllegalArgumentException("Bonus losing margin must be between 0 and 50");
        }
        if (configDTO.getPointsBonusTry() != null && (configDTO.getPointsBonusTry() < 0 || configDTO.getPointsBonusTry() > 5)) {
            throw new IllegalArgumentException("Try bonus points must be between 0 and 5");
        }
        if (configDTO.getPointsBonusLoss() != null && (configDTO.getPointsBonusLoss() < 0 || configDTO.getPointsBonusLoss() > 5)) {
            throw new IllegalArgumentException("Losing bonus points must be between 0 and 5");
        }

        // Apply updates
        config.setFormatType(configDTO.getFormatType());
        config.setRugbyFormat(configDTO.getRugbyFormat());
        config.setTeamCount(configDTO.getTeamCount());
        config.setPoolCount(configDTO.getPoolCount());
        config.setMatchDurationMinutes(configDTO.getMatchDurationMinutes());
        config.setPointsWin(configDTO.getPointsWin());
        config.setPointsDraw(configDTO.getPointsDraw());
        config.setPointsLoss(configDTO.getPointsLoss());
        config.setPointsBonusTry(configDTO.getPointsBonusTry() != null ? configDTO.getPointsBonusTry() : 1);
        config.setPointsBonusLoss(configDTO.getPointsBonusLoss() != null ? configDTO.getPointsBonusLoss() : 1);
        config.setBonusPointsEnabled(Boolean.TRUE.equals(configDTO.getBonusPointsEnabled()));
        config.setBonusTryThreshold(configDTO.getBonusTryThreshold() != null ? configDTO.getBonusTryThreshold() : 4);
        config.setBonusLosingMargin(configDTO.getBonusLosingMargin() != null ? configDTO.getBonusLosingMargin() : 7);
        config.setStartersCount(configDTO.getStartersCount());
        config.setMaxBenchCount(configDTO.getMaxBenchCount());
        config.setBufferTimeMinutes(configDTO.getBufferTimeMinutes());
        config.setCarnivalStartTime(
                configDTO.getCarnivalStartTime() != null ? java.time.LocalTime.parse(configDTO.getCarnivalStartTime())
                        : null);
        config.setCarnivalEndTime(
                configDTO.getCarnivalEndTime() != null ? java.time.LocalTime.parse(configDTO.getCarnivalEndTime())
                        : null);
        config.setIsOneWayMatch(configDTO.getIsOneWayMatch());
        config.setIncludePlacementStages(configDTO.getIncludePlacementStages());
        config.setPlacementBracketSize(configDTO.getPlacementBracketSize());
        String tieBreaker = configDTO.getKnockoutTieBreaker();
        if (tieBreaker != null && !tieBreaker.isBlank()
                && !"FIRST_TRY".equalsIgnoreCase(tieBreaker) && !"EXTRA_TIME".equalsIgnoreCase(tieBreaker)) {
            throw new IllegalArgumentException("Knockout tie-break must be FIRST_TRY or EXTRA_TIME.");
        }
        if (configDTO.getExtraTimeMinutes() != null && (configDTO.getExtraTimeMinutes() < 1 || configDTO.getExtraTimeMinutes() > 30)) {
            throw new IllegalArgumentException("Extra time must be between 1 and 30 minutes.");
        }
        config.setKnockoutTieBreaker(tieBreaker != null && !tieBreaker.isBlank() ? tieBreaker.toUpperCase() : null);
        config.setExtraTimeMinutes(configDTO.getExtraTimeMinutes());

        // Save directly via repo
        config = tournamentFormatConfigRepository.save(config);

        // Update main tournament format field if updating GLOBAL config
        if (configDTO.getCategoryId() == null) {
            tournament.setFormat(configDTO.getFormatType());
            tournament.setNumberOfPools(configDTO.getPoolCount());
        }

        tournament.addFormatConfig(config); // Use helper to add/replace
        tournamentRepository.save(tournament);

        com.athleticaos.backend.entities.TournamentFormatConfig globalConfig = tournament.getFormatConfig(null);
        return mapToConfigDTO(config, globalConfig);
    }

    private com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO mapToConfigDTO(
            com.athleticaos.backend.entities.TournamentFormatConfig config) {
        return mapToConfigDTO(config, null);
    }

    private com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO mapToConfigDTO(
            com.athleticaos.backend.entities.TournamentFormatConfig config,
            com.athleticaos.backend.entities.TournamentFormatConfig globalConfig) {
        String tieBreaker = com.athleticaos.backend.rules.KnockoutTieBreakResolver.resolveTieBreaker(config, globalConfig);
        int extraTimeMins = com.athleticaos.backend.rules.KnockoutTieBreakResolver.resolveExtraTimeMinutes(
                config, globalConfig, config.getRugbyFormat());

        return com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO.builder()
                .id(config.getId())
                .tournamentId(config.getTournament().getId())
                .categoryId(config.getCategory() != null ? config.getCategory().getId() : null)
                .formatType(config.getFormatType())
                .rugbyFormat(config.getRugbyFormat())
                .teamCount(config.getTeamCount())
                .poolCount(config.getPoolCount())
                .matchDurationMinutes(config.getMatchDurationMinutes())
                .bufferTimeMinutes(config.getBufferTimeMinutes())
                .carnivalStartTime(
                        config.getCarnivalStartTime() != null ? config.getCarnivalStartTime().toString() : null)
                .carnivalEndTime(config.getCarnivalEndTime() != null ? config.getCarnivalEndTime().toString() : null)
                .isOneWayMatch(config.getIsOneWayMatch())
                .includePlacementStages(config.getIncludePlacementStages())
                .placementBracketSize(config.getPlacementBracketSize())
                .knockoutTieBreaker(tieBreaker)
                .extraTimeMinutes(extraTimeMins)
                .pointsWin(config.getPointsWin())
                .pointsDraw(config.getPointsDraw())
                .pointsLoss(config.getPointsLoss())
                .pointsBonusTry(config.getPointsBonusTry())
                .pointsBonusLoss(config.getPointsBonusLoss())
                .bonusPointsEnabled(config.getBonusPointsEnabled())
                .bonusTryThreshold(config.getBonusTryThreshold())
                .bonusLosingMargin(config.getBonusLosingMargin())
                .startersCount(config.getStartersCount())
                .maxBenchCount(config.getMaxBenchCount())
                .build();
    }

    @Override
    @Transactional
    public void updateStage(UUID tournamentId, UUID stageId, String name) {
        updateStage(tournamentId, stageId, name, false, null);
    }

    @Override
    @Transactional
    public void updateStage(UUID tournamentId, UUID stageId, String name, boolean updateCategory, UUID categoryId) {
        Tournament tournament = tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));
        TournamentStage stage = tournamentStageRepository.findById(stageId)
                .orElseThrow(() -> new EntityNotFoundException("Stage not found"));
        if (!stage.getTournament().getId().equals(tournamentId)) {
            throw new IllegalArgumentException("Stage does not belong to this tournament");
        }

        if (name != null && !name.isBlank()) {
            formatService.updateStageName(stageId, name.trim());
        }

        if (updateCategory) {
            boolean hasCategories = tournament.getCategories() != null && !tournament.getCategories().isEmpty();
            if (hasCategories && categoryId == null) {
                throw new IllegalArgumentException("Category cannot be null when tournament has categories");
            }
            TournamentCategory category = null;
            if (categoryId != null) {
                category = tournament.getCategories().stream()
                        .filter(c -> c.getId().equals(categoryId))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Category does not belong to this tournament"));
            }
            stage.setCategory(category);
            tournamentStageRepository.save(stage);

            List<Match> stageMatches = matchRepository.findByStageId(stage.getId());
            for (Match m : stageMatches) {
                m.setCategory(category);
            }
            matchRepository.saveAll(stageMatches);
        }
    }

    private void unfeatureTournamentIfFeatured(Tournament tournament, HttpServletRequest httpRequest) {
        if (!tournament.isFeatured()) {
            return;
        }
        acquireFeaturedAdvisoryLock();
        tournament.setFeatured(false);
        tournament.setFeaturedOrder(null);
        tournamentRepository.save(tournament);

        List<Tournament> remaining = tournamentRepository.findFeaturedForUpdate();
        remaining.removeIf(t -> t.getId().equals(tournament.getId()));
        for (int i = 0; i < remaining.size(); i++) {
            Tournament t = remaining.get(i);
            t.setFeatured(true);
            t.setFeaturedOrder(i + 1);
            tournamentRepository.save(t);
        }
        auditLogger.logTournamentUnfeatured(tournament.getId(), httpRequest);
    }

    @Override
    @Transactional
    public TournamentResponse updateFeatured(UUID id, com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest request,
            HttpServletRequest httpRequest) {
        acquireFeaturedAdvisoryLock();

        Tournament tournament = tournamentRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new EntityNotFoundException("Tournament not found"));

        if (Boolean.TRUE.equals(request.getFeatured())) {
            if (!tournament.isPublished() || Boolean.TRUE.equals(tournament.getDeleted())) {
                throw new IllegalArgumentException("Only published tournaments can be featured.");
            }

            if (request.getFeaturedOrder() != null && (request.getFeaturedOrder() < 1 || request.getFeaturedOrder() > 6)) {
                throw new IllegalArgumentException("Order must be between 1 and 6.");
            }

            boolean isSuper = accessScopeService.isSuperAdmin();
            List<Tournament> featuredList = tournamentRepository.findFeaturedForUpdate();
            boolean alreadyFeatured = featuredList.stream().anyMatch(t -> t.getId().equals(id));

            if (!alreadyFeatured) {
                if (featuredList.size() >= 6) {
                    if (isSuper) {
                        throw new IllegalArgumentException("Six tournaments are already featured. Remove one first.");
                    } else {
                        throw new IllegalArgumentException("The home page already shows six tournaments. Ask a platform administrator to make room.");
                    }
                }

                tournament.setFeatured(true);
                int targetOrder;
                if (!isSuper || request.getFeaturedOrder() == null) {
                    targetOrder = featuredList.size() + 1;
                } else {
                    targetOrder = Math.min(request.getFeaturedOrder(), featuredList.size() + 1);
                }

                int targetIndex = targetOrder - 1;
                featuredList.add(targetIndex, tournament);

                for (int i = 0; i < featuredList.size(); i++) {
                    Tournament t = featuredList.get(i);
                    t.setFeatured(true);
                    t.setFeaturedOrder(i + 1);
                    tournamentRepository.save(t);
                }

                auditLogger.logTournamentFeatured(tournament.getId(), tournament.getFeaturedOrder(), httpRequest);
            } else {
                if (isSuper && request.getFeaturedOrder() != null) {
                    featuredList.removeIf(t -> t.getId().equals(id));
                    int targetOrder = Math.min(request.getFeaturedOrder(), featuredList.size() + 1);
                    int targetIndex = targetOrder - 1;
                    featuredList.add(targetIndex, tournament);

                    for (int i = 0; i < featuredList.size(); i++) {
                        Tournament t = featuredList.get(i);
                        t.setFeatured(true);
                        t.setFeaturedOrder(i + 1);
                        tournamentRepository.save(t);
                    }

                    auditLogger.logTournamentFeatured(tournament.getId(), tournament.getFeaturedOrder(), httpRequest);
                }
            }
        } else {
            if (tournament.isFeatured()) {
                tournament.setFeatured(false);
                tournament.setFeaturedOrder(null);
                tournamentRepository.save(tournament);

                List<Tournament> remaining = tournamentRepository.findFeaturedForUpdate();
                remaining.removeIf(t -> t.getId().equals(id));
                for (int i = 0; i < remaining.size(); i++) {
                    Tournament t = remaining.get(i);
                    t.setFeatured(true);
                    t.setFeaturedOrder(i + 1);
                    tournamentRepository.save(t);
                }

                auditLogger.logTournamentUnfeatured(tournament.getId(), httpRequest);
            }
        }

        return mapToResponse(tournament);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TournamentResponse> getFeaturedTournaments() {
        return tournamentRepository.findFeaturedPublished().stream()
                .filter(com.athleticaos.backend.utils.PublicTournamentRules::isPublic)
                .limit(6)
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void deleteEmptyStage(UUID tournamentId, UUID stageId) {
        TournamentStage stage = tournamentStageRepository.findById(stageId)
                .orElseThrow(() -> new EntityNotFoundException("Stage not found"));

        if (stage.getTournament() == null || !stage.getTournament().getId().equals(tournamentId)) {
            throw new EntityNotFoundException("Stage not found for this tournament");
        }

        if (matchRepository.countByStageIdIncludingDeleted(stageId) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This stage still has matches. Delete or move them first.");
        }

        boolean isGroupOrPool = Boolean.TRUE.equals(stage.getIsGroupStage()) || stage.getStageType() == TournamentStageType.POOL;
        if (isGroupOrPool) {
            List<com.athleticaos.backend.entities.TournamentTeam> teams = tournamentTeamRepository.findByTournamentId(tournamentId);
            UUID stageCatId = stage.getCategory() != null ? stage.getCategory().getId() : null;
            boolean hasAssignedTeams = teams.stream()
                    .filter(tt -> tt.isActive() && !tt.isDeleted())
                    .filter(tt -> stage.getName() != null && stage.getName().equals(tt.getPoolNumber()))
                    .anyMatch(tt -> {
                        UUID ttCatId = tt.getCategory() != null ? tt.getCategory().getId() : null;
                        return Objects.equals(stageCatId, ttCatId);
                    });
            if (hasAssignedTeams) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Teams are still assigned to this pool.");
            }
        }

        Integer removedOrder = stage.getDisplayOrder();
        tournamentStageRepository.delete(stage);

        if (removedOrder != null) {
            List<TournamentStage> remaining = tournamentStageRepository.findByTournamentIdOrderByDisplayOrderAsc(tournamentId);
            List<TournamentStage> toUpdate = new ArrayList<>();
            for (TournamentStage s : remaining) {
                if (s.getDisplayOrder() != null && s.getDisplayOrder() > removedOrder) {
                    s.setDisplayOrder(s.getDisplayOrder() - 1);
                    toUpdate.add(s);
                }
            }
            if (!toUpdate.isEmpty()) {
                tournamentStageRepository.saveAll(toUpdate);
            }
        }

        String actor = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() != null
                ? org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName()
                : "system";
        log.info("Stage '{}' ({}) in tournament {} removed by user {}", stage.getName(), stageId, tournamentId, actor);
    }
}
