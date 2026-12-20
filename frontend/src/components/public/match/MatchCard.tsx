import React from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { MapPin } from '@phosphor-icons/react';
import { PublicMatchSummary } from '@/api/public.api';
import { GlassCard } from '@/components/GlassCard';
import { LogoImage } from '@/components/public/LogoImage';
import { formatKickOff, formatTeamShortName } from '@/utils/formatters';
import { formatMatchLabel } from '@/utils/matchLabel';
import { MatchStatusBadge } from './MatchStatusBadge';

export interface MatchCardProps {
    match: PublicMatchSummary;
    compact?: boolean;
    footer?: React.ReactNode;
    className?: string;
    /** Override the link target (defaults to `/matches/${match.id}`). */
    to?: string;
    /** Card surface style for full variant (defaults to `'glass'`). */
    surface?: 'glass' | 'solid';
    /** Highlights the matching team side (home or away) when viewing a specific team's matches. */
    highlightTeamId?: string;
    /** Optional extra badges rendered at the start of the meta line (e.g. W/L/D chip, Not published tag). */
    metaExtra?: React.ReactNode;
}

export function MatchCard({
    match,
    compact = false,
    footer,
    className = '',
    to,
    surface = 'glass',
    highlightTeamId,
    metaExtra,
}: MatchCardProps) {
    const { t, i18n } = useTranslation(['calendar', 'common', 'match']);

    const hasScores = match.homeScore !== undefined && match.awayScore !== undefined && match.homeScore !== null && match.awayScore !== null;
    const homeScore = match.homeScore ?? 0;
    const awayScore = match.awayScore ?? 0;

    const isJointWinner = match.status === 'COMPLETED' && match.decidedBy === 'JOINT_WINNERS';
    const isHomeWinner = isJointWinner || hasScores && (
        homeScore > awayScore ||
        (homeScore === awayScore && Boolean(match.winnerTeamId && match.homeTeamId && match.winnerTeamId === match.homeTeamId))
    );
    const isAwayWinner = isJointWinner || hasScores && (
        awayScore > homeScore ||
        (homeScore === awayScore && Boolean(match.winnerTeamId && match.awayTeamId && match.winnerTeamId === match.awayTeamId))
    );
    const isTie = hasScores && homeScore === awayScore && !match.winnerTeamId;

    const isHomeHighlighted = Boolean(highlightTeamId && match.homeTeamId === highlightTeamId);
    const isAwayHighlighted = Boolean(highlightTeamId && match.awayTeamId === highlightTeamId);
    const homeOpacity = isHomeHighlighted || isTie || isHomeWinner || !hasScores ? 'opacity-100' : 'opacity-70';
    const awayOpacity = isAwayHighlighted || isTie || isAwayWinner || !hasScores ? 'opacity-100' : 'opacity-70';
    const matchLink = to ?? `/matches/${match.id}`;

    const renderShortTieBreak = () => {
        if (!match.decidedBy) return null;
        if (match.decidedBy === 'JOINT_WINNERS') return t('match:tieBreak.jointWinners');
        if (match.decidedBy === 'FIRST_TRY') {
            return t('match:tieBreak.shortFirstTry');
        }
        if (match.decidedBy === 'EXTRA_TIME') {
            return t('match:tieBreak.shortExtraTime');
        }
        if (match.decidedBy === 'DROP_KICKS') {
            return t('match:tieBreak.shortDropKicks', {
                home: match.dropKicksHome ?? 0,
                away: match.dropKicksAway ?? 0
            });
        }
        if (match.decidedBy === 'COIN_TOSS') {
            return t('match:tieBreak.shortCoinToss');
        }
        return null;
    };

    const homeDisplayName = formatTeamShortName(match.homeTeamShortName, match.homeTeamName);
    const awayDisplayName = formatTeamShortName(match.awayTeamShortName, match.awayTeamName);

    const formattedKickoff = formatKickOff(match.matchTime, i18n.language);
    // The centre cell already shows a scheduled match's kick-off, so the badge is only for live, FT, cancelled, W/O
    const showStatusBadge =
        hasScores ||
        ['CANCELLED', 'ABANDONED'].includes((match.status || '').toUpperCase()) ||
        (!!match.resultType && match.resultType !== 'NORMAL');

    const cardContent = (
        <div className="flex flex-col gap-2.5 w-full">
            {/* Main Score Row: Home Team - Score/Time - Away Team */}
            <div className="flex items-center justify-between gap-2.5 sm:gap-4 min-w-0">
                {/* Home Team */}
                <div className="flex-1 flex items-center gap-2 min-w-0">
                    <div
                        className={`w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-surface-sunken shrink-0 flex items-center justify-center overflow-hidden ${
                            isHomeHighlighted
                                ? 'border-2 border-navy dark:border-navy-tint'
                                : 'border border-line-subtle'
                        }`}
                    >
                        <LogoImage
                            src={match.homeTeamLogoUrl}
                            name={homeDisplayName}
                            className="p-0.5"
                            fallbackClassName="text-xs"
                        />
                    </div>
                    <div className="min-w-0 flex-1">
                        <span
                            className={`block text-xs sm:text-sm break-words leading-tight ${
                                isHomeHighlighted
                                    ? 'font-extrabold text-navy dark:text-navy-tint'
                                    : 'font-bold text-content-primary'
                            } ${homeOpacity}`}
                            title={match.homeTeamName}
                        >
                            {homeDisplayName}
                        </span>
                    </div>
                </div>

                {/* Center Score / Kick-off cell */}
                <div className="shrink-0 flex flex-col items-center justify-center min-w-[3.5rem] px-2.5 py-1 rounded-[8px] bg-surface-sunken select-none">
                    {hasScores ? (
                        <div className="flex items-center gap-1 font-sans tabular-nums text-lg sm:text-xl font-bold leading-none">
                            <span className={homeOpacity}>{homeScore}</span>
                            <span className="text-content-tertiary opacity-40 text-base">:</span>
                            <span className={awayOpacity}>{awayScore}</span>
                        </div>
                    ) : (
                        <span className="font-sans tabular-nums text-xs sm:text-sm font-bold text-content-secondary leading-tight">
                            {formattedKickoff || t('calendar:vs', { defaultValue: 'VS' })}
                        </span>
                    )}

                    {renderShortTieBreak() && (
                        <span className="text-xs font-semibold text-content-secondary mt-0.5 leading-tight text-center max-w-[6.5rem]">
                            {renderShortTieBreak()}
                        </span>
                    )}

                    {match.resultType && match.resultType !== 'NORMAL' && (
                        <span className="text-label text-accent-text mt-0.5">
                            {match.resultType === 'BYE'
                                ? t('common:status.bye', { defaultValue: 'Bye' })
                                : t('common:status.walkover', { defaultValue: 'W/O' })}
                        </span>
                    )}
                </div>

                {/* Away Team */}
                <div className="flex-1 flex items-center justify-end gap-2 min-w-0 text-right">
                    <div className="min-w-0 flex-1">
                        <span
                            className={`block text-xs sm:text-sm break-words leading-tight ${
                                isAwayHighlighted
                                    ? 'font-extrabold text-navy dark:text-navy-tint'
                                    : 'font-bold text-content-primary'
                            } ${awayOpacity}`}
                            title={match.awayTeamName}
                        >
                            {awayDisplayName}
                        </span>
                    </div>
                    <div
                        className={`w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-surface-sunken shrink-0 flex items-center justify-center overflow-hidden ${
                            isAwayHighlighted
                                ? 'border-2 border-navy dark:border-navy-tint'
                                : 'border border-line-subtle'
                        }`}
                    >
                        <LogoImage
                            src={match.awayTeamLogoUrl}
                            name={awayDisplayName}
                            className="p-0.5"
                            fallbackClassName="text-xs"
                        />
                    </div>
                </div>
            </div>

            {/* Compact: status only when the centre cell can't say it (live, FT, cancelled) */}
            {compact && showStatusBadge && (
                <div className="flex justify-center">
                    <MatchStatusBadge match={match} />
                </div>
            )}

            {/* Meta Line (Non-compact only): Badge · Venue · Code */}
            {!compact && (
                <div className="flex items-center justify-between gap-2 text-xs text-content-secondary pt-2 border-t border-line-subtle/50">
                    <div className="flex items-center gap-2 min-w-0 flex-wrap">
                        {metaExtra}
                        {showStatusBadge && <MatchStatusBadge match={match} />}
                        {match.venue && (
                            <span className="flex items-center gap-1 truncate text-content-tertiary">
                                {showStatusBadge && <span className="opacity-40" aria-hidden="true">•</span>}
                                <MapPin size={12} className="shrink-0" aria-hidden="true" />
                                <span className="truncate">{match.venue}</span>
                            </span>
                        )}
                    </div>

                    {(match.stage || match.stageType || match.fixtureRef || match.matchNumber || match.code) && (
                        <span className="hidden sm:inline text-label font-mono text-content-tertiary shrink-0 truncate max-w-[10rem]">
                            {formatMatchLabel(match, { t })}
                        </span>
                    )}
                </div>
            )}

            {/* Optional Footer Slot (e.g. Match Officials in TournamentDetail) */}
            {footer && (
                <div className="pt-2 border-t border-line-subtle/50 text-xs">
                    {footer}
                </div>
            )}
        </div>
    );

    // Compact variant: plain row with hairline divider and hover tint, NO glass surface
    if (compact) {
        return (
            <Link
                to={matchLink}
                className={`block p-3 rounded-[10px] bg-surface-card border border-line-subtle hover:bg-black/4 dark:hover:bg-white/6 transition-colors group text-content-primary no-underline outline-none focus-visible:ring-2 focus-visible:ring-brand min-h-[44px] ${className}`}
            >
                {cardContent}
            </Link>
        );
    }

    // Full variant: public glass surface (or solid surface inside admin cards)
    return (
        <Link
            to={matchLink}
            className="block group text-content-primary no-underline outline-none focus-visible:ring-2 focus-visible:ring-brand rounded-[14px]"
        >
            <GlassCard surface={surface} hover className={`p-4 rounded-[14px] min-h-[44px] ${className}`}>
                {cardContent}
            </GlassCard>
        </Link>
    );
}
