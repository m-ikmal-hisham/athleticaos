package com.athleticaos.backend.mappers;

import com.athleticaos.backend.dtos.match.MatchResponse;
import com.athleticaos.backend.dtos.public_api.PublicMatchFeedItemResponse;
import com.athleticaos.backend.dtos.public_api.PublicMatchSummaryResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.TournamentStage;
import com.athleticaos.backend.services.PublicLogoAssetToken;
import com.athleticaos.backend.services.PublicLogoClassificationService;
import com.athleticaos.backend.services.PublicLogoUrlResolver;
import com.athleticaos.backend.utils.URLUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
public class PublicMatchMapper {

    private final PublicLogoUrlResolver publicLogoUrlResolver;

    public PublicMatchMapper() {
        this(new PublicLogoUrlResolver());
    }

    public PublicMatchMapper(PublicLogoUrlResolver publicLogoUrlResolver) {
        this.publicLogoUrlResolver = publicLogoUrlResolver != null ? publicLogoUrlResolver : new PublicLogoUrlResolver();
    }

    @Autowired
    public PublicMatchMapper(org.springframework.beans.factory.ObjectProvider<PublicLogoUrlResolver> resolverProvider) {
        this.publicLogoUrlResolver = resolverProvider.getIfAvailable(PublicLogoUrlResolver::new);
    }

    /**
     * Maps a MatchResponse to PublicMatchSummaryResponse for tournament-specific endpoints.
     * Retains exact backwards compatibility byte-for-byte with existing responses.
     */
    public PublicMatchSummaryResponse mapToPublicMatchSummary(
            MatchResponse m,
            Map<UUID, TournamentStage> stageMap) {
        return mapToPublicMatchSummary(m, stageMap, Map.of());
    }

    public PublicMatchSummaryResponse mapToPublicMatchSummary(
            MatchResponse m,
            Map<UUID, TournamentStage> stageMap,
            Map<UUID, String> publicTeamLogoById) {
        String stageName = m.getPhase(); // Default to phase (legacy)
        Integer stageDisplayOrder = null;
        UUID stageIdVal = null;
        Boolean isRoundRobin = null;
        if (m.getStage() != null && m.getStage().getName() != null) {
            stageName = m.getStage().getName();
            try {
                UUID stageId = UUID.fromString(m.getStage().getId());
                stageIdVal = stageId;
                TournamentStage stageEntity = stageMap != null ? stageMap.get(stageId) : null;
                if (stageEntity != null) {
                    stageDisplayOrder = stageEntity.getDisplayOrder();
                    isRoundRobin = stageEntity.getIsRoundRobin();
                }
            } catch (Exception ignored) {
                // If stage ID is not valid, skip display order
            }
        }

        String homeLogoUrl = (m.getHomeTeamId() != null && publicTeamLogoById != null && publicTeamLogoById.containsKey(m.getHomeTeamId()))
                ? publicTeamLogoById.get(m.getHomeTeamId())
                : URLUtils.makeAbsolute(m.getHomeTeamLogoUrl());
        String awayLogoUrl = (m.getAwayTeamId() != null && publicTeamLogoById != null && publicTeamLogoById.containsKey(m.getAwayTeamId()))
                ? publicTeamLogoById.get(m.getAwayTeamId())
                : URLUtils.makeAbsolute(m.getAwayTeamLogoUrl());

        return PublicMatchSummaryResponse.builder()
                .id(m.getId())
                .code(m.getMatchCode())
                .homeTeamName(m.getHomeTeamName())
                .awayTeamName(m.getAwayTeamName())
                .homeTeamLogoUrl(homeLogoUrl)
                .awayTeamLogoUrl(awayLogoUrl)
                .homeTeamShortName(m.getHomeTeamShortName())
                .awayTeamShortName(m.getAwayTeamShortName())
                .homeScore(m.getHomeScore())
                .awayScore(m.getAwayScore())
                .matchDate(m.getMatchDate())
                .matchTime(m.getKickOffTime())
                .venueId(m.getVenueId())
                .venueName(m.getVenueName())
                .venue(m.getVenue())
                .status(m.getStatus())
                .resultType(m.getResultType())
                .decidedBy(m.getDecidedBy())
                .dropKicksHome(m.getDropKicksHome())
                .dropKicksAway(m.getDropKicksAway())
                .winnerTeamId(m.getWinnerTeamId())
                .homeTeamId(m.getHomeTeamId())
                .awayTeamId(m.getAwayTeamId())
                .stage(stageName)
                .stageId(stageIdVal)
                .isRoundRobin(isRoundRobin)
                .stageType(m.getStage() != null ? m.getStage().getStageType() : null)
                .stageDisplayOrder(stageDisplayOrder)
                .matchNumber(m.getMatchNumber())
                .fixtureRef(m.getFixtureRef())
                .build();
    }

    /**
     * Maps a Match entity directly to a PublicMatchFeedItemResponse for the public matches feed.
     * Implements feed-only defaults (e.g. placeholder fallback to "TBD", tournament branding, slugs).
     */
    public PublicMatchFeedItemResponse toFeedItem(Match m) {
        return toFeedItem(m, null);
    }

    public PublicMatchFeedItemResponse toFeedItem(Match m, String fixtureRef) {
        return toFeedItem(m, fixtureRef, null);
    }

    public PublicMatchFeedItemResponse toFeedItem(Match m, String fixtureRef, Boolean tournamentPublished) {
        String homeTeamName = null;
        String homeTeamSlug = null;
        String homeTeamShortName = null;
        String homeTeamLogo = null;
        if (m.getHomeTeam() != null) {
            homeTeamName = m.getHomeTeam().getName();
            homeTeamSlug = m.getHomeTeam().getSlug();
            homeTeamShortName = m.getHomeTeam().getShortName();
            var homeOrg = m.getHomeTeam().getOrganisation();
            homeTeamLogo = publicLogoUrlResolver.resolveTeamOrOrg(
                    m.getHomeTeam().getId(),
                    m.getHomeTeam().getLogoUrl(),
                    homeOrg != null ? homeOrg.getId() : null,
                    homeOrg != null ? homeOrg.getLogoUrl() : null);
        } else {
            homeTeamName = m.getHomeTeamPlaceholder() != null && !m.getHomeTeamPlaceholder().isBlank()
                    ? m.getHomeTeamPlaceholder()
                    : "TBD";
        }

        String awayTeamName = null;
        String awayTeamSlug = null;
        String awayTeamShortName = null;
        String awayTeamLogo = null;
        if (m.getAwayTeam() != null) {
            awayTeamName = m.getAwayTeam().getName();
            awayTeamSlug = m.getAwayTeam().getSlug();
            awayTeamShortName = m.getAwayTeam().getShortName();
            var awayOrg = m.getAwayTeam().getOrganisation();
            awayTeamLogo = publicLogoUrlResolver.resolveTeamOrOrg(
                    m.getAwayTeam().getId(),
                    m.getAwayTeam().getLogoUrl(),
                    awayOrg != null ? awayOrg.getId() : null,
                    awayOrg != null ? awayOrg.getLogoUrl() : null);
        } else {
            awayTeamName = m.getAwayTeamPlaceholder() != null && !m.getAwayTeamPlaceholder().isBlank()
                    ? m.getAwayTeamPlaceholder()
                    : "TBD";
        }

        String stageName = m.getStage() != null ? m.getStage().getName() : m.getPhase();
        String stageType = m.getStage() != null && m.getStage().getStageType() != null
                ? m.getStage().getStageType().name()
                : null;
        Integer stageDisplayOrder = m.getStage() != null ? m.getStage().getDisplayOrder() : null;

        String categoryName = null;
        if (m.getCategory() != null) {
            categoryName = m.getCategory().getName();
        } else if (m.getStage() != null && m.getStage().getCategory() != null) {
            categoryName = m.getStage().getCategory().getName();
        }

        UUID tournamentId = null;
        String tournamentName = null;
        String tournamentSlug = null;
        String tournamentLogoUrl = null;
        String tournamentStatus = null;
        String livestreamUrl = m.getLivestreamUrl();

        if (m.getTournament() != null) {
            tournamentId = m.getTournament().getId();
            tournamentName = m.getTournament().getName();
            tournamentSlug = m.getTournament().getSlug();
            tournamentLogoUrl = PublicLogoClassificationService.isTournamentPublicForLogo(m.getTournament())
                    ? publicLogoUrlResolver.resolve(
                            PublicLogoAssetToken.EntityType.TOURNAMENT,
                            m.getTournament().getId(),
                            m.getTournament().getLogoUrl())
                    : URLUtils.makeAbsolute(m.getTournament().getLogoUrl());
            if (m.getTournament().getStatus() != null) {
                tournamentStatus = m.getTournament().getStatus().name();
            }
            if ((livestreamUrl == null || livestreamUrl.isBlank()) && m.getTournament().firstLivestreamUrl() != null) {
                livestreamUrl = m.getTournament().firstLivestreamUrl();
            }
        }

        return PublicMatchFeedItemResponse.builder()
                .id(m.getId())
                .code(m.getMatchCode())
                .homeTeamName(homeTeamName)
                .awayTeamName(awayTeamName)
                .homeTeamLogoUrl(homeTeamLogo)
                .awayTeamLogoUrl(awayTeamLogo)
                .homeTeamShortName(homeTeamShortName)
                .awayTeamShortName(awayTeamShortName)
                .homeScore(m.getHomeScore())
                .awayScore(m.getAwayScore())
                .matchDate(m.getMatchDate())
                .matchTime(m.getKickOffTime())
                .venueId(m.getVenueId())
                .venueName(m.getVenueName())
                .venue(m.getVenue())
                .status(m.getStatus() != null ? m.getStatus().name() : null)
                .resultType(m.getResultType() != null ? m.getResultType().name() : null)
                .decidedBy(m.getDecidedBy())
                .dropKicksHome(m.getDropKicksHome())
                .dropKicksAway(m.getDropKicksAway())
                .winnerTeamId(m.getWinnerTeam() != null ? m.getWinnerTeam().getId() : null)
                .homeTeamId(m.getHomeTeam() != null ? m.getHomeTeam().getId() : null)
                .awayTeamId(m.getAwayTeam() != null ? m.getAwayTeam().getId() : null)
                .stage(stageName)
                .stageType(stageType)
                .stageDisplayOrder(stageDisplayOrder)
                .matchNumber(m.getMatchNumber())
                .fixtureRef(fixtureRef)
                .tournamentId(tournamentId)
                .tournamentName(tournamentName)
                .tournamentSlug(tournamentSlug)
                .tournamentLogoUrl(tournamentLogoUrl)
                .tournamentStatus(tournamentStatus)
                .tournamentPublished(tournamentPublished)
                .categoryName(categoryName)
                .homeTeamSlug(homeTeamSlug)
                .awayTeamSlug(awayTeamSlug)
                .livestreamUrl(livestreamUrl)
                .updatedAt(m.getUpdatedAt())
                .build();
    }
}
