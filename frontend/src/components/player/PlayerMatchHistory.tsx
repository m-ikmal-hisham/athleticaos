import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { format } from 'date-fns';
import { enGB } from 'date-fns/locale';
import { ArrowClockwise, CalendarBlank, CaretLeft, CaretRight, Trophy, X } from '@phosphor-icons/react';
import {
    publicProfileApi,
    type GetPlayerMatchesParams,
    type PlayerMatchHistoryItem,
    type PlayerMatchesPageResponse,
    type PlayerTournamentSummary,
} from '@/api/public.api';
import { fetchAdminPlayerMatches } from '@/api/players.api';
import { GlassCard } from '@/components/GlassCard';
import { OutcomeChip } from '@/components/common/OutcomeChip';
import { LogoImage } from '@/components/public/LogoImage';
import { MatchCardSkeleton } from '@/components/public/match/MatchFeedSkeleton';
import { formatKickOff, formatTeamShortName } from '@/utils/formatters';
import { getDateLocale, parseCalendarDate, todayInMalaysia } from '@/utils/malaysiaDate';
import { hasCountedMinutes } from '@/utils/playerMatchMinutes';

export interface PlayerMatchHistoryProps {
    mode: 'public' | 'admin';
    playerId: string;
    playerIdOrSlug: string;
    /** Currently selected tournamentId (synced with ?tournamentId). */
    selectedTournamentId?: string | null;
    /** Called when user selects or clears a tournament in the summary list. */
    onTournamentSelect?: (tournamentId: string | null) => void;
    /** Optional callback fired whenever summary rows are loaded. */
    onSummaryLoaded?: (summary: PlayerTournamentSummary[]) => void;
}

const PAGE_SIZE = 10;

function useIsDesktop(): boolean {
    const [isDesktop, setIsDesktop] = useState<boolean>(() => {
        if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
            return true;
        }
        return window.matchMedia('(min-width: 768px)').matches;
    });

    useEffect(() => {
        if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
            return;
        }
        const mq = window.matchMedia('(min-width: 768px)');
        const onChange = (event: MediaQueryListEvent) => setIsDesktop(event.matches);
        setIsDesktop(mq.matches);
        mq.addEventListener('change', onChange);
        return () => mq.removeEventListener('change', onChange);
    }, []);

    return isDesktop;
}

function formatTournamentYears(firstDate?: string | null, lastDate?: string | null): string | null {
    const first = parseCalendarDate(firstDate);
    const last = parseCalendarDate(lastDate);
    const firstYear = first ? first.getFullYear() : null;
    const lastYear = last ? last.getFullYear() : null;

    if (firstYear && lastYear) {
        return firstYear === lastYear ? String(firstYear) : `${firstYear}-${lastYear}`;
    }
    if (lastYear) return String(lastYear);
    if (firstYear) return String(firstYear);
    return null;
}

export function PlayerMatchHistory({
    mode,
    playerId,
    playerIdOrSlug,
    selectedTournamentId,
    onTournamentSelect,
    onSummaryLoaded,
}: PlayerMatchHistoryProps) {
    const { t, i18n } = useTranslation(['profile', 'common']);
    const [searchParams, setSearchParams] = useSearchParams();
    const isDesktop = useIsDesktop();

    const urlTournamentId = searchParams.get('tournamentId') || null;
    const activeTournamentId = selectedTournamentId !== undefined ? selectedTournamentId : urlTournamentId;

    const urlHpageRaw = searchParams.get('hpage');
    const urlPage = useMemo(() => {
        if (!urlHpageRaw) return 0;
        const parsed = Number.parseInt(urlHpageRaw, 10);
        return Number.isFinite(parsed) && parsed >= 1 ? parsed - 1 : 0;
    }, [urlHpageRaw]);

    const [data, setData] = useState<PlayerMatchesPageResponse | null>(null);
    const [summary, setSummary] = useState<PlayerTournamentSummary[]>([]);
    const [hasLoadedOnce, setHasLoadedOnce] = useState<boolean>(false);
    const [phonePage, setPhonePage] = useState<number>(0);
    const [phoneItems, setPhoneItems] = useState<PlayerMatchHistoryItem[]>([]);
    const [loading, setLoading] = useState<boolean>(true);
    const [loadingMore, setLoadingMore] = useState<boolean>(false);
    const [error, setError] = useState<boolean>(false);
    const [retryTick, setRetryTick] = useState<number>(0);

    const requestSeqRef = useRef<number>(0);
    const appendNextRef = useRef<boolean>(false);
    const prevTournamentRef = useRef<string | null>(activeTournamentId);

    // Reset phone pagination whenever the active tournament filter changes
    useEffect(() => {
        if (prevTournamentRef.current !== activeTournamentId) {
            prevTournamentRef.current = activeTournamentId;
            setPhonePage(0);
            setPhoneItems([]);
        }
    }, [activeTournamentId]);

    // Phones ignore URL hpage and use local pagination starting at page 0
    const effectivePage = isDesktop ? urlPage : phonePage;

    useEffect(() => {
        let cancelled = false;
        const seq = ++requestSeqRef.current;
        const isAppending = appendNextRef.current;
        appendNextRef.current = false;

        const loadHistory = async () => {
            if (isAppending) {
                setLoadingMore(true);
            } else {
                setLoading(true);
            }
            setError(false);

            try {
                const params: GetPlayerMatchesParams = {
                    page: effectivePage,
                    size: PAGE_SIZE,
                };
                if (activeTournamentId) {
                    params.tournamentId = activeTournamentId;
                }

                const response = mode === 'admin'
                    ? await fetchAdminPlayerMatches(playerId, params)
                    : await publicProfileApi.getPlayerMatches(playerIdOrSlug, params);

                if (cancelled || seq !== requestSeqRef.current) return;

                setData(response);
                const nextSummary = response.summary ?? [];
                setSummary(nextSummary);
                setHasLoadedOnce(true);
                onSummaryLoaded?.(nextSummary);

                if (isAppending) {
                    setPhoneItems((prev) => {
                        const existingIds = new Set(prev.map((m) => m.matchId));
                        const next = response.items.filter((m) => !existingIds.has(m.matchId));
                        return [...prev, ...next];
                    });
                } else {
                    setPhoneItems(response.items);
                }
            } catch {
                if (cancelled || seq !== requestSeqRef.current) return;
                setError(true);
            } finally {
                if (!cancelled && seq === requestSeqRef.current) {
                    setLoading(false);
                    setLoadingMore(false);
                }
            }
        };

        loadHistory();

        return () => {
            cancelled = true;
        };
    }, [mode, playerId, playerIdOrSlug, activeTournamentId, effectivePage, retryTick, onSummaryLoaded]);

    const handleTournamentClick = useCallback((nextTournamentId: string | null) => {
        setPhonePage(0);
        setPhoneItems([]);
        if (onTournamentSelect) {
            onTournamentSelect(nextTournamentId);
            return;
        }
        const next = new URLSearchParams(searchParams);
        if (nextTournamentId) {
            next.set('tournamentId', nextTournamentId);
        } else {
            next.delete('tournamentId');
        }
        next.delete('hpage');
        setSearchParams(next, { replace: true, preventScrollReset: true });
    }, [onTournamentSelect, searchParams, setSearchParams]);

    const handleDesktopPageChange = useCallback((nextPage: number) => {
        const safePage = Math.max(0, nextPage);
        const next = new URLSearchParams(searchParams);
        if (safePage === 0) {
            next.delete('hpage');
        } else {
            next.set('hpage', String(safePage + 1));
        }
        setSearchParams(next, { replace: true, preventScrollReset: true });
    }, [searchParams, setSearchParams]);

    const handlePhoneShowMore = useCallback(() => {
        if (!data?.hasNext || loadingMore) return;
        appendNextRef.current = true;
        setPhonePage((prev) => prev + 1);
    }, [data?.hasNext, loadingMore]);

    const displayedItems = useMemo(() => {
        if (isDesktop) {
            return data?.items ?? [];
        }
        return phoneItems;
    }, [isDesktop, data?.items, phoneItems]);

    const dateGroups = useMemo(() => {
        const groups: Array<{ dateKey: string; matches: PlayerMatchHistoryItem[] }> = [];
        const indexByKey = new Map<string, number>();

        for (const item of displayedItems) {
            const key = item.matchDate || 'TBD';
            const existingIndex = indexByKey.get(key);
            if (existingIndex === undefined) {
                indexByKey.set(key, groups.length);
                groups.push({ dateKey: key, matches: [item] });
            } else {
                groups[existingIndex].matches.push(item);
            }
        }
        return groups;
    }, [displayedItems]);

    const currentYear = useMemo(() => todayInMalaysia().getFullYear(), []);
    const dateLocale = mode === 'admin' ? enGB : getDateLocale(i18n.language);

    const formatDateHeading = (dateKey: string): string => {
        if (dateKey === 'TBD') {
            return mode === 'admin' ? 'Date TBD' : t('common:actions.dateTbd', { defaultValue: 'Date TBD' });
        }
        const parsed = parseCalendarDate(dateKey);
        if (!parsed) {
            return mode === 'admin' ? 'Date TBD' : t('common:actions.dateTbd', { defaultValue: 'Date TBD' });
        }
        const pattern = parsed.getFullYear() === currentYear ? 'EEEE, d MMMM' : 'EEEE, d MMMM yyyy';
        return format(parsed, pattern, { locale: dateLocale });
    };

    const formatMinutesDisplay = (item: PlayerMatchHistoryItem): string => {
        if (!hasCountedMinutes(item)) {
            return '-';
        }
        if (item.didNotPlay) {
            return mode === 'admin' ? 'DNP' : t('profile:playerHistory.dnp', { defaultValue: 'DNP' });
        }
        const minsLabel = mode === 'admin'
            ? `${item.minutes}'`
            : t('profile:playerHistory.minsValue', { count: item.minutes, defaultValue: `${item.minutes}'` });
        if (item.role === 'BENCH' && item.minutes > 0) {
            const subLabel = mode === 'admin' ? 'Sub' : t('profile:playerHistory.subShort', { defaultValue: 'Sub' });
            return `${minsLabel} (${subLabel})`;
        }
        return minsLabel;
    };

    const totalPages = data?.totalPages ?? 0;
    const currentDisplayPage = (data?.page ?? urlPage) + 1;

    const allTournamentsLabel = mode === 'admin'
        ? 'All tournaments'
        : t('profile:playerHistory.allTournaments', { defaultValue: 'All tournaments' });
    const summaryHeading = mode === 'admin'
        ? 'By tournament'
        : t('profile:playerHistory.summaryTitle', { defaultValue: 'By tournament' });
    const appsShortLabel = mode === 'admin' ? 'Apps' : t('profile:playerHistory.appsShort', { defaultValue: 'Apps' });
    const triesShortLabel = mode === 'admin' ? 'Tries' : t('profile:playerHistory.triesShort', { defaultValue: 'Tries' });
    const ptsShortLabel = mode === 'admin' ? 'Pts' : t('profile:playerHistory.ptsShort', { defaultValue: 'Pts' });
    const minsShortLabel = mode === 'admin' ? 'Mins' : t('profile:playerHistory.minsShort', { defaultValue: 'Mins' });
    const tournamentColLabel = mode === 'admin' ? 'Tournament' : t('profile:playerHistory.tournament', { defaultValue: 'Tournament' });

    return (
        <div className="space-y-6">
            {/* Initial full-section skeleton before first summary arrives */}
            {loading && !hasLoadedOnce && (
                <div className="space-y-4" aria-busy="true">
                    <div className="space-y-2">
                        <div className="h-12 rounded-xl bg-surface-sunken animate-pulse" />
                        <div className="h-12 rounded-xl bg-surface-sunken animate-pulse" />
                    </div>
                    <div className="space-y-3">
                        <MatchCardSkeleton />
                        <MatchCardSkeleton />
                        <MatchCardSkeleton />
                    </div>
                </div>
            )}

            {/* Per-tournament summary (always visible once loaded, unaffected by filter) */}
            {hasLoadedOnce && summary.length > 0 && (
                <section aria-label={summaryHeading} className="space-y-2.5">
                    <div className="flex items-center justify-between gap-2 flex-wrap">
                        <h3 className="text-xs font-bold uppercase tracking-wider text-content-secondary flex items-center gap-1.5">
                            <Trophy className="w-3.5 h-3.5 text-navy dark:text-navy-tint" aria-hidden="true" />
                            <span>{summaryHeading}</span>
                        </h3>
                        {activeTournamentId && (
                            <button
                                type="button"
                                onClick={() => handleTournamentClick(null)}
                                className="min-h-[44px] inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold text-navy dark:text-navy-tint bg-navy/8 dark:bg-navy-tint/15 border border-navy/20 dark:border-navy-tint/30 hover:bg-navy/15 dark:hover:bg-navy-tint/25 transition-colors"
                            >
                                <X className="w-3.5 h-3.5" aria-hidden="true" />
                                <span>{allTournamentsLabel}</span>
                            </button>
                        )}
                    </div>

                    {/* Desktop column header (>= 768px) */}
                    <div className="hidden md:grid md:grid-cols-[minmax(0,1fr)_56px_56px_56px_64px] items-center gap-2 px-3.5 py-1.5 text-xs font-semibold uppercase tracking-wider text-content-tertiary">
                        <span>{tournamentColLabel}</span>
                        <span className="text-right">{appsShortLabel}</span>
                        <span className="text-right">{triesShortLabel}</span>
                        <span className="text-right">{ptsShortLabel}</span>
                        <span className="text-right">{minsShortLabel}</span>
                    </div>

                    <div className="space-y-2">
                        {summary.map((row) => {
                            const isSelected = activeTournamentId === row.tournamentId;
                            const years = formatTournamentYears(row.firstMatchDate, row.lastMatchDate);
                            const isUnpublishedAdmin = mode === 'admin' && row.tournamentPublished === false;

                            return (
                                <button
                                    key={row.tournamentId}
                                    type="button"
                                    aria-pressed={isSelected}
                                    onClick={() => handleTournamentClick(isSelected ? null : row.tournamentId)}
                                    className={`w-full min-h-[44px] text-left rounded-xl border px-3.5 py-2.5 transition-colors outline-none focus-visible:ring-2 focus-visible:ring-brand ${
                                        isSelected
                                            ? 'border-navy/40 dark:border-navy-tint/50 bg-navy/8 dark:bg-navy-tint/15 ring-1 ring-navy/20 dark:ring-navy-tint/30'
                                            : 'border-line-subtle bg-surface-card hover:bg-black/4 dark:hover:bg-white/6'
                                    }`}
                                >
                                    {/* Desktop layout (>= 768px) */}
                                    <div className="hidden md:grid md:grid-cols-[minmax(0,1fr)_56px_56px_56px_64px] items-center gap-2">
                                        <div className="min-w-0 flex items-center gap-2">
                                            <span className="text-sm font-semibold text-content-primary truncate">
                                                {row.name}
                                            </span>
                                            {years && (
                                                <span className="text-xs font-medium text-content-tertiary tabular-nums shrink-0">
                                                    {years}
                                                </span>
                                            )}
                                            {isUnpublishedAdmin && (
                                                <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-semibold bg-amber-100 text-amber-800 dark:bg-amber-900/40 dark:text-amber-300 border border-amber-200 dark:border-amber-800 shrink-0">
                                                    Not published
                                                </span>
                                            )}
                                        </div>
                                        <span className="text-sm font-semibold text-content-primary tabular-nums text-right">
                                            {row.appearances}
                                        </span>
                                        <span className="text-sm font-semibold text-emerald-700 dark:text-emerald-400 tabular-nums text-right">
                                            {row.tries}
                                        </span>
                                        <span className="text-sm font-bold text-navy dark:text-navy-tint tabular-nums text-right">
                                            {row.points}
                                        </span>
                                        <span className="text-sm text-content-secondary tabular-nums text-right">
                                            {row.minutes}
                                        </span>
                                    </div>

                                    {/* Phone compact layout (< 768px, fits 375px with zero sideways scroll) */}
                                    <div className="md:hidden space-y-2">
                                        <div className="flex items-start justify-between gap-2 min-w-0">
                                            <span className="text-sm font-semibold text-content-primary leading-snug break-words min-w-0 flex-1">
                                                {row.name}
                                            </span>
                                            <div className="flex items-center gap-1.5 shrink-0">
                                                {years && (
                                                    <span className="text-xs font-medium text-content-tertiary tabular-nums">
                                                        {years}
                                                    </span>
                                                )}
                                                {isUnpublishedAdmin && (
                                                    <span className="inline-flex items-center px-1.5 py-0.5 rounded text-xs font-semibold bg-amber-100 text-amber-800 dark:bg-amber-900/40 dark:text-amber-300 border border-amber-200 dark:border-amber-800">
                                                        Not published
                                                    </span>
                                                )}
                                            </div>
                                        </div>
                                        <div className="grid grid-cols-4 gap-2 pt-1.5 border-t border-line-subtle/60 text-xs tabular-nums">
                                            <div>
                                                <span className="text-content-tertiary block">{appsShortLabel}</span>
                                                <span className="font-semibold text-content-primary">{row.appearances}</span>
                                            </div>
                                            <div>
                                                <span className="text-content-tertiary block">{triesShortLabel}</span>
                                                <span className="font-semibold text-emerald-700 dark:text-emerald-400">{row.tries}</span>
                                            </div>
                                            <div>
                                                <span className="text-content-tertiary block">{ptsShortLabel}</span>
                                                <span className="font-bold text-navy dark:text-navy-tint">{row.points}</span>
                                            </div>
                                            <div>
                                                <span className="text-content-tertiary block">{minsShortLabel}</span>
                                                <span className="font-medium text-content-secondary">{row.minutes}</span>
                                            </div>
                                        </div>
                                    </div>
                                </button>
                            );
                        })}
                    </div>
                </section>
            )}

            {/* Match list loading skeleton (when switching page/filter after initial load) */}
            {loading && hasLoadedOnce && (
                <div className="space-y-3" aria-busy="true">
                    <MatchCardSkeleton />
                    <MatchCardSkeleton />
                    <MatchCardSkeleton />
                </div>
            )}

            {/* Error state */}
            {!loading && error && (
                <div className="rounded-2xl border border-red-200 dark:border-red-800/40 bg-red-50/80 dark:bg-red-900/20 p-6 text-center space-y-3">
                    <p className="text-sm font-medium text-red-700 dark:text-red-300">
                        {mode === 'admin'
                            ? 'Could not load match history.'
                            : t('profile:playerHistory.loadError', { defaultValue: 'Could not load match history.' })}
                    </p>
                    <button
                        type="button"
                        onClick={() => setRetryTick((n) => n + 1)}
                        className="min-h-[44px] inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-surface-card border border-line-subtle text-sm font-semibold text-content-primary hover:bg-black/4 dark:hover:bg-white/6 transition-colors"
                    >
                        <ArrowClockwise className="w-4 h-4" aria-hidden="true" />
                        <span>
                            {mode === 'admin'
                                ? 'Retry'
                                : t('common:actions.retry', { defaultValue: 'Retry' })}
                        </span>
                    </button>
                </div>
            )}

            {/* Empty state */}
            {!loading && !error && displayedItems.length === 0 && (
                <div className="rounded-2xl border border-line-subtle bg-surface-sunken/50 py-10 px-4 text-center space-y-3">
                    <CalendarBlank className="w-8 h-8 mx-auto text-content-tertiary" aria-hidden="true" />
                    <p className="text-sm font-medium text-content-secondary">
                        {activeTournamentId
                            ? (mode === 'admin'
                                ? 'No matches recorded for this tournament.'
                                : t('profile:playerHistory.noMatchesInTournament', { defaultValue: 'No matches recorded for this tournament.' }))
                            : (mode === 'admin'
                                ? 'No matches recorded yet.'
                                : t('profile:playerHistory.noMatches', { defaultValue: 'No matches recorded yet.' }))}
                    </p>
                    {activeTournamentId && (
                        <button
                            type="button"
                            onClick={() => handleTournamentClick(null)}
                            className="min-h-[44px] inline-flex items-center gap-1.5 px-4 py-2 rounded-xl border border-line-subtle bg-surface-card text-xs font-semibold text-content-primary hover:bg-black/4 dark:hover:bg-white/6 transition-colors"
                        >
                            <span>{allTournamentsLabel}</span>
                        </button>
                    )}
                </div>
            )}

            {/* Match groups by date */}
            {!loading && !error && dateGroups.length > 0 && (
                <div className="space-y-5">
                    {dateGroups.map((group) => (
                        <section key={group.dateKey} className="space-y-2.5">
                            <h3 className="text-xs font-bold uppercase tracking-wider text-content-secondary px-1">
                                {formatDateHeading(group.dateKey)}
                            </h3>
                            <div className="space-y-2.5">
                                {group.matches.map((item) => {
                                    const matchLink = mode === 'admin'
                                        ? `/dashboard/matches/${item.matchId}`
                                        : `/matches/${item.matchId}`;
                                    const opponentName = item.opponent
                                        ? formatTeamShortName(item.opponent.shortName, item.opponent.name)
                                        : (mode === 'admin' ? 'TBD' : t('profile:playerHistory.tbd', { defaultValue: 'TBD' }));
                                    const teamName = item.team
                                        ? formatTeamShortName(item.team.shortName, item.team.name)
                                        : null;
                                    const hasScores = item.scoreFor !== null && item.scoreFor !== undefined
                                        && item.scoreAgainst !== null && item.scoreAgainst !== undefined;
                                    const isWalkover = item.resultType === 'WALKOVER';
                                    const formattedKickoff = item.kickOffTime
                                        ? formatKickOff(item.kickOffTime, mode === 'admin' ? 'en' : i18n.language)
                                        : null;
                                    const isUnpublishedAdmin = mode === 'admin' && item.tournamentPublished === false;
                                    const showTournament = !activeTournamentId && Boolean(item.tournament?.name);

                                    const vsLabel = mode === 'admin' ? 'vs' : t('profile:playerHistory.vs', { defaultValue: 'vs' });
                                    const triesText = mode === 'admin'
                                        ? `${item.tries} ${item.tries === 1 ? 'try' : 'tries'}`
                                        : t('profile:playerHistory.triesCount', { count: item.tries, defaultValue: `${item.tries} tries` });
                                    const ptsText = mode === 'admin'
                                        ? `${item.points} pts`
                                        : t('profile:playerHistory.ptsCount', { count: item.points, defaultValue: `${item.points} pts` });
                                    const minsText = formatMinutesDisplay(item);
                                    const ycLabel = mode === 'admin' ? 'Yellow card' : t('profile:playerHistory.yellowCard', { defaultValue: 'Yellow card' });
                                    const rcLabel = mode === 'admin' ? 'Red card' : t('profile:playerHistory.redCard', { defaultValue: 'Red card' });

                                    return (
                                        <Link
                                            key={item.matchId}
                                            to={matchLink}
                                            className="block group text-content-primary no-underline outline-none focus-visible:ring-2 focus-visible:ring-brand rounded-[14px]"
                                        >
                                            <GlassCard
                                                surface={mode === 'admin' ? 'solid' : 'glass'}
                                                hover
                                                className="p-3.5 sm:p-4 rounded-[14px] min-h-[44px]"
                                            >
                                                <div className="flex flex-col gap-2.5 min-w-0">
                                                    {/* Top row: Outcome chip + Opponent logo/name + Score */}
                                                    <div className="flex items-center justify-between gap-2.5 min-w-0">
                                                        <div className="flex items-center gap-2.5 min-w-0 flex-1">
                                                            {item.outcome && (
                                                                <OutcomeChip outcome={item.outcome} mode={mode} />
                                                            )}
                                                            <div className="w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-surface-sunken border border-line-subtle shrink-0 flex items-center justify-center overflow-hidden">
                                                                <LogoImage
                                                                    src={item.opponent?.logoUrl ?? undefined}
                                                                    name={opponentName}
                                                                    className="p-0.5"
                                                                    fallbackClassName="text-xs"
                                                                />
                                                            </div>
                                                            <div className="min-w-0 flex-1">
                                                                <p
                                                                    className="text-sm font-bold text-content-primary truncate group-hover:text-navy dark:group-hover:text-navy-tint transition-colors"
                                                                    title={item.opponent?.name || opponentName}
                                                                >
                                                                    <span className="font-medium text-content-tertiary mr-1">{vsLabel}</span>
                                                                    <span>{opponentName}</span>
                                                                </p>
                                                            </div>
                                                        </div>

                                                        <div className="shrink-0 flex items-center gap-1.5">
                                                            {hasScores ? (
                                                                <span className="inline-flex items-center px-2.5 py-1 rounded-lg bg-surface-sunken font-sans tabular-nums text-sm sm:text-base font-bold text-content-primary leading-none">
                                                                    {item.scoreFor} - {item.scoreAgainst}
                                                                </span>
                                                            ) : isWalkover ? (
                                                                <span className="inline-flex items-center px-2 py-1 rounded-lg bg-surface-sunken text-xs font-bold text-accent-text uppercase leading-none">
                                                                    {mode === 'admin' ? 'W/O' : t('common:status.walkover', { defaultValue: 'W/O' })}
                                                                </span>
                                                            ) : formattedKickoff ? (
                                                                <span className="inline-flex items-center px-2 py-1 rounded-lg bg-surface-sunken font-sans tabular-nums text-xs font-semibold text-content-secondary leading-none">
                                                                    {formattedKickoff}
                                                                </span>
                                                            ) : null}
                                                        </div>
                                                    </div>

                                                    {/* Middle context row: Team played for, tournament (when unfiltered), stage, fixture ref, Not published */}
                                                    <div className="flex items-center justify-between gap-2 flex-wrap text-xs text-content-secondary min-w-0">
                                                        <div className="flex items-center gap-x-2 gap-y-1 flex-wrap min-w-0">
                                                            {teamName && (
                                                                <span className="font-semibold text-content-primary">
                                                                    {mode === 'admin'
                                                                        ? `For ${teamName}`
                                                                        : t('profile:playerHistory.forTeam', { team: teamName, defaultValue: `For ${teamName}` })}
                                                                </span>
                                                            )}
                                                            {showTournament && item.tournament?.name && (
                                                                <span className="text-content-secondary truncate max-w-[200px] sm:max-w-[260px]">
                                                                    {item.tournament.name}
                                                                </span>
                                                            )}
                                                            {item.stageLabel && (
                                                                <span className="text-content-tertiary truncate max-w-[180px] sm:max-w-[220px]">
                                                                    {item.stageLabel}
                                                                </span>
                                                            )}
                                                            {isUnpublishedAdmin && (
                                                                <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-semibold bg-amber-100 text-amber-800 dark:bg-amber-900/40 dark:text-amber-300 border border-amber-200 dark:border-amber-800">
                                                                    Not published
                                                                </span>
                                                            )}
                                                        </div>
                                                        {item.fixtureRef && (
                                                            <span className="font-mono text-xs text-content-tertiary shrink-0">
                                                                {item.fixtureRef}
                                                            </span>
                                                        )}
                                                    </div>

                                                    {/* Bottom stat strip: Tries, Points, Minutes, Cards */}
                                                    <div className="flex items-center justify-between gap-2 flex-wrap pt-2 border-t border-line-subtle/50 text-xs tabular-nums">
                                                        <div className="flex items-center gap-3 flex-wrap">
                                                            <span className={item.tries > 0 ? 'font-bold text-emerald-700 dark:text-emerald-400' : 'text-content-tertiary'}>
                                                                {triesText}
                                                            </span>
                                                            <span className={item.points > 0 ? 'font-bold text-navy dark:text-navy-tint' : 'text-content-tertiary'}>
                                                                {ptsText}
                                                            </span>
                                                            <span className="text-content-secondary font-medium">
                                                                {minsText}
                                                            </span>
                                                        </div>

                                                        {(item.yellowCards > 0 || item.redCards > 0) && (
                                                            <div className="flex items-center gap-2 shrink-0">
                                                                {item.yellowCards > 0 && (
                                                                    <span
                                                                        title={ycLabel}
                                                                        aria-label={`${item.yellowCards} ${ycLabel}`}
                                                                        className="inline-flex items-center gap-1 text-xs font-semibold text-amber-700 dark:text-amber-300"
                                                                    >
                                                                        <span className="w-2.5 h-3.5 rounded-[2px] bg-card-yellow border border-amber-500/40 inline-block" aria-hidden="true" />
                                                                        {item.yellowCards > 1 && <span>{item.yellowCards}</span>}
                                                                    </span>
                                                                )}
                                                                {item.redCards > 0 && (
                                                                    <span
                                                                        title={rcLabel}
                                                                        aria-label={`${item.redCards} ${rcLabel}`}
                                                                        className="inline-flex items-center gap-1 text-xs font-semibold text-red-700 dark:text-red-300"
                                                                    >
                                                                        <span className="w-2.5 h-3.5 rounded-[2px] bg-crimson inline-block" aria-hidden="true" />
                                                                        {item.redCards > 1 && <span>{item.redCards}</span>}
                                                                    </span>
                                                                )}
                                                            </div>
                                                        )}
                                                    </div>
                                                </div>
                                            </GlassCard>
                                        </Link>
                                    );
                                })}
                            </div>
                        </section>
                    ))}
                </div>
            )}

            {/* Desktop pagination (>= 768px) */}
            {!loading && !error && isDesktop && totalPages > 1 && (
                <div className="flex items-center justify-between gap-3 pt-2 border-t border-line-subtle/60">
                    <button
                        type="button"
                        disabled={urlPage <= 0}
                        onClick={() => handleDesktopPageChange(urlPage - 1)}
                        className="min-h-[44px] inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-line-subtle bg-surface-card text-xs font-semibold text-content-primary hover:bg-black/4 dark:hover:bg-white/6 disabled:opacity-40 disabled:pointer-events-none transition-colors"
                    >
                        <CaretLeft className="w-4 h-4" aria-hidden="true" />
                        <span>
                            {mode === 'admin'
                                ? 'Previous'
                                : t('profile:matches.previous', { defaultValue: 'Previous' })}
                        </span>
                    </button>

                    <span className="text-xs font-semibold text-content-secondary tabular-nums">
                        {mode === 'admin'
                            ? `Page ${currentDisplayPage} of ${totalPages}`
                            : t('profile:matches.pageOf', {
                                page: currentDisplayPage,
                                total: totalPages,
                                defaultValue: `Page ${currentDisplayPage} of ${totalPages}`,
                            })}
                    </span>

                    <button
                        type="button"
                        disabled={!data?.hasNext}
                        onClick={() => handleDesktopPageChange(urlPage + 1)}
                        className="min-h-[44px] inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-line-subtle bg-surface-card text-xs font-semibold text-content-primary hover:bg-black/4 dark:hover:bg-white/6 disabled:opacity-40 disabled:pointer-events-none transition-colors"
                    >
                        <span>
                            {mode === 'admin'
                                ? 'Next'
                                : t('profile:matches.next', { defaultValue: 'Next' })}
                        </span>
                        <CaretRight className="w-4 h-4" aria-hidden="true" />
                    </button>
                </div>
            )}

            {/* Phone Show more (< 768px) */}
            {!loading && !error && !isDesktop && data?.hasNext && (
                <div className="pt-2">
                    <button
                        type="button"
                        disabled={loadingMore}
                        onClick={handlePhoneShowMore}
                        className="w-full min-h-[44px] inline-flex items-center justify-center px-4 py-2.5 rounded-xl border border-line-subtle bg-surface-card text-sm font-semibold text-content-primary hover:bg-black/4 dark:hover:bg-white/6 disabled:opacity-50 transition-colors"
                    >
                        {loadingMore
                            ? (mode === 'admin' ? 'Loading...' : t('common:actions.loading', { defaultValue: 'Loading...' }))
                            : (mode === 'admin' ? 'Show more' : t('common:actions.showMore', { defaultValue: 'Show more' }))}
                    </button>
                </div>
            )}
        </div>
    );
}
