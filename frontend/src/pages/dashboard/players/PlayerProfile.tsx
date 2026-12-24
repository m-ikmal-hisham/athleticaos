import { useCallback, useState, useEffect } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Button } from '@/components/Button';
import { GlassCard } from '@/components/GlassCard';
import { Target, TrendUp, Medal, Trash, PencilSimple, ArrowSquareOut } from '@phosphor-icons/react';
import { fetchPlayerById, fetchPlayerStats, fetchAdminPlayerMatches, deletePlayer } from '@/api/players.api';
import type { PlayerMatchHistoryItem, PlayerTournamentSummary } from '@/api/public.api';
import { getOrganisationById } from '@/api/organisations.api';
import { useAuthStore } from '@/store/auth.store';
import { calculateAge } from '@/utils/date';
import { showToast } from '@/lib/customToast';
import { getImageUrl } from '@/utils/image';
import { formatGender, formatTeamShortName } from '@/utils/formatters';
import { CompetitionFilterBar, TournamentFilterOption } from '@/components/common/CompetitionFilterBar';
import { OutcomeChip } from '@/components/common/OutcomeChip';
import { PlayerMatchHistory } from '@/components/player/PlayerMatchHistory';
import { ProfileHero, PositionPitch, getUnitCategory } from '@/components/profile';
import { Breadcrumbs } from '@/components/Breadcrumbs';
import { parseCalendarDate } from '@/utils/malaysiaDate';
import { hasCountedMinutes } from '@/utils/playerMatchMinutes';
import { format } from 'date-fns';
import { enGB } from 'date-fns/locale';

interface PlayerStats {
    matchesPlayed: number;
    totalMinutesPlayed: number;
    totalPoints: number;
    tries: number;
    conversions: number;
    penalties: number;
    dropGoals: number;
    yellowCards: number;
    redCards: number;
}

interface PlayerDetail {
    id: string;
    slug?: string;
    firstName: string;
    lastName: string;
    email: string;
    status: string;
    role: string;
    organisationId?: string;
    organisationName?: string;
    teamNames?: string[];
    position?: string;
    jerseyNumber?: number;
    gender?: string;
    dateOfBirth?: string; // or dob
    dob?: string;
    notes?: string;
    photoUrl?: string;
}

export const PlayerProfile = () => {
    const { id } = useParams<{ id: string }>();
    const navigate = useNavigate();
    const [searchParams, setSearchParams] = useSearchParams();
    const initialTournamentId = searchParams.get('tournamentId') || null;
    const { user } = useAuthStore();
    const isAdmin = user?.roles?.some(r => ['ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_CLUB_ADMIN'].includes(r));

    const [player, setPlayer] = useState<PlayerDetail | null>(null);
    const [stats, setStats] = useState<PlayerStats | null>(null);
    const [overviewMatches, setOverviewMatches] = useState<PlayerMatchHistoryItem[]>([]);
    const [availableTournaments, setAvailableTournaments] = useState<TournamentFilterOption[]>([]);
    const [loading, setLoading] = useState(true);
    const [activeTab, setActiveTab] = useState(() => (searchParams.has('hpage') ? 'matches' : 'overview'));
    const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
    const [isDeleting, setIsDeleting] = useState(false);
    const [selectedTournamentId, setSelectedTournamentId] = useState<string | null>(initialTournamentId);

    // Keep state in sync with URL search params (e.g. browser back/forward)
    useEffect(() => {
        const param = searchParams.get('tournamentId');
        setSelectedTournamentId(param || null);
    }, [searchParams]);

    const { data: orgData } = useQuery({
        queryKey: ['organisation', player?.organisationId],
        queryFn: () => getOrganisationById(player!.organisationId!),
        enabled: Boolean(player?.organisationId),
        staleTime: 5 * 60 * 1000,
    });

    const handleSummaryLoaded = useCallback((summary: PlayerTournamentSummary[]) => {
        setAvailableTournaments(
            summary.map((row) => ({
                id: row.tournamentId,
                name: row.name,
            }))
        );
    }, []);

    const handleTournamentSelect = useCallback((tournamentId: string | null) => {
        setSelectedTournamentId(tournamentId);
        const next = new URLSearchParams(searchParams);
        if (tournamentId) {
            next.set('tournamentId', tournamentId);
        } else {
            next.delete('tournamentId');
        }
        next.delete('hpage');
        setSearchParams(next, { replace: true, preventScrollReset: true });
    }, [searchParams, setSearchParams]);

    useEffect(() => {
        const loadData = async () => {
            if (!id) return;
            try {
                setLoading(true);
                const [playerRes, statsRes] = await Promise.all([
                    fetchPlayerById(id),
                    fetchPlayerStats(id, selectedTournamentId || undefined).catch(() => ({ data: null })),
                ]);

                const loadedPlayer: PlayerDetail = playerRes.data;
                setPlayer(loadedPlayer);
                setStats(statsRes.data);

                const matchesRes = await fetchAdminPlayerMatches(loadedPlayer.id, {
                    page: 0,
                    size: 5,
                    tournamentId: selectedTournamentId || undefined,
                }).catch(() => null);

                if (matchesRes) {
                    setOverviewMatches(matchesRes.items ?? []);
                    handleSummaryLoaded(matchesRes.summary ?? []);
                } else {
                    setOverviewMatches([]);
                }
            } catch (error) {
                console.error("Failed to load player profile", error);
                showToast.error("Failed to load player profile");
                navigate('/dashboard/players');
            } finally {
                setLoading(false);
            }
        };
        loadData();
    }, [id, navigate, selectedTournamentId, handleSummaryLoaded]);

    const handleConfirmDelete = async () => {
        if (!id) return;
        setIsDeleting(true);
        try {
            await deletePlayer(id);
            showToast.success("Player deleted successfully");
            navigate('/dashboard/players');
        } catch (error) {
            console.error("Failed to delete player", error);
            showToast.error("Failed to delete player");
            setIsDeleting(false);
            setShowDeleteConfirm(false); // Close modal on error to allow retry
        }
    };

    const getInitials = (firstName: string, lastName: string) => {
        return `${firstName.charAt(0)}${lastName.charAt(0)}`.toUpperCase();
    };

    if (loading) {
        return (
            <div className="flex items-center justify-center min-h-[400px]">
                <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-primary-500"></div>
            </div>
        );
    }

    if (!player) return null;

    const dobValue = player.dob || player.dateOfBirth;

    const positionUnit = player.position ? getUnitCategory(player.position, player.jerseyNumber) : null;
    const positionLabel = player.position
        ? (positionUnit ? `${player.position.toUpperCase()} · ${positionUnit}` : player.position.toUpperCase())
        : null;

    return (
        <div className="space-y-6 animate-in fade-in duration-500">
            {/* Profile Hero (compact admin header) */}
            <ProfileHero
                variant="player"
                size="compact"
                primary={orgData?.primaryColor}
                secondary={orgData?.secondaryColor}
                watermark={player.jerseyNumber ? String(player.jerseyNumber) : undefined}
                avatar={player.photoUrl ? getImageUrl(player.photoUrl) : null}
                initials={getInitials(player.firstName, player.lastName)}
                badgeText={player.jerseyNumber}
                title={`${player.firstName} ${player.lastName}`}
                chips={[positionLabel, player.status || 'ACTIVE'].filter(Boolean) as string[]}
                subtitleLinks={[
                    player.organisationName
                        ? { prefix: 'Organisation', label: player.organisationName }
                        : null,
                    player.teamNames && player.teamNames.length > 0
                        ? { prefix: 'Team', label: player.teamNames[0] }
                        : null,
                ].filter(Boolean) as any}
                breadcrumbs={
                    <Breadcrumbs
                        items={[
                            { label: 'Players', path: '/dashboard/players' },
                            { label: `${player.firstName} ${player.lastName}` }
                        ]}
                        variant="on-dark"
                        showMobileBack={true}
                    />
                }
                aside={
                    <PositionPitch
                        position={player.position}
                        jerseyNumber={player.jerseyNumber}
                        primaryColour={orgData?.primaryColor || undefined}
                        secondaryColour={orgData?.secondaryColor || undefined}
                    />
                }
                actions={
                    <>
                        <a
                            href={`/players/${player.slug ?? player.id}`}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white/10 hover:bg-white/20 text-white font-medium text-xs border border-white/20 backdrop-blur-sm transition-colors"
                        >
                            <ArrowSquareOut className="w-3.5 h-3.5" />
                            <span>View public page</span>
                        </a>
                        {isAdmin && (
                            <>
                                <Button size="sm" onClick={() => navigate(`/dashboard/players/${id}/edit`)}>
                                    <PencilSimple className="w-4 h-4 mr-1.5" />
                                    Edit Profile
                                </Button>
                                <Button size="sm" variant="danger" onClick={() => setShowDeleteConfirm(true)}>
                                    <Trash className="w-4 h-4 mr-1.5" />
                                    Delete
                                </Button>
                            </>
                        )}
                    </>
                }
                stats={[
                    { label: 'Appearances', value: stats?.matchesPlayed },
                    { label: 'Points', value: stats?.totalPoints },
                    { label: 'Tries', value: stats?.tries },
                    { label: 'Minutes', value: stats?.totalMinutesPlayed },
                ]}
            />

            <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
                {/* Left Column: Profile Card */}
                <GlassCard className="lg:col-span-1 h-fit p-6 space-y-6">
                    <div className="flex flex-col items-center text-center">
                        {player.photoUrl ? (
                            <img
                                src={getImageUrl(player.photoUrl)}
                                alt={`${player.firstName} ${player.lastName}`}
                                className="w-24 h-24 rounded-full object-cover border-2 border-primary-500/20 mb-4"
                            />
                        ) : (
                            <div className="w-24 h-24 rounded-full bg-navy/10 text-navy dark:bg-navy-tint/15 dark:text-navy-tint flex items-center justify-center text-3xl font-bold border border-navy/20 dark:border-navy-tint/30 mb-4">
                                {getInitials(player.firstName, player.lastName)}
                            </div>
                        )}
                        <h2 className="text-xl font-bold text-foreground">{player.firstName} {player.lastName}</h2>
                        <p className="text-muted-foreground text-sm">{player.email}</p>

                        <div className="flex items-center gap-2 mt-3">
                            <span className={`px-2 py-0.5 rounded text-xs font-bold uppercase tracking-wider ${player.status === 'ACTIVE' ? 'bg-green-500/20 text-green-400' :
                                player.status === 'INACTIVE' ? 'bg-white/10 text-muted-foreground' :
                                    'bg-red-500/20 text-red-400'
                                }`}>
                                {player.status || 'ACTIVE'}
                            </span>
                            {player.jerseyNumber && (
                                <span className="px-2 py-0.5 rounded text-xs font-bold bg-white/5 text-muted-foreground">
                                    #{player.jerseyNumber}
                                </span>
                            )}
                        </div>
                    </div>

                    <div className="space-y-4 pt-6 border-t border-white/10">
                        <div>
                            <p className="text-xs text-muted-foreground uppercase tracking-wider font-semibold mb-1">Organisation</p>
                            <p className="text-foreground">{player.organisationName || '—'}</p>
                        </div>
                        <div>
                            <p className="text-xs text-muted-foreground uppercase tracking-wider font-semibold mb-1">Teams</p>
                            <div className="flex flex-wrap gap-2">
                                {player.teamNames && player.teamNames.length > 0 ? (
                                    player.teamNames.map((team, idx) => (
                                        <span key={idx} className={`px-2 py-1 rounded-md text-xs inline-flex items-center gap-1.5 ${
                                            idx === 0
                                                ? 'bg-emerald-500/15 border border-emerald-500/30 text-emerald-400 font-semibold'
                                                : 'bg-white/5 border border-white/10 text-foreground'
                                        }`}>
                                            {idx === 0 && <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 shrink-0" />}
                                            {team}
                                        </span>
                                    ))
                                ) : (
                                    <p className="text-sm text-muted-foreground">—</p>
                                )}
                            </div>
                        </div>
                    </div>

                    <div className="space-y-3 pt-6 border-t border-white/10">
                        {player.position && (
                            <div className="flex justify-between text-sm">
                                <span className="text-muted-foreground">Position</span>
                                <span className="text-foreground font-medium">{player.position}</span>
                            </div>
                        )}
                        {player.gender && (
                            <div className="flex justify-between text-sm">
                                <span className="text-muted-foreground">Gender</span>
                                <span className="text-foreground font-medium">{formatGender(player.gender)}</span>
                            </div>
                        )}
                        {dobValue && (
                            <div className="flex justify-between text-sm">
                                <span className="text-muted-foreground">Age</span>
                                <span className="text-foreground font-medium">{calculateAge(dobValue)} yrs</span>
                            </div>
                        )}
                    </div>
                </GlassCard>

                {/* Right Column: Stats & Tabs */}
                <div className="lg:col-span-2 space-y-6">
                    {/* Tabs */}
                    <div className="flex border-b border-white/10">
                        {['Overview', 'Matches', 'Stats'].map((tab) => (
                            <button
                                key={tab}
                                onClick={() => setActiveTab(tab.toLowerCase())}
                                className={`px-6 py-3 text-sm font-medium transition-colors relative ${activeTab === tab.toLowerCase()
                                    ? 'text-primary-500'
                                    : 'text-muted-foreground hover:text-foreground'
                                    }`}
                            >
                                {tab}
                                {activeTab === tab.toLowerCase() && (
                                    <div className="absolute bottom-0 left-0 right-0 h-0.5 bg-primary-500" />
                                )}
                            </button>
                        ))}
                    </div>

                    {/* Tournament Filter */}
                    {availableTournaments.length > 0 ? (
                        <div className="pt-2 min-w-0 max-w-full">
                            <CompetitionFilterBar
                                tournaments={availableTournaments}
                                selectedTournamentId={selectedTournamentId}
                                onSelect={(id) => handleTournamentSelect(id)}
                                allLabel="All-Time Career"
                                variant="admin"
                            />
                        </div>
                    ) : selectedTournamentId ? (
                        <div className="flex items-center gap-3 px-1 pt-2">
                            <span className="text-xs font-semibold text-muted-foreground uppercase tracking-wider">Viewing:</span>
                            <span className="text-sm font-medium text-primary-500">Tournament-Scoped Stats</span>
                            <button
                                onClick={() => handleTournamentSelect(null)}
                                className="text-xs text-muted-foreground hover:text-foreground underline transition-colors"
                            >
                                View All-Time Career
                            </button>
                        </div>
                    ) : null}

                    {activeTab === 'matches' ? (
                        <GlassCard className="p-6">
                            <PlayerMatchHistory
                                mode="admin"
                                playerId={player.id}
                                playerIdOrSlug={player.id}
                                selectedTournamentId={selectedTournamentId}
                                onTournamentSelect={handleTournamentSelect}
                                onSummaryLoaded={handleSummaryLoaded}
                            />
                        </GlassCard>
                    ) : stats ? (
                        <>
                            {activeTab === 'overview' && (
                                <div className="space-y-6">
                                    <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                                        <GlassCard className="p-6 flex items-center gap-4">
                                            <div className="w-12 h-12 rounded-full bg-blue-500/10 text-navy dark:text-navy-tint flex items-center justify-center">
                                                <Target className="w-6 h-6" />
                                            </div>
                                            <div>
                                                <p className="text-stat text-foreground">{stats.matchesPlayed}</p>
                                                <p className="text-sm text-muted-foreground">Matches</p>
                                            </div>
                                        </GlassCard>
                                        <GlassCard className="p-6 flex items-center gap-4">
                                            <div className="w-12 h-12 rounded-full bg-emerald-500/10 text-emerald-500 flex items-center justify-center">
                                                <TrendUp className="w-6 h-6" />
                                            </div>
                                            <div>
                                                <p className="text-stat text-foreground">{stats.totalPoints}</p>
                                                <p className="text-sm text-muted-foreground">Points</p>
                                            </div>
                                        </GlassCard>
                                        <GlassCard className="p-6 flex items-center gap-4">
                                            <div className="w-12 h-12 rounded-full bg-amber-500/10 text-amber-500 flex items-center justify-center">
                                                <Medal className="w-6 h-6" />
                                            </div>
                                            <div>
                                                <p className="text-stat text-foreground">{stats.tries}</p>
                                                <p className="text-sm text-muted-foreground">Tries</p>
                                            </div>
                                        </GlassCard>
                                    </div>

                                    {/* Recent Matches Preview (last 5 from /matches?size=5) */}
                                    <GlassCard className="p-6">
                                        <div className="flex items-center justify-between gap-2 mb-4">
                                            <h3 className="text-lg font-semibold">Recent Matches</h3>
                                            <button
                                                type="button"
                                                onClick={() => setActiveTab('matches')}
                                                className="min-h-[44px] inline-flex items-center px-3 py-1.5 rounded-lg text-xs font-semibold text-navy dark:text-navy-tint hover:bg-black/4 dark:hover:bg-white/6 transition-colors"
                                            >
                                                View all matches
                                            </button>
                                        </div>
                                        <div className="divide-y divide-line-subtle/50">
                                            {overviewMatches.length > 0 ? (
                                                overviewMatches.map((match) => {
                                                    const opponentName = match.opponent
                                                        ? formatTeamShortName(match.opponent.shortName, match.opponent.name)
                                                        : 'TBD';
                                                    const parsedDate = parseCalendarDate(match.matchDate);
                                                    const dateText = parsedDate
                                                        ? format(parsedDate, 'd MMM yyyy', { locale: enGB })
                                                        : 'Date TBD';
                                                    const hasScores = match.scoreFor !== null && match.scoreFor !== undefined
                                                        && match.scoreAgainst !== null && match.scoreAgainst !== undefined;
                                                    return (
                                                        <Link
                                                            key={match.matchId}
                                                            to={`/dashboard/matches/${match.matchId}`}
                                                            className="min-h-[44px] flex items-center justify-between gap-3 py-3 hover:bg-black/4 dark:hover:bg-white/6 -mx-2 px-2 rounded-lg transition-colors no-underline"
                                                        >
                                                            <div className="min-w-0 flex-1">
                                                                <div className="flex items-center gap-2 flex-wrap">
                                                                    {match.outcome && <OutcomeChip outcome={match.outcome} mode="admin" />}
                                                                    <p className="font-medium text-foreground text-sm truncate">
                                                                        vs {opponentName}
                                                                    </p>
                                                                    {match.tournamentPublished === false && (
                                                                        <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-semibold bg-amber-100 text-amber-800 dark:bg-amber-900/40 dark:text-amber-300 border border-amber-200 dark:border-amber-800">
                                                                            Not published
                                                                        </span>
                                                                    )}
                                                                </div>
                                                                <p className="text-xs text-muted-foreground mt-0.5 truncate">
                                                                    {dateText}
                                                                    {match.tournament?.name ? ` · ${match.tournament.name}` : ''}
                                                                </p>
                                                            </div>
                                                            <div className="text-right flex items-center gap-3 shrink-0 tabular-nums">
                                                                {hasScores && (
                                                                    <span className="text-xs font-bold px-2 py-1 rounded bg-surface-sunken text-foreground">
                                                                        {match.scoreFor} - {match.scoreAgainst}
                                                                    </span>
                                                                )}
                                                                <div>
                                                                    <p className="text-sm font-bold text-foreground">{match.points} pts</p>
                                                                    <p className="text-xs text-muted-foreground">
                                                                        {!hasCountedMinutes(match) ? '-' : match.didNotPlay ? 'DNP' : `${match.minutes}'`}
                                                                    </p>
                                                                </div>
                                                            </div>
                                                        </Link>
                                                    );
                                                })
                                            ) : (
                                                <p className="text-muted-foreground text-sm py-2">No recent matches found.</p>
                                            )}
                                        </div>
                                    </GlassCard>
                                </div>
                            )}

                            {activeTab === 'stats' && (
                                <GlassCard className="p-6">
                                    <h3 className="text-lg font-semibold mb-4">Detailed Statistics</h3>
                                    <div className="grid grid-cols-2 lg:grid-cols-4 gap-6">
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Matches Played</p>
                                            <p className="text-h2 tabular-nums text-foreground">{stats.matchesPlayed}</p>
                                        </div>
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Total Minutes</p>
                                            <p className="text-h2 tabular-nums text-foreground">{stats.totalMinutesPlayed}</p>
                                        </div>
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Tries Scored</p>
                                            <p className="text-h2 tabular-nums text-foreground">{stats.tries}</p>
                                        </div>
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Conversions</p>
                                            <p className="text-h2 tabular-nums text-foreground">{stats.conversions}</p>
                                        </div>
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Penalties</p>
                                            <p className="text-h2 tabular-nums text-foreground">{stats.penalties}</p>
                                        </div>
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Drop Goals</p>
                                            <p className="text-h2 tabular-nums text-foreground">{stats.dropGoals}</p>
                                        </div>
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Yellow Cards</p>
                                            <p className="text-h2 tabular-nums text-yellow-400">{stats.yellowCards}</p>
                                        </div>
                                        <div className="space-y-1">
                                            <p className="text-sm text-muted-foreground">Red Cards</p>
                                            <p className="text-h2 tabular-nums text-red-500">{stats.redCards}</p>
                                        </div>
                                    </div>
                                </GlassCard>
                            )}
                        </>
                    ) : (
                        <GlassCard className="p-8 text-center">
                            <p className="text-muted-foreground">No matches played yet.</p>
                        </GlassCard>
                    )}
                </div>
            </div>

            {/* Delete Confirmation Modal */}
            {showDeleteConfirm && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 backdrop-blur-sm p-4 animate-in fade-in duration-200">
                    <GlassCard className="max-w-md w-full p-6 space-y-6 border-red-500/20">
                        <div className="space-y-2">
                            <h3 className="text-lg font-semibold text-foreground">Delete Player</h3>
                            <p className="text-muted-foreground">
                                Are you sure you want to delete <strong>{player.firstName} {player.lastName}</strong>?
                                This action utilizes soft delete and can be audited by admins.
                            </p>
                        </div>
                        <div className="flex justify-end gap-3">
                            <Button
                                variant="ghost"
                                onClick={() => setShowDeleteConfirm(false)}
                                disabled={isDeleting}
                            >
                                Cancel
                            </Button>
                            <Button
                                variant="danger"
                                onClick={handleConfirmDelete}
                                disabled={isDeleting}
                            >
                                {isDeleting ? 'Deleting...' : 'Delete Player'}
                            </Button>
                        </div>
                    </GlassCard>
                </div>
            )}
        </div>
    );
};
