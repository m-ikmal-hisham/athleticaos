import React, { useId } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Play, PencilSimple, Trash } from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { MatchResponse } from '@/types';
import { GlassCard } from '@/components/GlassCard';
import { Button } from '@/components/Button';
import { LogoImage } from '@/components/public/LogoImage';
import { formatKickOff, formatTeamShortName } from '@/utils/formatters';
import { formatCalendarDate, getDateLocale } from '@/utils/malaysiaDate';
import { getMatchLabelParts } from '@/utils/matchLabel';
import { formatShortTieBreak, getMatchOutcome } from '@/utils/matchOutcome';

export interface AdminMatchCardProps {
    match: MatchResponse;
    isAdmin: boolean;
    canDelete: boolean;
    isSelectionMode: boolean;
    isSelected: boolean;
    onToggleSelect: (matchId: string) => void;
    onStart: (matchId: string, e: React.MouseEvent) => void;
    onEdit: (matchId: string, e: React.MouseEvent) => void;
    onDelete: (matchId: string, e: React.MouseEvent) => void;
    className?: string;
}

function renderUndecidedTeamName(name: string): React.ReactNode {
    const lastSpace = name.lastIndexOf(' ');
    if (lastSpace === -1) return name;
    const prefix = name.slice(0, lastSpace);
    const lastWord = name.slice(lastSpace + 1);
    if (!lastWord || lastWord.length > 10) return name;
    return (
        <>
            {prefix}{' '}
            <span className="whitespace-nowrap">{lastWord}</span>
        </>
    );
}

export function AdminMatchCard({
    match,
    isAdmin,
    canDelete,
    isSelectionMode,
    isSelected,
    onToggleSelect,
    onStart,
    onEdit,
    onDelete,
    className,
}: AdminMatchCardProps) {
    const { i18n } = useTranslation();
    const t = i18n.getFixedT('en', ['admin', 'common', 'match', 'calendar']);
    const checkboxId = useId();

    const {
        hasScores,
        homeScore,
        awayScore,
        isCompleted,
        isLive,
        isCancelled,
        isJointWinner,
        isHomeWinner,
        isAwayWinner,
        isTie,
    } = getMatchOutcome(match);

    const statusUpper = (match.status || '').toUpperCase();
    const showScore = isLive || (isCompleted && hasScores);

    const teamTbc = t('admin:matches.teamTbc');
    const hasHomeTeam = Boolean(match.homeTeamId?.trim());
    const hasAwayTeam = Boolean(match.awayTeamId?.trim());
    const homeFullName = match.homeTeamName?.trim() || match.homeTeamPlaceholder?.trim() || teamTbc;
    const awayFullName = match.awayTeamName?.trim() || match.awayTeamPlaceholder?.trim() || teamTbc;
    const homeDisplayName = formatTeamShortName(match.homeTeamShortName, homeFullName);
    const awayDisplayName = formatTeamShortName(match.awayTeamShortName, awayFullName);

    const labelParts = getMatchLabelParts(match, { t });
    const formattedDate = formatCalendarDate(match.matchDate, 'd MMM', { locale: getDateLocale('en') });
    const formattedKickoff = formatKickOff(match.kickOffTime, 'en');
    const shortTieBreak = formatShortTieBreak(match, t);

    // Winner / loser emphasis applies after full time only. Draws and joint winners stay both bold.
    const hasDecisiveWinner =
        isCompleted && !isJointWinner && !isTie && isHomeWinner !== isAwayWinner;
    const homeIsLoser = hasDecisiveWinner && !isHomeWinner;
    const awayIsLoser = hasDecisiveWinner && !isAwayWinner;

    const homeNameClass = homeIsLoser
        ? 'font-medium text-content-secondary'
        : 'font-bold text-content-primary';
    const awayNameClass = awayIsLoser
        ? 'font-medium text-content-secondary'
        : 'font-bold text-content-primary';
    const homeScoreClass = homeIsLoser ? 'text-content-secondary' : 'text-content-primary';
    const awayScoreClass = awayIsLoser ? 'text-content-secondary' : 'text-content-primary';

    const renderStatus = () => {
        if (match.resultType === 'WALKOVER') {
            return (
                <span className="inline-flex items-center px-2 py-0.5 rounded bg-surface-sunken text-accent-text border border-line-subtle text-xs font-bold uppercase tracking-wider select-none">
                    {t('common:status.walkover', { defaultValue: 'W/O' })}
                </span>
            );
        }
        if (match.resultType === 'BYE') {
            return (
                <span className="inline-flex items-center px-2 py-0.5 rounded bg-surface-sunken text-content-secondary border border-line-subtle text-xs font-semibold uppercase select-none">
                    {t('common:status.bye', { defaultValue: 'Bye' })}
                </span>
            );
        }
        if (isLive) {
            return (
                <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-crimson text-white text-xs font-bold uppercase tracking-wider select-none">
                    <span className="w-1.5 h-1.5 rounded-full bg-white motion-safe:animate-pulse" aria-hidden="true" />
                    {t('common:status.live', { defaultValue: 'LIVE' })}
                </span>
            );
        }
        if (isCompleted) {
            return (
                <span className="font-medium text-content-secondary whitespace-nowrap">
                    {t('admin:matches.statusFullTime')}
                </span>
            );
        }
        if (isCancelled) {
            return (
                <span className="inline-flex items-center px-2 py-0.5 rounded bg-surface-sunken text-content-secondary border border-line-subtle text-xs font-semibold select-none">
                    {t('common:status.cancelled', { defaultValue: 'Cancelled' })}
                </span>
            );
        }
        if (statusUpper === 'POSTPONED') {
            return (
                <span className="inline-flex items-center px-2 py-0.5 rounded bg-surface-sunken text-content-secondary border border-line-subtle text-xs font-semibold select-none">
                    {t('common:status.postponed', { defaultValue: 'Postponed' })}
                </span>
            );
        }
        return null;
    };

    const statusNode = renderStatus();
    const vsLabel = t('calendar:vs', { defaultValue: 'VS' });
    const centreText = isCompleted ? vsLabel : (formattedKickoff || vsLabel);

    return (
        <GlassCard
            surface="solid"
            className={clsx(
                'relative flex flex-col gap-3 p-4 rounded-[14px] bg-surface-card transition-colors',
                isSelected
                    ? 'border-navy dark:border-navy-tint ring-1 ring-navy dark:ring-navy-tint'
                    : 'border-line-subtle [@media(hover:hover)]:hover:border-line-strong',
                isSelectionMode && 'cursor-pointer',
                className
            )}
            onClick={isSelectionMode ? () => onToggleSelect(match.id) : undefined}
        >
            {/* Stretched link for opening the match (keyboard Tab + Enter and click) */}
            {!isSelectionMode && (
                <Link
                    to={`/dashboard/matches/${match.id}`}
                    aria-label={t('admin:matches.openMatchAria', {
                        home: homeFullName,
                        away: awayFullName,
                    })}
                    className="absolute inset-0 z-0 rounded-[14px] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint focus-visible:ring-offset-2 focus-visible:ring-offset-surface-page"
                />
            )}

            {/* Row 1: Fixture ref + stage on left; status + date (+ time when score shown) on right */}
            <div className="flex items-center justify-between gap-2 min-w-0 min-h-6 text-xs">
                <div className="flex items-center gap-1.5 min-w-0">
                    {isSelectionMode && (
                        <label
                            htmlFor={checkboxId}
                            className="relative z-10 inline-flex items-center justify-center shrink-0 cursor-pointer"
                            onClick={(e) => e.stopPropagation()}
                        >
                            <input
                                id={checkboxId}
                                type="checkbox"
                                checked={isSelected}
                                onChange={() => onToggleSelect(match.id)}
                                className="h-4 w-4 rounded border-line-strong text-navy dark:text-navy-tint accent-navy dark:accent-navy-tint cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint focus-visible:ring-offset-2 focus-visible:ring-offset-surface-card"
                            />
                            <span className="sr-only">
                                {t('admin:matches.selectMatchAria', {
                                    home: homeFullName,
                                    away: awayFullName,
                                })}
                            </span>
                        </label>
                    )}
                    {labelParts.ref && (
                        <span className="font-bold text-content-primary shrink-0">
                            {labelParts.ref}
                        </span>
                    )}
                    {labelParts.stage && (
                        <span className="font-normal text-content-secondary truncate">
                            {labelParts.stage}
                        </span>
                    )}
                </div>

                <div className="flex items-center gap-2 shrink-0">
                    {statusNode}
                    {formattedDate && (
                        <span className="text-content-tertiary whitespace-nowrap">
                            {formattedDate}
                        </span>
                    )}
                    {showScore && formattedKickoff && (
                        <span className="text-content-tertiary tabular-nums whitespace-nowrap">
                            {formattedKickoff}
                        </span>
                    )}
                </div>
            </div>

            {/* Row 2: Home logo + name | centre score/time cell | away name + logo */}
            <div className="flex items-center justify-between gap-2 sm:gap-3 min-w-0">
                {/* Home Team */}
                <div className="flex-1 flex items-center gap-2 min-w-0">
                    {hasHomeTeam && (
                        <div className="w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-surface-sunken border border-line-subtle shrink-0 flex items-center justify-center overflow-hidden">
                            <LogoImage
                                src={match.homeTeamLogoUrl}
                                name={homeDisplayName}
                                className="p-0.5"
                                fallbackClassName="text-xs"
                            />
                        </div>
                    )}
                    <div className="min-w-0 flex-1">
                        <span
                            className={clsx(
                                'text-xs sm:text-sm leading-tight break-words line-clamp-2',
                                homeNameClass
                            )}
                            title={homeFullName}
                        >
                            {hasHomeTeam ? homeDisplayName : renderUndecidedTeamName(homeDisplayName)}
                        </span>
                    </div>
                </div>

                {/* Centre Cell */}
                <div className="shrink-0 flex flex-col items-center justify-center min-w-[3.75rem] px-2.5 py-1.5 rounded-[8px] bg-surface-sunken select-none">
                    {showScore ? (
                        <div className="flex items-center gap-1 font-sans tabular-nums text-lg sm:text-xl font-bold leading-none">
                            <span className={homeScoreClass}>{homeScore}</span>
                            <span className="text-content-tertiary text-base font-normal" aria-hidden="true">:</span>
                            <span className={awayScoreClass}>{awayScore}</span>
                        </div>
                    ) : (
                        <span className="font-sans tabular-nums text-xs sm:text-sm font-bold text-content-secondary leading-tight whitespace-nowrap">
                            {centreText}
                        </span>
                    )}

                    {shortTieBreak && (
                        <span className="text-xs font-semibold text-content-secondary mt-0.5 leading-tight text-center max-w-[6.5rem]">
                            {shortTieBreak}
                        </span>
                    )}
                </div>

                {/* Away Team */}
                <div className="flex-1 flex items-center justify-end gap-2 min-w-0 text-right">
                    <div className="min-w-0 flex-1">
                        <span
                            className={clsx(
                                'text-xs sm:text-sm leading-tight break-words line-clamp-2',
                                awayNameClass
                            )}
                            title={awayFullName}
                        >
                            {hasAwayTeam ? awayDisplayName : renderUndecidedTeamName(awayDisplayName)}
                        </span>
                    </div>
                    {hasAwayTeam && (
                        <div className="w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-surface-sunken border border-line-subtle shrink-0 flex items-center justify-center overflow-hidden">
                            <LogoImage
                                src={match.awayTeamLogoUrl}
                                name={awayDisplayName}
                                className="p-0.5"
                                fallbackClassName="text-xs"
                            />
                        </div>
                    )}
                </div>
            </div>

            {/* Row 3: Venue on left; Start, Edit, Delete on right */}
            <div className="flex items-center justify-between gap-2 pt-2.5 border-t border-line-subtle mt-auto min-w-0">
                <span className="text-xs text-content-tertiary truncate min-w-0">
                    {match.venueName || match.venue || t('admin:matches.venueTba')}
                </span>

                {(isAdmin || canDelete) && (
                    <div className="relative z-10 flex items-center gap-1 shrink-0 -my-1.5 -mr-1.5">
                        {isAdmin && match.status === 'SCHEDULED' && (
                            <Button
                                type="button"
                                size="md"
                                className="h-11 px-3 text-xs"
                                onClick={(e) => onStart(match.id, e)}
                                aria-label={t('admin:matches.startMatchAria', {
                                    home: homeFullName,
                                    away: awayFullName,
                                })}
                            >
                                <Play className="w-3.5 h-3.5" weight="bold" aria-hidden="true" />
                                {t('admin:matches.start')}
                            </Button>
                        )}
                        {isAdmin && (
                            <button
                                type="button"
                                onClick={(e) => onEdit(match.id, e)}
                                aria-label={t('admin:matches.editMatchAria', {
                                    home: homeFullName,
                                    away: awayFullName,
                                })}
                                className="inline-flex items-center justify-center w-11 h-11 rounded-[10px] text-content-secondary transition-colors [@media(hover:hover)]:hover:bg-surface-sunken [@media(hover:hover)]:hover:text-content-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
                            >
                                <PencilSimple className="w-4 h-4" aria-hidden="true" />
                            </button>
                        )}
                        {canDelete && (
                            <button
                                type="button"
                                onClick={(e) => onDelete(match.id, e)}
                                aria-label={t('admin:matches.deleteMatchAria', {
                                    home: homeFullName,
                                    away: awayFullName,
                                })}
                                className="inline-flex items-center justify-center w-11 h-11 rounded-[10px] text-content-secondary transition-colors [@media(hover:hover)]:hover:text-crimson dark:[@media(hover:hover)]:hover:text-crimson-tint [@media(hover:hover)]:hover:bg-crimson/8 dark:[@media(hover:hover)]:hover:bg-crimson-tint/12 focus:text-crimson dark:focus:text-crimson-tint focus:bg-crimson/8 dark:focus:bg-crimson-tint/12 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-crimson dark:focus-visible:ring-crimson-tint"
                            >
                                <Trash className="w-4 h-4" aria-hidden="true" />
                            </button>
                        )}
                    </div>
                )}
            </div>
        </GlassCard>
    );
}

/**
 * Loading placeholder matching AdminMatchCard's 3-row layout, visible in both light and dark modes.
 */
export function AdminMatchCardSkeleton({ className }: { className?: string }) {
    return (
        <GlassCard
            surface="solid"
            className={clsx(
                'flex flex-col gap-3 p-4 rounded-[14px] bg-surface-card border-line-subtle',
                className
            )}
            aria-hidden="true"
        >
            <div className="flex flex-col gap-3 w-full animate-pulse">
                {/* Row 1 */}
                <div className="flex items-center justify-between gap-2 min-h-6">
                    <div className="flex items-center gap-1.5">
                        <div className="h-3.5 w-14 rounded bg-line-subtle" />
                        <div className="h-3.5 w-16 rounded bg-surface-sunken" />
                    </div>
                    <div className="flex items-center gap-2">
                        <div className="h-4 w-12 rounded bg-line-subtle" />
                        <div className="h-3.5 w-11 rounded bg-surface-sunken" />
                    </div>
                </div>

                {/* Row 2 */}
                <div className="flex items-center justify-between gap-2 sm:gap-3">
                    <div className="flex-1 flex items-center gap-2 min-w-0">
                        <div className="w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-surface-sunken border border-line-subtle shrink-0" />
                        <div className="h-4 w-20 rounded bg-line-subtle" />
                    </div>
                    <div className="shrink-0 flex items-center justify-center min-w-[3.75rem] px-2.5 py-1.5 rounded-[8px] bg-surface-sunken">
                        <div className="h-5 w-10 rounded bg-line-subtle" />
                    </div>
                    <div className="flex-1 flex items-center justify-end gap-2 min-w-0">
                        <div className="h-4 w-20 rounded bg-line-subtle" />
                        <div className="w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-surface-sunken border border-line-subtle shrink-0" />
                    </div>
                </div>

                {/* Row 3 */}
                <div className="flex items-center justify-between gap-2 pt-2.5 border-t border-line-subtle">
                    <div className="h-3.5 w-28 rounded bg-line-subtle" />
                    <div className="flex items-center gap-1.5">
                        <div className="h-8 w-8 rounded-[10px] bg-surface-sunken" />
                        <div className="h-8 w-8 rounded-[10px] bg-surface-sunken" />
                    </div>
                </div>
            </div>
        </GlassCard>
    );
}
