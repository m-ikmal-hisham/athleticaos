import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Users, Shield, TShirt, ArrowDown, ArrowUp } from '@phosphor-icons/react';
import { useTranslation } from 'react-i18next';
import { GlassCard } from '@/components/GlassCard';
import { PublicMatchDetail, PublicMatchLineups, PublicLineupEntry, publicTournamentApi } from '../../../api/public.api';
import { getPositionName, getPositionGroup, RugbyFormat } from '@/utils/rugbyPositions';
import { getPlayerProfileHref, getTeamProfileHref } from '@/utils/matchLinks';

interface MatchLineupsProps {
    match: PublicMatchDetail;
}

export const MatchLineups = ({ match }: MatchLineupsProps) => {
    const { t } = useTranslation(['match', 'common']);
    const [lineups, setLineups] = useState<PublicMatchLineups | null>(null);
    const [loading, setLoading] = useState(true);
    const [activeTeam, setActiveTeam] = useState<'home' | 'away'>('home');

    const isCompleted = match.status?.toUpperCase() === 'COMPLETED';

    // Heuristic fallback format from match duration
    const getFallbackFormat = (): RugbyFormat => {
        const duration = match.matchDuration || 80;
        if (duration <= 16) return 'SEVENS';
        if (duration <= 30) return 'TENS';
        return 'XV';
    };

    const getFormatForTeam = (startersCount: number): RugbyFormat => {
        if (startersCount === 7) return 'SEVENS';
        if (startersCount === 10) return 'TENS';
        if (startersCount === 15) return 'XV';
        return getFallbackFormat();
    };

    const getStartingTitle = (format: RugbyFormat) => {
        switch (format) {
            case 'SEVENS': return t('match:lineup.startingSevens');
            case 'TENS': return t('match:lineup.startingTens');
            case 'XV': return t('match:lineup.startingXv');
            default: return t('match:lineup.startingLineup');
        }
    };

    useEffect(() => {
        const loadLineups = async () => {
            try {
                const data = await publicTournamentApi.getMatchLineups(match.id);
                if (data) {
                    const normalizeLineup = (lineup: PublicLineupEntry[]) => {
                        const starters = lineup.filter(p => p.role === 'STARTER');
                        const hasZeroIndex = starters.some(p => p.orderIndex === 0);
                        if (hasZeroIndex) {
                            return lineup.map(p => p.role === 'STARTER' ? { ...p, orderIndex: p.orderIndex != null ? p.orderIndex + 1 : undefined } : p);
                        }
                        return lineup;
                    };
                    data.homeLineup = normalizeLineup(data.homeLineup);
                    data.awayLineup = normalizeLineup(data.awayLineup);
                }
                setLineups(data);
            } catch (error) {
                console.error('Failed to load lineups:', error);
            } finally {
                setLoading(false);
            }
        };

        loadLineups();
    }, [match.id]);

    if (loading) {
        return (
            <GlassCard className="p-8">
                <div className="animate-pulse space-y-4">
                    <div className="h-6 bg-slate-200 dark:bg-slate-700 rounded w-1/3" />
                    <div className="space-y-3">
                        {[...Array(8)].map((_, i) => (
                            <div key={i} className="h-10 bg-slate-100 dark:bg-slate-800 rounded-lg" />
                        ))}
                    </div>
                </div>
            </GlassCard>
        );
    }

    if (!lineups || (lineups.homeLineup.length === 0 && lineups.awayLineup.length === 0)) {
        return (
            <GlassCard className="p-8 text-center">
                <Users className="w-12 h-12 mx-auto text-black/60 dark:text-white/60 mb-3" />
                <h3 className="text-lg font-bold text-slate-900 dark:text-white mb-1">{t('match:lineup.notAvailable')}</h3>
                <p className="text-sm text-slate-500 dark:text-slate-400">{t('match:lineup.notAvailableHint')}</p>
            </GlassCard>
        );
    }

    const renderPlayerRow = (player: PublicLineupEntry, index: number, isStarter: boolean, teamFormat: RugbyFormat) => {
        const positionName = isStarter ? getPositionName(player.orderIndex, teamFormat) : '';
        const hasJersey = player.jerseyNumber != null && player.jerseyNumber > 0;
        const playerHref = getPlayerProfileHref(player);

        return (
            <div
                key={`${player.orderIndex ?? index}-${index}`}
                className={`
                    relative min-h-[44px] flex items-center gap-3 px-4 py-3 rounded-xl transition-all
                    ${playerHref ? 'group' : ''}
                    ${isStarter
                        ? 'bg-white/70 dark:bg-white/5 border border-slate-200/50 dark:border-white/10 hover:shadow-md hover:border-slate-300 dark:hover:border-white/20'
                        : 'bg-slate-50/50 dark:bg-white/[0.02] border border-slate-100/50 dark:border-white/5 hover:bg-slate-100/50 dark:hover:bg-white/5'}
                `}
            >
                {/* Order Index / Position Number */}
                <div className={`
                    flex-shrink-0 w-8 h-8 rounded-lg flex items-center justify-center text-xs font-bold
                    ${isStarter
                        ? 'bg-slate-900 dark:bg-white text-white dark:text-slate-900'
                        : 'bg-slate-200 dark:bg-slate-700 text-slate-600 dark:text-slate-300'}
                `}>
                    {player.orderIndex || (isStarter ? index + 1 : '—')}
                </div>

                {/* Player Info */}
                <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-1.5 flex-wrap">
                        {playerHref ? (
                            <Link
                                to={playerHref}
                                className={`inline-flex min-h-0 min-w-0 max-w-full font-semibold rounded-sm group-hover:underline hover:underline focus-visible:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint focus-visible:ring-offset-1 after:content-[''] after:absolute after:inset-0 after:rounded-xl ${isStarter ? 'text-slate-900 dark:text-white' : 'text-slate-700 dark:text-slate-300'}`}
                            >
                                <span className="truncate">{player.playerName}</span>
                            </Link>
                        ) : (
                            <span className={`font-semibold truncate ${isStarter ? 'text-slate-900 dark:text-white' : 'text-slate-700 dark:text-slate-300'}`}>
                                {player.playerRemoved ? t('common:player.removed') : player.playerName}
                            </span>
                        )}
                        {player.captain && (
                            <span className="flex-shrink-0 inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded-md bg-amber-100 dark:bg-amber-900/30 text-amber-700 dark:text-amber-400 text-label border border-amber-200 dark:border-amber-800">
                                <Shield className="w-3 h-3" weight="fill" />
                                {t('match:lineup.captain')}
                            </span>
                        )}

                        {/* Substitution markers in chronological order */}
                        {player.substitutions && player.substitutions.length > 0 ? (
                            player.substitutions.map((sub, sIdx) => {
                                const isOff = sub.direction === 'OFF';
                                const otherName = sub.otherPlayerRemoved
                                    ? t('common:player.removed')
                                    : (sub.otherPlayerName || '');
                                const subText = isOff
                                    ? t('common:lineup.off', { minute: sub.minute }) + ' ' + (sub.otherJerseyNumber != null
                                        ? t('common:lineup.replacedByWithNumber', { name: otherName, number: sub.otherJerseyNumber })
                                        : t('common:lineup.replacedBy', { name: otherName }))
                                    : t('common:lineup.on', { minute: sub.minute }) + ' ' + (sub.otherJerseyNumber != null
                                        ? t('common:lineup.forPlayerWithNumber', { name: otherName, number: sub.otherJerseyNumber })
                                        : t('common:lineup.forPlayer', { name: otherName }));

                                return (
                                    <span
                                        key={sIdx}
                                        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-xs font-medium bg-slate-100 dark:bg-white/10 text-slate-600 dark:text-slate-300 border border-slate-200/60 dark:border-white/10"
                                    >
                                        {isOff ? (
                                            <ArrowDown className="w-3 h-3 text-slate-500 dark:text-slate-400 shrink-0" weight="bold" />
                                        ) : (
                                            <ArrowUp className="w-3 h-3 text-emerald-600 dark:text-emerald-400 shrink-0" weight="bold" />
                                        )}
                                        <span>{subText}</span>
                                    </span>
                                );
                            })
                        ) : !isStarter && isCompleted && !player.played ? (
                            <span className="text-xs text-slate-400 dark:text-slate-500 font-normal">
                                {t('common:lineup.didNotPlay')}
                            </span>
                        ) : null}
                    </div>
                    {/* Starters: position from the format and number (stored text can be from another format) */}
                    {positionName && (
                        <span className="text-xs text-slate-500 dark:text-slate-400 font-medium">
                            {positionName}
                        </span>
                    )}
                </div>

                {/* Jersey Number */}
                <div className={`
                    flex-shrink-0 flex items-center justify-center gap-1 px-2.5 py-1 rounded-lg text-xs font-bold min-w-[2.5rem]
                    ${hasJersey
                        ? 'bg-slate-100 dark:bg-white/10 text-slate-700 dark:text-slate-200 border border-slate-200 dark:border-white/10'
                        : 'bg-amber-50 dark:bg-amber-900/20 text-amber-600 dark:text-amber-400 border border-amber-200 dark:border-amber-800'}
                `}>
                    <TShirt className="w-3 h-3" weight={hasJersey ? 'fill' : 'bold'} />
                    {hasJersey ? player.jerseyNumber : '—'}
                </div>
            </div>
        );
    };

    const renderTeamLineup = (
        teamLineup: PublicLineupEntry[]
    ) => {
        const starters = teamLineup
            .filter(p => p.role === 'STARTER')
            .sort((a, b) => (a.orderIndex || 999) - (b.orderIndex || 999));
        const bench = teamLineup
            .filter(p => p.role === 'BENCH' || p.role === 'RESERVE')
            .sort((a, b) => (a.orderIndex || 999) - (b.orderIndex || 999));

        const teamFormat = getFormatForTeam(starters.length);

        // Group starters by position group
        const forwards = starters.filter(p => getPositionGroup(p.orderIndex, teamFormat) === 'Forwards');
        const backs = starters.filter(p => getPositionGroup(p.orderIndex, teamFormat) === 'Backs');
        const ungrouped = starters.filter(p => getPositionGroup(p.orderIndex, teamFormat) === '');

        return (
            <div className="space-y-6">
                {/* Starters */}
                <div>
                    <div className="flex items-center gap-2 mb-3">
                        <h4 className="text-sm font-bold text-content-primary uppercase tracking-wider">
                            {getStartingTitle(teamFormat)}
                        </h4>
                        <span className="text-xs text-slate-400 font-medium">
                            {t('match:lineup.playersCount', { count: starters.length })}
                        </span>
                    </div>

                    {/* Forwards */}
                    {forwards.length > 0 && (
                        <div className="mb-4">
                            <div className="text-label text-slate-400 dark:text-slate-500 mb-2 px-1">
                                {t('match:lineup.forwards')}
                            </div>
                            <div className="space-y-1.5">
                                {forwards.map((p, i) => renderPlayerRow(p, i, true, teamFormat))}
                            </div>
                        </div>
                    )}

                    {/* Backs */}
                    {backs.length > 0 && (
                        <div className="mb-4">
                            <div className="text-label text-slate-400 dark:text-slate-500 mb-2 px-1">
                                {t('match:lineup.backs')}
                            </div>
                            <div className="space-y-1.5">
                                {backs.map((p, i) => renderPlayerRow(p, i, true, teamFormat))}
                            </div>
                        </div>
                    )}

                    {/* Ungrouped (fallback) */}
                    {ungrouped.length > 0 && forwards.length === 0 && backs.length === 0 && (
                        <div className="space-y-1.5">
                            {ungrouped.map((p, i) => renderPlayerRow(p, i, true, teamFormat))}
                        </div>
                    )}
                </div>

                {/* Bench / Substitutes */}
                {bench.length > 0 && (
                    <div>
                        <div className="flex items-center gap-2 mb-3">
                            <h4 className="text-sm font-bold text-content-secondary uppercase tracking-wider">
                                {t('match:lineup.replacements')}
                            </h4>
                            <span className="text-xs text-slate-400 font-medium">
                                {t('match:lineup.playersCount', { count: bench.length })}
                            </span>
                        </div>
                        <div className="space-y-1.5">
                            {bench.map((p, i) => renderPlayerRow(p, i, false, teamFormat))}
                        </div>
                    </div>
                )}
            </div>
        );
    };

    const homeLineup = lineups.homeLineup || [];
    const awayLineup = lineups.awayLineup || [];
    const homeTeamHref = getTeamProfileHref(match.homeTeamId);
    const awayTeamHref = getTeamProfileHref(match.awayTeamId);

    return (
        <div className="space-y-6">
            {/* Mobile Team Switcher */}
            <div className="lg:hidden">
                <div className="flex p-1 bg-slate-100/80 dark:bg-white/5 rounded-xl border border-slate-200/50 dark:border-white/10 backdrop-blur-sm">
                    <button
                        onClick={() => setActiveTeam('home')}
                        className={`
                            flex-1 min-h-[44px] px-4 py-2.5 rounded-lg font-semibold text-sm transition-all flex items-center justify-center
                            ${activeTeam === 'home'
                                ? 'bg-white dark:bg-white/10 text-navy dark:text-navy-tint shadow-sm ring-1 ring-black/5 dark:ring-white/10'
                                : 'text-slate-500 dark:text-slate-400 hover:text-slate-700 dark:hover:text-slate-300'}
                        `}
                    >
                        <span className={`inline-block w-2 h-2 rounded-full mr-2 ${activeTeam === 'home' ? 'bg-navy' : 'bg-slate-300 dark:bg-slate-600'}`} />
                        {match.homeTeamShortName || match.homeTeamName}
                    </button>
                    <button
                        onClick={() => setActiveTeam('away')}
                        className={`
                            flex-1 min-h-[44px] px-4 py-2.5 rounded-lg font-semibold text-sm transition-all flex items-center justify-center
                            ${activeTeam === 'away'
                                ? 'bg-white dark:bg-white/10 text-red-600 dark:text-red-400 shadow-sm ring-1 ring-black/5 dark:ring-white/10'
                                : 'text-slate-500 dark:text-slate-400 hover:text-slate-700 dark:hover:text-slate-300'}
                        `}
                    >
                        <span className={`inline-block w-2 h-2 rounded-full mr-2 ${activeTeam === 'away' ? 'bg-red-500' : 'bg-slate-300 dark:bg-slate-600'}`} />
                        {match.awayTeamShortName || match.awayTeamName}
                    </button>
                </div>
            </div>

            {/* Desktop: Side-by-side | Mobile: Active team only */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                {/* Home Team */}
                <div className={`${activeTeam !== 'home' ? 'hidden lg:block' : ''}`}>
                    <GlassCard className="p-5 md:p-6">
                        <div className="flex items-center gap-3 mb-5 pb-4 border-b border-line-subtle">
                            <div className={homeTeamHref ? 'relative min-h-[44px] flex flex-col justify-center' : undefined}>
                                <h3 className="text-base font-bold text-content-primary">
                                    {homeTeamHref ? (
                                        <Link
                                            to={homeTeamHref}
                                            className="rounded-sm hover:underline focus-visible:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint focus-visible:ring-offset-2 after:content-[''] after:absolute after:inset-0"
                                        >
                                            {match.homeTeamName}
                                        </Link>
                                    ) : (
                                        match.homeTeamName
                                    )}
                                </h3>
                                <span className="text-xs text-content-secondary font-medium uppercase tracking-wider">
                                    {t('match:lineup.home')}
                                </span>
                            </div>
                        </div>
                        {homeLineup.length > 0 ? (
                            renderTeamLineup(homeLineup)
                        ) : (
                            <p className="text-sm text-content-tertiary text-center py-8">{t('match:lineup.notSubmitted')}</p>
                        )}
                    </GlassCard>
                </div>

                {/* Away Team */}
                <div className={`${activeTeam !== 'away' ? 'hidden lg:block' : ''}`}>
                    <GlassCard className="p-5 md:p-6">
                        <div className="flex items-center gap-3 mb-5 pb-4 border-b border-line-subtle">
                            <div className={awayTeamHref ? 'relative min-h-[44px] flex flex-col justify-center' : undefined}>
                                <h3 className="text-base font-bold text-content-primary">
                                    {awayTeamHref ? (
                                        <Link
                                            to={awayTeamHref}
                                            className="rounded-sm hover:underline focus-visible:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint focus-visible:ring-offset-2 after:content-[''] after:absolute after:inset-0"
                                        >
                                            {match.awayTeamName}
                                        </Link>
                                    ) : (
                                        match.awayTeamName
                                    )}
                                </h3>
                                <span className="text-xs text-content-secondary font-medium uppercase tracking-wider">
                                    {t('match:lineup.away')}
                                </span>
                            </div>
                        </div>
                        {awayLineup.length > 0 ? (
                            renderTeamLineup(awayLineup)
                        ) : (
                            <p className="text-sm text-content-tertiary text-center py-8">{t('match:lineup.notSubmitted')}</p>
                        )}
                    </GlassCard>
                </div>
            </div>
        </div>
    );
};
