import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { format } from 'date-fns';
import { enGB } from 'date-fns/locale';
import { ArrowClockwise, CalendarBlank, CaretLeft, CaretRight } from '@phosphor-icons/react';
import {
    publicProfileApi,
    type GetTeamMatchesParams,
    type PublicMatchFeedItem,
    type TeamMatchCounts,
    type TeamMatchView,
    type TeamMatchesPageResponse,
} from '@/api/public.api';
import { fetchAdminTeamMatches } from '@/api/teams.api';
import { SegmentedSwitch } from '@/components/common/SegmentedSwitch';
import { Select } from '@/components/Select';
import { MatchCard } from '@/components/public/match/MatchCard';
import { MatchCardSkeleton } from '@/components/public/match/MatchFeedSkeleton';
import { getDateLocale, parseCalendarDate, todayInMalaysia } from '@/utils/malaysiaDate';

export interface TeamMatchTournamentOption {
    id: string;
    name: string;
    status?: string;
}

export interface TeamMatchListProps {
    mode: 'public' | 'admin';
    teamId: string;
    teamIdOrSlug: string;
    tournaments?: TeamMatchTournamentOption[];
}

type TeamOutcome = 'W' | 'L' | 'D';

const PAGE_SIZE = 10;

function getTeamOutcome(match: PublicMatchFeedItem, teamId: string): TeamOutcome | null {
    if ((match.status || '').toUpperCase() !== 'COMPLETED') {
        return null;
    }
    const isHome = match.homeTeamId === teamId;
    const isAway = match.awayTeamId === teamId;
    if (!isHome && !isAway) {
        return null;
    }
    if (match.decidedBy === 'JOINT_WINNERS') {
        return 'W';
    }
    if (match.winnerTeamId) {
        return match.winnerTeamId === teamId ? 'W' : 'L';
    }
    if (match.homeScore !== undefined && match.homeScore !== null && match.awayScore !== undefined && match.awayScore !== null) {
        if (match.homeScore === match.awayScore) {
            return 'D';
        }
        const myScore = isHome ? match.homeScore : match.awayScore;
        const oppScore = isHome ? match.awayScore : match.homeScore;
        return myScore > oppScore ? 'W' : 'L';
    }
    return null;
}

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

export function TeamMatchList({
    mode,
    teamId,
    teamIdOrSlug,
    tournaments = [],
}: TeamMatchListProps) {
    const { t, i18n } = useTranslation(['profile', 'common']);
    const [searchParams, setSearchParams] = useSearchParams();
    const isDesktop = useIsDesktop();

    const urlMatchesRaw = searchParams.get('matches');
    const urlView: TeamMatchView | null =
        urlMatchesRaw === 'upcoming' || urlMatchesRaw === 'results' ? urlMatchesRaw : null;

    const urlMpageRaw = searchParams.get('mpage');
    const urlPage = useMemo(() => {
        if (!urlMpageRaw) return 0;
        const parsed = Number.parseInt(urlMpageRaw, 10);
        return Number.isFinite(parsed) && parsed >= 1 ? parsed - 1 : 0;
    }, [urlMpageRaw]);

    const [resolvedView, setResolvedView] = useState<TeamMatchView>(urlView ?? 'upcoming');
    const [selectedTournamentId, setSelectedTournamentId] = useState<string>('');
    const [data, setData] = useState<TeamMatchesPageResponse | null>(null);
    const [counts, setCounts] = useState<TeamMatchCounts>({ upcoming: 0, results: 0 });
    const [phonePage, setPhonePage] = useState<number>(0);
    const [phoneItems, setPhoneItems] = useState<PublicMatchFeedItem[]>([]);
    const [loading, setLoading] = useState<boolean>(true);
    const [loadingMore, setLoadingMore] = useState<boolean>(false);
    const [error, setError] = useState<boolean>(false);
    const [retryTick, setRetryTick] = useState<number>(0);

    const requestSeqRef = useRef<number>(0);
    const appendNextRef = useRef<boolean>(false);
    const hasResolvedViewRef = useRef<boolean>(urlView !== null);

    // Sync local resolvedView when URL explicitly changes
    useEffect(() => {
        if (urlView) {
            setResolvedView(urlView);
            hasResolvedViewRef.current = true;
        }
    }, [urlView]);

    // Phones ignore URL mpage and use local pagination starting at page 0
    const effectivePage = isDesktop ? urlPage : phonePage;

    // Deduplicate tournament options (a team may appear in multiple categories of one tournament)
    const uniqueTournaments = useMemo(() => {
        const seen = new Map<string, TeamMatchTournamentOption>();
        for (const item of tournaments) {
            if (item?.id && !seen.has(item.id)) {
                seen.set(item.id, item);
            }
        }
        return Array.from(seen.values());
    }, [tournaments]);

    const showTournamentFilter = uniqueTournaments.length >= 2;

    const tournamentSelectOptions = useMemo(() => {
        const allLabel = mode === 'admin'
            ? 'All tournaments'
            : t('profile:matches.allTournaments', { defaultValue: 'All tournaments' });
        return [
            { value: '', label: allLabel },
            ...uniqueTournaments.map((tr) => ({
                value: tr.id,
                label: tr.name,
            })),
        ];
    }, [mode, t, uniqueTournaments]);

    const activeView: TeamMatchView = urlView ?? resolvedView;

    useEffect(() => {
        let cancelled = false;
        const seq = ++requestSeqRef.current;
        const isAppending = appendNextRef.current;
        appendNextRef.current = false;

        const loadMatches = async () => {
            if (isAppending) {
                setLoadingMore(true);
            } else {
                setLoading(true);
            }
            setError(false);

            try {
                const params: GetTeamMatchesParams = {
                    page: effectivePage,
                    size: PAGE_SIZE,
                };
                // When ?matches= is absent on initial load, omit view so backend resolves default.
                // Subsequent page changes send the resolved view explicitly.
                if (urlView !== null) {
                    params.view = urlView;
                } else if (effectivePage > 0 && hasResolvedViewRef.current) {
                    params.view = resolvedView;
                }
                if (selectedTournamentId) {
                    params.tournamentId = selectedTournamentId;
                }

                const response = mode === 'admin'
                    ? await fetchAdminTeamMatches(teamId, params)
                    : await publicProfileApi.getTeamMatches(teamIdOrSlug, params);

                if (cancelled || seq !== requestSeqRef.current) return;

                setData(response);
                setCounts(response.counts ?? { upcoming: 0, results: 0 });
                if (response.view === 'upcoming' || response.view === 'results') {
                    setResolvedView(response.view);
                    hasResolvedViewRef.current = true;
                }

                if (isAppending) {
                    setPhoneItems((prev) => {
                        const existingIds = new Set(prev.map((m) => m.id));
                        const next = response.items.filter((m) => !existingIds.has(m.id));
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

        loadMatches();

        return () => {
            cancelled = true;
        };
        // Intentionally omit resolvedView so backend default resolution on initial load does not trigger a duplicate fetch
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [mode, teamId, teamIdOrSlug, urlView, effectivePage, selectedTournamentId, retryTick]);

    const handleViewChange = useCallback((nextView: TeamMatchView) => {
        setResolvedView(nextView);
        hasResolvedViewRef.current = true;
        setPhonePage(0);
        setPhoneItems([]);
        const next = new URLSearchParams(searchParams);
        next.set('matches', nextView);
        next.delete('mpage');
        setSearchParams(next, { replace: true, preventScrollReset: true });
    }, [searchParams, setSearchParams]);

    const handleDesktopPageChange = useCallback((nextPage: number) => {
        const safePage = Math.max(0, nextPage);
        const next = new URLSearchParams(searchParams);
        if (safePage === 0) {
            next.delete('mpage');
        } else {
            // Always persist matches alongside mpage so reloading preserves the resolved view
            next.set('matches', activeView);
            next.set('mpage', String(safePage + 1));
        }
        setSearchParams(next, { replace: true, preventScrollReset: true });
    }, [activeView, searchParams, setSearchParams]);

    const handlePhoneShowMore = useCallback(() => {
        if (!data?.hasNext || loadingMore) return;
        appendNextRef.current = true;
        setPhonePage((prev) => prev + 1);
    }, [data?.hasNext, loadingMore]);

    const handleTournamentChange = useCallback((val: string | number) => {
        const nextTournamentId = String(val || '');
        setSelectedTournamentId(nextTournamentId);
        setPhonePage(0);
        setPhoneItems([]);
        if (isDesktop && searchParams.has('mpage')) {
            const next = new URLSearchParams(searchParams);
            next.delete('mpage');
            setSearchParams(next, { replace: true, preventScrollReset: true });
        }
    }, [isDesktop, searchParams, setSearchParams]);

    const displayedItems = useMemo(() => {
        if (isDesktop) {
            return data?.items ?? [];
        }
        return phoneItems;
    }, [isDesktop, data?.items, phoneItems]);

    const dateGroups = useMemo(() => {
        const groups: Array<{ dateKey: string; matches: PublicMatchFeedItem[] }> = [];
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

    const renderOutcomeChip = (outcome: TeamOutcome) => {
        const labels: Record<TeamOutcome, { short: string; full: string; styles: string }> = {
            W: {
                short: mode === 'admin' ? 'W' : t('profile:matches.outcomeWinShort', { defaultValue: 'W' }),
                full: mode === 'admin' ? 'Win' : t('profile:matches.outcomeWin', { defaultValue: 'Win' }),
                styles: 'bg-emerald-100 text-emerald-800 dark:bg-emerald-900/40 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800',
            },
            L: {
                short: mode === 'admin' ? 'L' : t('profile:matches.outcomeLossShort', { defaultValue: 'L' }),
                full: mode === 'admin' ? 'Loss' : t('profile:matches.outcomeLoss', { defaultValue: 'Loss' }),
                styles: 'bg-red-100 text-red-800 dark:bg-red-900/40 dark:text-red-300 border border-red-200 dark:border-red-800',
            },
            D: {
                short: mode === 'admin' ? 'D' : t('profile:matches.outcomeDrawShort', { defaultValue: 'D' }),
                full: mode === 'admin' ? 'Draw' : t('profile:matches.outcomeDraw', { defaultValue: 'Draw' }),
                styles: 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300 border border-slate-200 dark:border-slate-700',
            },
        };
        const cfg = labels[outcome];
        return (
            <span
                title={cfg.full}
                aria-label={cfg.full}
                className={`inline-flex items-center justify-center min-w-[24px] px-1.5 py-0.5 rounded text-xs font-bold leading-none select-none ${cfg.styles}`}
            >
                {cfg.short}
            </span>
        );
    };

    const switchOptions = useMemo(() => [
        {
            value: 'upcoming' as const,
            label: mode === 'admin' ? 'Upcoming' : t('profile:matches.upcoming', { defaultValue: 'Upcoming' }),
            count: counts.upcoming,
        },
        {
            value: 'results' as const,
            label: mode === 'admin' ? 'Results' : t('profile:matches.results', { defaultValue: 'Results' }),
            count: counts.results,
        },
    ], [mode, t, counts.upcoming, counts.results]);

    const emptyLabel = activeView === 'upcoming'
        ? (mode === 'admin' ? 'No upcoming matches' : t('profile:matches.noUpcoming', { defaultValue: 'No upcoming matches' }))
        : (mode === 'admin' ? 'No results yet' : t('profile:matches.noResults', { defaultValue: 'No results yet' }));

    const totalPages = data?.totalPages ?? 0;
    const currentDisplayPage = (data?.page ?? urlPage) + 1;

    return (
        <div className="space-y-5">
            {/* Controls: Upcoming / Results switch + optional tournament filter */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <SegmentedSwitch<TeamMatchView>
                    value={activeView}
                    onChange={handleViewChange}
                    options={switchOptions}
                    ariaLabel={
                        mode === 'admin'
                            ? 'Match list view'
                            : t('profile:matches.viewAria', { defaultValue: 'Match list view' })
                    }
                    className="self-start"
                />

                {showTournamentFilter && (
                    <div className="w-full sm:w-64 min-w-0">
                        <Select
                            aria-label={
                                mode === 'admin'
                                    ? 'Filter by tournament'
                                    : t('profile:matches.filterByTournament', { defaultValue: 'Filter by tournament' })
                            }
                            value={selectedTournamentId}
                            onChange={handleTournamentChange}
                            options={tournamentSelectOptions}
                        />
                    </div>
                )}
            </div>

            {/* Loading state */}
            {loading && (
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
                            ? 'Could not load matches.'
                            : t('profile:matches.loadError', { defaultValue: 'Could not load matches.' })}
                    </p>
                    <button
                        type="button"
                        onClick={() => setRetryTick((n) => n + 1)}
                        className="min-h-[44px] inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-white dark:bg-slate-800 border border-line-subtle text-sm font-semibold text-content-primary hover:bg-black/4 dark:hover:bg-white/6 transition-colors"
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
                <div className="rounded-2xl border border-line-subtle bg-surface-sunken/50 py-10 px-4 text-center space-y-2">
                    <CalendarBlank className="w-8 h-8 mx-auto text-content-tertiary" aria-hidden="true" />
                    <p className="text-sm font-medium text-content-secondary">{emptyLabel}</p>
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
                                {group.matches.map((match) => {
                                    const outcome = getTeamOutcome(match, teamId);
                                    const isUnpublishedAdmin = mode === 'admin' && match.tournamentPublished === false;
                                    const showTournamentFooter = !selectedTournamentId && Boolean(match.tournamentName);

                                    const metaExtra = (outcome || isUnpublishedAdmin) ? (
                                        <>
                                            {outcome && renderOutcomeChip(outcome)}
                                            {isUnpublishedAdmin && (
                                                <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-semibold bg-amber-100 text-amber-800 dark:bg-amber-900/40 dark:text-amber-300 border border-amber-200 dark:border-amber-800">
                                                    Not published
                                                </span>
                                            )}
                                        </>
                                    ) : undefined;

                                    return (
                                        <MatchCard
                                            key={match.id}
                                            match={match}
                                            to={mode === 'admin' ? `/dashboard/matches/${match.id}` : `/matches/${match.id}`}
                                            surface={mode === 'admin' ? 'solid' : 'glass'}
                                            highlightTeamId={teamId}
                                            metaExtra={metaExtra}
                                            footer={
                                                showTournamentFooter ? (
                                                    <span className="text-xs font-medium text-content-secondary truncate block">
                                                        {match.tournamentName}
                                                    </span>
                                                ) : undefined
                                            }
                                        />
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
