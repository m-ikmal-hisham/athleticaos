import React, { useEffect, useState, useMemo } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { publicTournamentApi, PublicTournamentStats, PublicPlayerStatEntry } from '../../../api/public.api';
import { CircleNotch, Shield, MagnifyingGlass, CaretDown, CaretUp } from '@phosphor-icons/react';
import { GlassCard } from '@/components/GlassCard';

interface PublicStatsProps {
    tournamentId: string;
    categoryId?: string;
}

// Reusable expandable player list with search
interface PlayerListSectionProps {
    players: PublicPlayerStatEntry[];
    renderRow: (player: PublicPlayerStatEntry, idx: number) => React.ReactNode;
    emptyIcon?: React.ReactNode;
    emptyMessage?: string;
    defaultVisible?: number;
}

const PlayerListSection: React.FC<PlayerListSectionProps> = ({
    players,
    renderRow,
    emptyIcon,
    emptyMessage,
    defaultVisible = 5,
}) => {
    const { t } = useTranslation(['tournament', 'common']);
    const [search, setSearch] = useState('');
    const [expanded, setExpanded] = useState(false);

    const filtered = useMemo(() => {
        if (!search.trim()) return players;
        const q = search.toLowerCase();
        const removedLabel = t('common:player.removed').toLowerCase();
        return players.filter((p) => {
            const nameText = p.playerRemoved ? removedLabel : (p.name || '').toLowerCase();
            return nameText.includes(q) || (p.teamName && p.teamName.toLowerCase().includes(q));
        });
    }, [players, search, t]);

    const isSearchActive = search.trim().length > 0;
    const visible = isSearchActive || expanded ? filtered : filtered.slice(0, defaultVisible);
    const hasMore = !isSearchActive && filtered.length > defaultVisible;

    if (players.length === 0) {
        return (
            <div className="h-32 flex flex-col items-center justify-center text-content-secondary">
                {emptyIcon || <Shield className="w-8 h-8 mb-2" />}
                <span className="text-sm">{emptyMessage || t('stats.noData')}</span>
            </div>
        );
    }

    return (
        <div className="flex flex-col gap-3">
            {/* Search input */}
            <div className="relative">
                <MagnifyingGlass className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-content-tertiary pointer-events-none" />
                <input
                    enterKeyHint="search"
                    type="text"
                    value={search}
                    onChange={(e) => setSearch(e.target.value)}
                    placeholder={t('stats.searchPlaceholder')}
                    aria-label={t('stats.searchPlaceholder')}
                    className="w-full pl-9 pr-3 py-2 text-sm rounded-[10px] bg-surface-sunken border border-line-strong text-content-primary placeholder:text-content-tertiary transition-colors"
                />
            </div>

            {/* Player rows */}
            <div className="divide-y divide-line-subtle">
                {visible.map((player, idx) => (
                    <React.Fragment key={`${player.playerId ?? 'removed'}-${idx}`}>
                        {renderRow(player, idx)}
                    </React.Fragment>
                ))}
            </div>

            {/* Show more / show less toggle */}
            {hasMore && (
                <button
                    type="button"
                    onClick={() => setExpanded(!expanded)}
                    className="flex items-center justify-center gap-1.5 min-h-[44px] text-xs font-semibold text-brand-text [@media(hover:hover)]:hover:bg-surface-sunken transition-colors py-2 rounded-[10px] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
                >
                    {expanded ? (
                        <>
                            <CaretUp className="w-3 h-3" weight="bold" aria-hidden="true" />
                            {t('stats.showLess')}
                        </>
                    ) : (
                        <>
                            <CaretDown className="w-3 h-3" weight="bold" aria-hidden="true" />
                            {t('stats.showAll', { count: filtered.length })}
                        </>
                    )}
                </button>
            )}

            {/* No results from search */}
            {isSearchActive && filtered.length === 0 && (
                <div className="text-center text-sm text-content-secondary py-4">
                    {t('stats.noMatchSearch', { search })}
                </div>
            )}
        </div>
    );
};

interface PlayerRowContainerProps {
    player: PublicPlayerStatEntry;
    children: React.ReactNode;
}

const PlayerRowContainer: React.FC<PlayerRowContainerProps> = ({ player, children }) => {
    const isLinked = !player.playerRemoved && Boolean(player.playerId);
    const baseClasses = 'flex items-center justify-between gap-3 py-2.5 px-2 min-h-[44px]';

    if (isLinked) {
        return (
            <Link
                to={`/players/${player.playerId}`}
                className={`${baseClasses} [@media(hover:hover)]:hover:bg-surface-sunken transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-navy dark:focus-visible:ring-navy-tint`}
            >
                {children}
            </Link>
        );
    }

    return <div className={baseClasses}>{children}</div>;
};

// Main Component
export const PublicStats: React.FC<PublicStatsProps> = ({ tournamentId, categoryId }) => {
    const { t } = useTranslation(['tournament', 'common']);
    const [stats, setStats] = useState<PublicTournamentStats | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState<string | null>(null);

    useEffect(() => {
        let active = true;
        const fetchStats = async () => {
            setLoading(true);
            try {
                const data = await publicTournamentApi.getTournamentStats(tournamentId, categoryId);
                if (!active) return;
                setStats(data);
                setError(null);
            } catch (err) {
                if (!active) return;
                console.error('Failed to load stats', err);
                setError(t('stats.loadError'));
            } finally {
                if (active) setLoading(false);
            }
        };

        if (tournamentId) {
            fetchStats();
        }
        return () => { active = false; };
    }, [tournamentId, categoryId, t]);

    if (loading) {
        return (
            <div className="flex justify-center items-center py-12">
                <CircleNotch className="w-8 h-8 animate-spin text-content-primary" />
            </div>
        );
    }

    if (error || !stats) {
        return (
            <div className="text-center py-12 text-content-secondary">
                {error || t('stats.noStatsRecorded')}
            </div>
        );
    }

    // Point scorers: exclude players with 0 points on the client side
    const pointScorers: PublicPlayerStatEntry[] = stats.topScorers.filter((p) => p.totalPoints > 0);

    // Derive try scorers: prefer dedicated list, fallback to re-sorting topScorers
    const tryScorers: PublicPlayerStatEntry[] = (stats.topTryScorers && stats.topTryScorers.length > 0)
        ? stats.topTryScorers
        : [...stats.topScorers].sort((a, b) => b.tries - a.tries).filter((p) => p.tries > 0);

    // Checking if we have any data to show
    const hasData = stats.topScorers.length > 0 || stats.topOffenders.length > 0 || tryScorers.length > 0;
    const totalYellowCards = stats.totalYellowCards ?? stats.topOffenders.reduce((total, player) => total + player.yellowCards, 0);
    const totalRedCards = stats.totalRedCards ?? stats.topOffenders.reduce((total, player) => total + player.redCards, 0);
    const totalDoubleYellowRedCards = stats.totalDoubleYellowRedCards ?? 0;
    const totalStraightRedCards = stats.totalStraightRedCards ?? Math.max(0, totalRedCards - totalDoubleYellowRedCards);
    const disciplinedPlayers = stats.topOffenders.filter((player) => player.yellowCards > 0 || player.redCards > 0).length;

    if (!hasData) {
        return (
            <div className="text-center py-12 text-content-secondary">
                {t('stats.noStatsRecorded')}
            </div>
        );
    }

    const formatScoringBreakdown = (player: PublicPlayerStatEntry) => {
        const parts: string[] = [];
        if (player.tries > 0) parts.push(t('stats.tryCount', { count: player.tries }));
        if (player.conversions > 0) parts.push(t('stats.conversionCount', { count: player.conversions }));
        if (player.penalties > 0) parts.push(t('stats.penaltyCount', { count: player.penalties }));
        if (player.dropGoals > 0) parts.push(t('stats.dropGoalCount', { count: player.dropGoals }));
        return parts.join(', ');
    };

    return (
        <div className="space-y-6 animate-in fade-in duration-500">
            {/* Tournament Global Summary Stats */}
            <GlassCard className="overflow-hidden">
                <div className="grid grid-cols-2 md:grid-cols-4">
                    <div className="p-4 text-center border-b border-r border-line-subtle md:border-b-0">
                        <div className="text-stat tabular-nums text-content-primary">{stats.totalTries ?? 0}</div>
                        <div className="mt-1 text-xs font-medium text-content-secondary">{t('stats.tries')}</div>
                    </div>
                    <div className="p-4 text-center border-b border-line-subtle md:border-b-0 md:border-r">
                        <div className="text-stat tabular-nums text-content-primary">{stats.totalPoints ?? 0}</div>
                        <div className="mt-1 text-xs font-medium text-content-secondary">{t('stats.points')}</div>
                    </div>
                    <div className="p-4 text-center border-r border-line-subtle">
                        <div className="text-stat tabular-nums text-content-primary">{stats.totalConversions ?? 0}</div>
                        <div className="mt-1 text-xs font-medium text-content-secondary">{t('stats.conversions')}</div>
                    </div>
                    <div className="p-4 text-center">
                        <div className="text-stat tabular-nums text-content-primary">{stats.totalPenalties ?? 0}</div>
                        <div className="mt-1 text-xs font-medium text-content-secondary">{t('stats.penalties')}</div>
                    </div>
                </div>
            </GlassCard>

            {/* Top Point Scorers */}
            <GlassCard className="p-6">
                <h3 className="text-h3 text-content-primary mb-4">
                    {t('stats.topPointScorers')}
                </h3>

                <PlayerListSection
                    players={pointScorers}
                    emptyMessage={t('stats.noScoringData')}
                    renderRow={(player) => {
                        const displayName = player.playerRemoved ? t('common:player.removed') : player.name;
                        const breakdown = formatScoringBreakdown(player);
                        return (
                            <PlayerRowContainer player={player}>
                                <div className="flex-1 min-w-0">
                                    <div className="text-sm font-semibold text-content-primary break-words">{displayName}</div>
                                    <div className="text-xs text-content-secondary break-words">{player.teamName}</div>
                                    {breakdown && (
                                        <div className="mt-0.5 text-xs text-content-secondary leading-snug break-words">
                                            {breakdown}
                                        </div>
                                    )}
                                </div>
                                <div className="shrink-0 text-right tabular-nums">
                                    <div className="text-base font-bold text-content-primary">{player.totalPoints}</div>
                                    <div className="text-xs text-content-secondary">{t('stats.pts')}</div>
                                </div>
                            </PlayerRowContainer>
                        );
                    }}
                />
            </GlassCard>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                {/* Discipline (Cards) */}
                <GlassCard className="p-6">
                    <h3 className="text-h3 text-content-primary mb-4">
                        {t('stats.discipline')}
                    </h3>

                    <div
                        className="rounded-[10px] border border-line-subtle grid grid-cols-2 xl:grid-cols-4 mb-4 overflow-hidden"
                        aria-label={t('stats.disciplineSummary')}
                    >
                        <div className="p-3 text-center border-b border-r border-line-subtle xl:border-b-0">
                            <div className="text-h2 tabular-nums text-content-primary">{totalYellowCards}</div>
                            <div className="mt-1 inline-flex items-center justify-center gap-1.5 text-xs text-content-secondary">
                                <span className="w-2 h-3 rounded-[2px] bg-card-yellow border border-line-subtle inline-block shrink-0" aria-hidden="true" />
                                <span>{t('stats.yellow')}</span>
                            </div>
                        </div>
                        <div className="p-3 text-center border-b border-line-subtle xl:border-b-0 xl:border-r">
                            <div className="text-h2 tabular-nums text-content-primary">{totalDoubleYellowRedCards}</div>
                            <div className="mt-1 inline-flex items-center justify-center gap-1.5 text-xs text-content-secondary">
                                <span className="inline-flex items-center gap-0.5 shrink-0" aria-hidden="true">
                                    <span className="w-2 h-3 rounded-[2px] bg-card-yellow border border-line-subtle inline-block" />
                                    <span className="w-2 h-3 rounded-[2px] bg-crimson inline-block" />
                                </span>
                                <span>{t('stats.doubleYellow')}</span>
                            </div>
                        </div>
                        <div className="p-3 text-center border-r border-line-subtle">
                            <div className="text-h2 tabular-nums text-content-primary">{totalStraightRedCards}</div>
                            <div className="mt-1 inline-flex items-center justify-center gap-1.5 text-xs text-content-secondary">
                                <span className="w-2 h-3 rounded-[2px] bg-crimson inline-block shrink-0" aria-hidden="true" />
                                <span>{t('stats.straightRed')}</span>
                            </div>
                        </div>
                        <div className="p-3 text-center">
                            <div className="text-h2 tabular-nums text-content-primary">{disciplinedPlayers}</div>
                            <div className="mt-1 text-xs text-content-secondary">{t('stats.players')}</div>
                        </div>
                    </div>

                    <PlayerListSection
                        players={stats.topOffenders}
                        emptyIcon={<Shield className="w-8 h-8 mb-2" />}
                        emptyMessage={t('stats.cleanPlay')}
                        renderRow={(player) => {
                            const displayName = player.playerRemoved ? t('common:player.removed') : player.name;
                            return (
                                <PlayerRowContainer player={player}>
                                    <div className="flex-1 min-w-0">
                                        <div className="text-sm font-semibold text-content-primary break-words">{displayName}</div>
                                        <div className="text-xs text-content-secondary break-words">{player.teamName}</div>
                                    </div>
                                    <div className="flex items-center gap-3 shrink-0 tabular-nums">
                                        {player.redCards > 0 && (
                                            <span
                                                className="inline-flex items-center gap-1.5 text-sm font-semibold text-content-primary"
                                                title={t('stats.redCardCount', { count: player.redCards })}
                                            >
                                                <span className="w-2.5 h-3.5 rounded-[2px] bg-crimson inline-block shrink-0" aria-hidden="true" />
                                                <span aria-hidden="true">{player.redCards}</span>
                                                <span className="sr-only">{t('stats.redCardCount', { count: player.redCards })}</span>
                                            </span>
                                        )}
                                        {player.yellowCards > 0 && (
                                            <span
                                                className="inline-flex items-center gap-1.5 text-sm font-semibold text-content-primary"
                                                title={t('stats.yellowCardCount', { count: player.yellowCards })}
                                            >
                                                <span className="w-2.5 h-3.5 rounded-[2px] bg-card-yellow border border-line-subtle inline-block shrink-0" aria-hidden="true" />
                                                <span aria-hidden="true">{player.yellowCards}</span>
                                                <span className="sr-only">{t('stats.yellowCardCount', { count: player.yellowCards })}</span>
                                            </span>
                                        )}
                                    </div>
                                </PlayerRowContainer>
                            );
                        }}
                    />
                </GlassCard>

                {/* Top Try Scorers */}
                <GlassCard className="p-6">
                    <h3 className="text-h3 text-content-primary mb-4">
                        {t('stats.topTryScorers')}
                    </h3>

                    <PlayerListSection
                        players={tryScorers}
                        emptyMessage={t('stats.noTriesScored')}
                        renderRow={(player) => {
                            const displayName = player.playerRemoved ? t('common:player.removed') : player.name;
                            return (
                                <PlayerRowContainer player={player}>
                                    <div className="flex-1 min-w-0">
                                        <div className="text-sm font-semibold text-content-primary break-words">{displayName}</div>
                                        <div className="text-xs text-content-secondary break-words">{player.teamName}</div>
                                    </div>
                                    <div className="text-base font-bold tabular-nums text-content-primary shrink-0">
                                        {player.tries}
                                    </div>
                                </PlayerRowContainer>
                            );
                        }}
                    />
                </GlassCard>
            </div>
        </div>
    );
};
