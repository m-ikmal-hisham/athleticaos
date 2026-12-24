import { useEffect, useState, useRef, useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { useParams, useNavigate } from 'react-router-dom';
import { CalendarBlank, MapPin, Trash, ArrowCounterClockwise, Target, Lightning, ArrowsLeftRight, Notebook, Football, GameController, Pencil, ArrowUp, ArrowDown, Star } from '@phosphor-icons/react';
import { useMatchesStore } from '@/store/matches.store';
import { MatchIntegrityConsole } from '@/components/admin/match/MatchIntegrityConsole';
import { Card } from '@/components/Card';
import { GlassCard, GlassCardContent, GlassCardHeader, GlassCardTitle } from '@/components/GlassCard';

import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/Table';
import { useAuthStore } from '@/store/auth.store';
import { updateMatch, updateMatchStatus, updateMatchEvent, recordUnplayedResult, decideLevelKnockout } from '@/api/matches.api';
import { LevelKnockoutTieBreakModal } from '@/components/modals/LevelKnockoutTieBreakModal';
import { fetchTeamRoster } from '@/api/playerTeams.api';
import { ConfirmModal } from '@/components/ConfirmModal';
import { Modal } from '@/components/Modal';
import { Button } from '@/components/Button';
import { MatchControls } from '@/components/MatchControls';
import { showToast } from '@/lib/customToast';
import { MatchOfficialAssignments } from '@/components/admin/match/MatchOfficialAssignments';

// New Operations Components
import { PrimaryActionGrid } from '@/components/match/operations/PrimaryActionGrid';
import { SecondaryActionRow } from '@/components/match/operations/SecondaryActionRow';
import { PlayerPicker } from '@/components/match/operations/PlayerPicker';
import { MatchLineupEditor } from '@/components/MatchLineupEditor';
import { Users, PresentationChart, FilmStrip } from '@phosphor-icons/react';
import { MatchMoments } from '@/pages/public/match/MatchMoments';

// Rugby scoring rules
import { tournamentService } from '@/services/tournamentService';
import { matchLineupService } from '@/services/matchLineupService';
import { MatchLineupEntry, TournamentFormatConfig } from '@/types';
import { Breadcrumbs, BreadcrumbItem } from '@/components/Breadcrumbs';
import { getImageUrl } from '@/utils/image';
import { getPositionName, RugbyFormat } from '@/utils/rugbyPositions';
import { formatMatchVenueLabel } from '@/utils/venue';
import { SCORING_RULES } from '@/constants/scoring';
import { computeSubstitutionTimeline } from '@/utils/substitutions';
import { isSecondYellowRedCard, resolveSubstitutionInName } from '@/utils/matchMoments';
import { useIsCompactViewport } from '@/hooks/useIsCompactViewport';
import { RecordCard, RecordCardList } from '@/components/RecordCard';


// Helper for event icons
const getEventIcon = (type: string) => {
    switch (type) {
        case 'TRY': return <div className="p-1 bg-blue-100 dark:bg-blue-900/30 text-navy dark:text-navy-tint rounded-full"><Football className="w-5 h-5" /></div>;
        case 'SUPER_TRY': return <div className="p-1 bg-emerald-100 dark:bg-emerald-900/30 text-emerald-600 dark:text-emerald-400 rounded-full"><Star className="w-5 h-5" /></div>;
        case 'PENALTY_TRY': return <div className="p-1 bg-blue-200 dark:bg-blue-800/40 text-navy dark:text-navy-tint rounded-full"><Football className="w-5 h-5" /></div>;
        case 'CONVERSION': return <div className="p-1 bg-green-100 dark:bg-green-900/30 text-green-600 dark:text-green-400 rounded-full"><Target className="w-4 h-4" /></div>;
        case 'PENALTY': return <div className="p-1 bg-purple-100 dark:bg-purple-900/30 text-purple-600 dark:text-purple-400 rounded-full"><Lightning className="w-4 h-4" /></div>;
        case 'DROP_GOAL': return <div className="p-1 bg-indigo-100 dark:bg-indigo-900/30 text-indigo-600 dark:text-indigo-400 rounded-full"><Target className="w-4 h-4" /></div>;
        case 'YELLOW_CARD': return <div className="w-4 h-5 bg-yellow-400 border border-yellow-500 rounded-sm shadow-sm" />;
        case 'RED_CARD': return <div className="w-4 h-5 bg-red-600 border border-red-700 rounded-sm shadow-sm" />;
        case 'SUBSTITUTION': return <div className="p-1 bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 rounded-full"><ArrowsLeftRight className="w-4 h-4" /></div>;
        default: return <div className="p-1 bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 rounded-full"><Notebook className="w-4 h-4" /></div>;
    }
};

/** The fields of /player-teams/team/{id}/roster the player picker needs. */
interface PlayerInTeam {
    playerId: string;
    firstName?: string;
    lastName?: string;
    jerseyNumber?: number | null;
}

export const MatchDetail = () => {
    const { t } = useTranslation('match');
    const isCompact = useIsCompactViewport();
    const { id } = useParams<{ id: string }>();
    const navigate = useNavigate();
    const {
        selectedMatch,
        events,
        loadingDetail,
        error,
        loadMatchDetail,
        addEvent,
        removeEvent,
        cancelMatch
    } = useMatchesStore();
    const { user } = useAuthStore();

    // NOTE: Removed unused states (isSubmitting, lineupHints, activeTab)

    const [walkoverModalOpen, setWalkoverModalOpen] = useState(false);
    const [confirmModal, setConfirmModal] = useState<{
        isOpen: boolean;
        title: string;
        message: string;
        onConfirm: () => Promise<void> | void;
    }>({
        isOpen: false,
        title: '',
        message: '',
        onConfirm: () => { }
    });

    const [formatConfig, setFormatConfig] = useState<TournamentFormatConfig | null>(null);
    const [isTieBreakModalOpen, setIsTieBreakModalOpen] = useState(false);
    const [isExtraTimeLive, setIsExtraTimeLive] = useState(false);

    useEffect(() => {
        if (selectedMatch?.tournamentId) {
            tournamentService.getFormatConfig(selectedMatch.tournamentId)
                .then(setFormatConfig)
                .catch(err => console.error("Failed to load format config", err));
        }
    }, [selectedMatch?.tournamentId]);

    // Each team's squad for this tournament: who the picker offers when there is no lineup. It is
    // the same set the backend accepts for an event, so a pick can no longer be rejected for being
    // on another team of the same club (a school's U14 players under its U16 side, say).
    const [teamSquads, setTeamSquads] = useState<Record<string, { id: string; name: string; number: number }[]>>({});
    useEffect(() => {
        const tournamentId = selectedMatch?.tournamentId;
        const teamIds = [selectedMatch?.homeTeamId, selectedMatch?.awayTeamId].filter((t): t is string => !!t);
        if (teamIds.length === 0) return;
        let active = true;
        const toPicker = (rows: PlayerInTeam[]) => rows.map(r => ({
            id: r.playerId,
            name: `${r.firstName ?? ''} ${r.lastName ?? ''}`.trim(),
            number: r.jerseyNumber || 0,
        }));
        Promise.all(teamIds.map(async teamId => {
            // Squad for this tournament first; a team with no squad registered falls back to its
            // club roster, which the backend also accepts.
            const squad = (await fetchTeamRoster(teamId, tournamentId).catch(() => ({ data: [] }))).data as PlayerInTeam[];
            const rows = squad.length > 0 || !tournamentId
                ? squad
                : (await fetchTeamRoster(teamId).catch(() => ({ data: [] }))).data as PlayerInTeam[];
            return [teamId, toPicker(rows).sort((a, b) => (a.number || 999) - (b.number || 999))] as const;
        })).then(entries => {
            if (active) setTeamSquads(Object.fromEntries(entries));
        });
        return () => { active = false; };
    }, [selectedMatch?.tournamentId, selectedMatch?.homeTeamId, selectedMatch?.awayTeamId]);

    // Timer State
    const [isHalfTime, setIsHalfTime] = useState<boolean>(false);
    // Track match time in SECONDS for smoother updates
    const [matchTimeSeconds, setMatchTimeSeconds] = useState(0);
    const [isTimerRunning, setIsTimerRunning] = useState(false);


    // Operations Interaction State
    const [interactionState, setInteractionState] = useState<'IDLE' | 'SELECT_TEAM' | 'SELECT_PLAYER'>('IDLE');
    const [activeTab, setActiveTab] = useState<'overview' | 'lineups' | 'moments'>('overview');
    const [lineupViewTeam, setLineupViewTeam] = useState<'home' | 'away'>('home');
    const [matchLineups, setMatchLineups] = useState<Record<string, MatchLineupEntry[]>>({ home: [], away: [] }); // Local cache of lineups
    const [draftAction, setDraftAction] = useState<{
        type: string; // 'TRY', 'PENALTY', etc.
        teamId?: string;
        teamName?: string;
        playerId?: string;
        sub_in_playerId?: string; // For substitutions
    } | null>(null);

    // Substitution State
    const [subStep, setSubStep] = useState<'OUT' | 'IN'>('OUT');

    // Event Editing State
    const [editingEvent, setEditingEvent] = useState<{ id: string; minute: number } | null>(null);
    // A team-only score (recorded before lineups were in) waiting for its player.
    const [assigningEvent, setAssigningEvent] = useState<{ id: string; teamId: string; teamName: string } | null>(null);

    // Detect format from match duration (heuristic)
    const detectFormat = (): RugbyFormat => {
        const duration = selectedMatch?.matchDuration || formatConfig?.matchDurationMinutes || 80;
        if (duration <= 16) return 'SEVENS';
        if (duration <= 30) return 'TENS';
        return 'XV';
    };

    const format = detectFormat();

    const findDashboardLineupEntry = (name: string | null | undefined, teamId: string | null | undefined) => {
        if (!matchLineups || !name || !teamId) return null;
        
        const normalize = (s: string) => s.toLowerCase().trim().replace(/\s+/g, ' ');
        const targetName = normalize(name);
        
        const isHome = teamId === selectedMatch?.homeTeamId;
        const lineup = isHome ? matchLineups.home : matchLineups.away;
        
        // 1. Try exact match
        let found = lineup.find(p => normalize(p.playerName) === targetName);
        if (found) return found;

        // 2. Try partial match
        found = lineup.find(p => {
            const pName = normalize(p.playerName);
            return pName.includes(targetName) || targetName.includes(pName);
        });
        
        return found || null;
    };

    // Initial Load
    useEffect(() => {
        if (id) {
            loadMatchDetail(id);
        }
    }, [id]);

    // Reacting to selectedMatch changes to load lineups once we know team IDs
    // Reacting to selectedMatch changes to load lineups once we know team IDs
    const fetchLineups = async () => {
        if (!selectedMatch?.id) return;
        try {
            const homeL = await matchLineupService.getLineup(selectedMatch.id, selectedMatch.homeTeamId);
            const awayL = await matchLineupService.getLineup(selectedMatch.id, selectedMatch.awayTeamId);

            const normalizeLineup = (lineup: MatchLineupEntry[]) => {
                const starters = lineup.filter(p => p.role === 'STARTER');
                const hasZeroIndex = starters.some(p => p.orderIndex === 0);
                if (hasZeroIndex) {
                    return lineup.map(p => p.role === 'STARTER' ? { ...p, orderIndex: p.orderIndex != null ? p.orderIndex + 1 : undefined } : p);
                }
                return lineup;
            };

            setMatchLineups({
                home: normalizeLineup(homeL),
                away: normalizeLineup(awayL)
            });
        } catch (e) {
            console.error("Failed to load lineups for picker context", e);
        }
    };

    useEffect(() => {
        if (selectedMatch?.id) {
            fetchLineups();
        }
    }, [selectedMatch?.id, selectedMatch?.homeTeamId, selectedMatch?.awayTeamId]);

    // Role Checks
    // The backend decides who may score (organiser scope, the match's official, or the
    // tournament officials panel) and sends it as canWrite. Matching officials by first
    // name here was unreliable, and the officials list is not readable by scorers.
    const canManageEvents = useMemo(() => {
        const isGlobalAdmin = Boolean(user?.roles?.includes('ROLE_SUPER_ADMIN'));
        if (isGlobalAdmin) return true;
        return selectedMatch?.canWrite === true;
    }, [user, selectedMatch?.canWrite]);

    const isAdmin = canManageEvents;

    const isOneWayMatch = selectedMatch?.isOneWayMatch || formatConfig?.isOneWayMatch;

    // --- Robust Timer Logic ---
    // Using a ref to track the interval ID to ensure clear cleanup
    const timerIntervalRef = useRef<NodeJS.Timeout | null>(null);

    useEffect(() => {
        if (isTimerRunning) {
            timerIntervalRef.current = setInterval(() => {
                setMatchTimeSeconds(prev => prev + 1);
            }, 1000); // Update every second
        } else {
            if (timerIntervalRef.current) {
                clearInterval(timerIntervalRef.current);
                timerIntervalRef.current = null;
            }
        }
        return () => {
            if (timerIntervalRef.current) clearInterval(timerIntervalRef.current);
        };
    }, [isTimerRunning]);

    // Derived display time (Minutes)
    const displayMinute = Math.floor(matchTimeSeconds / 60);

    const handleTimerStart = () => setIsTimerRunning(true);
    const handleTimerPause = () => setIsTimerRunning(false);
    const handleTimerAdjust = (adjMinutes: number) => setMatchTimeSeconds(prev => Math.max(0, prev + (adjMinutes * 60)));


    // --- Interaction Handlers (Refactored from OperationsMatchView) ---

    const handleActionTrigger = (actionType: string) => {
        if (!selectedMatch) return;

        setDraftAction({ type: actionType });
        setInteractionState('SELECT_TEAM');

        if (actionType === 'SUBSTITUTION') {
            setSubStep('OUT');
        }
    };

    const handleTeamSelect = (teamId: string, teamName: string) => {
        if (!draftAction) return;

        const updatedDraft = { ...draftAction, teamId, teamName };
        setDraftAction(updatedDraft);

        // Team-only events skip player selection
        if (['SCRUM', 'LINEOUT'].includes(draftAction.type)) {
            submitEvent({ ...updatedDraft, playerId: null });
            setInteractionState('IDLE');
            setDraftAction(null);
            return;
        }

        setInteractionState('SELECT_PLAYER');
    };

    const handlePlayerSelect = async (playerId: string) => {
        if (!draftAction || !selectedMatch) return;

        // Handle Substitution Flow
        if (draftAction.type === 'SUBSTITUTION') {
            if (subStep === 'OUT') {
                // Selected player coming OFF
                setDraftAction(prev => ({ ...prev!, playerId: playerId })); // This is the OUT player (primary event player)
                setSubStep('IN');
                // Stay in SELECT_PLAYER state, but picker will re-render with "Select Incoming Player"
                return;
            } else {
                // Selected player coming IN
                const finalAction = { ...draftAction, sub_in_playerId: playerId };
                setInteractionState('IDLE');
                setDraftAction(null);
                setSubStep('OUT'); // Reset

                await submitEvent(finalAction);
                return;
            }
        }

        const finalAction = { ...draftAction, playerId };
        setInteractionState('IDLE');
        setDraftAction(null);

        await submitEvent(finalAction);
    };

    const handleSaveEventMinute = async () => {
        if (!editingEvent || !selectedMatch) return;

        try {
            await updateMatchEvent(editingEvent.id, { minute: editingEvent.minute });
            await loadMatchDetail(selectedMatch.id);
            showToast.success('Event updated');
        } catch (error) {
            console.error('Failed to update event:', error);
            showToast.error('Failed to update event');
        } finally {
            setEditingEvent(null);
        }
    };

    const handleAssignPlayer = async (playerId: string) => {
        const target = assigningEvent;
        setAssigningEvent(null);
        if (!target || !selectedMatch || playerId === 'unknown') return;

        try {
            await updateMatchEvent(target.id, { playerId });
            await loadMatchDetail(selectedMatch.id);
            showToast.success('Player added to the score');
        } catch (error: any) {
            console.error('Failed to add player to event:', error);
            showToast.error(error?.response?.data?.message || 'Could not add the player');
        }
    };

    const resolveLineupPlayerName = (playerId?: string | null): string => {
        if (!playerId || playerId === 'unknown') return 'Unknown';
        const inLineup = [...matchLineups.home, ...matchLineups.away].find(p => p.playerId === playerId);
        if (inLineup?.playerName) return inLineup.playerName;

        for (const squad of Object.values(teamSquads)) {
            const inSquad = squad?.find(p => p.id === playerId);
            if (inSquad?.name) return inSquad.name;
        }

        return 'Unknown';
    };

    const submitEvent = async (action: any) => {
        try {
            // Find player details if available from match lineups
            const outPlayerName = resolveLineupPlayerName(action.playerId);

            // Construct custom notes for Subs
            let eventNotes = action.notes || '';
            let secondaryPlayerName = null;

            if (action.type === 'SUBSTITUTION' && action.sub_in_playerId) {
                secondaryPlayerName = resolveLineupPlayerName(action.sub_in_playerId);
                eventNotes = `OUT: ${outPlayerName} | IN: ${secondaryPlayerName}`;
            }

            // Capture current red card count before adding event (for 2nd yellow detection)
            const redCardCountBefore = action.type === 'YELLOW_CARD'
                ? events.filter(e => e.eventType === 'RED_CARD' && e.playerId === action.playerId).length
                : 0;

            try {
                await addEvent(selectedMatch!.id, {
                    matchId: selectedMatch!.id,
                    teamId: action.teamId,
                    teamName: action.teamName,
                    playerId: action.playerId === 'unknown' ? null : action.playerId,
                    playerName: outPlayerName !== 'Unknown' ? outPlayerName : null,
                    eventType: action.type,
                    minute: displayMinute, // Use the live timer minute
                    notes: eventNotes,
                    relatedPlayerId: action.type === 'SUBSTITUTION' ? action.sub_in_playerId : null
                });
            } catch (error) {
                console.error('Failed to add event', error);
                const message = (error as { response?: { data?: { message?: string } } })?.response?.data?.message;
                showToast.error(message || 'Failed to add event');
                return;
            }

            // The event is saved from here on. Follow-up steps report their own problems instead
            // of "Failed to add event", which made scorers re-enter events that were already saved.

            await loadMatchDetail(selectedMatch!.id);

            // Check if a 2nd yellow triggered an automatic red card
            if (action.type === 'YELLOW_CARD') {
                const updatedEvents = useMatchesStore.getState().events;
                const redCardCountAfter = updatedEvents.filter(
                    e => e.eventType === 'RED_CARD' && e.playerId === action.playerId
                ).length;

                if (redCardCountAfter > redCardCountBefore) {
                    const playerName = outPlayerName !== 'Unknown' ? outPlayerName : 'Player';
                    showToast.success(`2nd Yellow Card \u2192 Automatic Red Card for ${playerName}!`);
                    return;
                }
            }

            showToast.success(`${action.type} recorded!`);
        } catch (error) {
            console.error('Event saved, but a follow-up step failed', error);
            showToast.error('Event recorded, but the screen could not refresh. Reload the page to see it.');
        }
    };

    const handleUndoLastEvent = () => {
        if (events.length === 0) return;
        const lastEvent = events[events.length - 1];

        // Optimistic UI could be added here, but for now simple confirm
        setConfirmModal({
            isOpen: true,
            title: 'Undo Last Action',
            message: `Remove ${lastEvent.eventType} (${lastEvent.minute}')?`,
            onConfirm: async () => {
                try {
                    await removeEvent(lastEvent.id, selectedMatch!.id);
                    await loadMatchDetail(selectedMatch!.id);
                    showToast.success('Undone');
                } catch (error) {
                    showToast.error('Failed to undo');
                }
            }
        });
    };

    // --- Standard Match Controls ---

    const handleStartMatch = async () => {
        setConfirmModal({
            isOpen: true,
            title: 'Start Match',
            message: hasBothLineups
                ? 'Change status to ONGOING and start timer?'
                : 'No lineups yet. Scores will be saved against the team, and you can add the player to each score later from Match Events. Start the match and timer?',
            onConfirm: async () => {
                await updateMatchStatus(selectedMatch!.id, 'ONGOING');
                await loadMatchDetail(selectedMatch!.id);
                setIsHalfTime(false);
                setIsTimerRunning(true);
                showToast.success('Match Started');
            }
        });
    };

    const handleHalfTime = () => {
        setConfirmModal({
            isOpen: true,
            title: 'Half Time',
            message: 'Pause timer and mark half time?',
            onConfirm: () => {
                setIsHalfTime(true);
                setIsTimerRunning(false);
                showToast.success('Half Time');
            }
        });
    };

    const handleResume = () => {
        setIsHalfTime(false);
        // Reset to second half start time (Half Duration)
        const duration = selectedMatch?.matchDuration || formatConfig?.matchDurationMinutes || 14;
        // Only reset if it makes sense (e.g. standard 2-half match)
        // If it's a one-way match, half-time shouldn't exist, but if it does, maybe don't jump time?
        // Assuming standard behavior for resumption:
        setMatchTimeSeconds((duration / 2) * 60);

        setIsTimerRunning(true);
        showToast.success('Resumed');
    };

    const handleFullTime = async () => {
        const isKnockout = Boolean(selectedMatch?.stage?.knockout);
        const isLevel = calculatedScores.homeScore === calculatedScores.awayScore;

        if (isKnockout && isLevel) {
            setIsTieBreakModalOpen(true);
            return;
        }

        setConfirmModal({
            isOpen: true,
            title: 'Full Time',
            message: 'End match and finalize scores?',
            onConfirm: async () => {
                await updateMatch(selectedMatch!.id, {
                    status: 'COMPLETED',
                    homeScore: calculatedScores.homeScore,
                    awayScore: calculatedScores.awayScore,
                });
                await loadMatchDetail(selectedMatch!.id);
                setIsTimerRunning(false);
                setIsExtraTimeLive(false);
                showToast.success('Match Completed');
            }
        });
    };

    const handleStartExtraTime = (minutes: number) => {
        setIsExtraTimeLive(true);
        setMatchTimeSeconds(minutes * 60);
        setIsTimerRunning(true);
        showToast.success(`Extra time started (${minutes}m)`);
    };

    const handleGoldenScoreEnd = async () => {
        if (!selectedMatch) return;
        const isLevel = calculatedScores.homeScore === calculatedScores.awayScore;
        if (isLevel) {
            setIsTieBreakModalOpen(true);
            return;
        }
        const winnerTeamId = calculatedScores.homeScore > calculatedScores.awayScore
            ? selectedMatch.homeTeamId!
            : selectedMatch.awayTeamId!;
        try {
            await decideLevelKnockout(selectedMatch.id, {
                method: 'EXTRA_TIME',
                winnerTeamId,
            });
            await loadMatchDetail(selectedMatch.id);
            setIsTimerRunning(false);
            setIsExtraTimeLive(false);
            showToast.success('Match completed (Golden score)');
        } catch (err: unknown) {
            const msg = (typeof err === 'object' && err !== null && 'response' in err)
                ? (err as { response?: { data?: { message?: string } } }).response?.data?.message
                : undefined;
            showToast.error(msg || 'Failed to complete match');
        }
    };

    const handleCancelMatch = async () => {
        setConfirmModal({
            isOpen: true,
            title: 'Cancel Match',
            message: 'Are you sure?',
            onConfirm: async () => {
                await cancelMatch(selectedMatch!.id);
                showToast.success('Cancelled');
                navigate('/dashboard/matches');
            }
        });
    };

    // A walkover records the win without a scoreline — the match was never played, so
    // inventing a score would distort points for/against in the standings.
    const handleRecordWalkover = () => setWalkoverModalOpen(true);

    const submitWalkover = async (winnerTeamId: string) => {
        try {
            await recordUnplayedResult(selectedMatch!.id, 'WALKOVER', winnerTeamId);
            setWalkoverModalOpen(false);
            await loadMatchDetail(selectedMatch!.id);
            showToast.success('Walkover recorded');
        } catch (error: any) {
            showToast.error(error?.response?.data?.message || 'Failed to record walkover');
        }
    };


    // Calculations
    const isUnplayedResult = selectedMatch?.resultType === 'WALKOVER'
        || selectedMatch?.resultType === 'BYE';

    const calculatedScores = useMemo(() => {
        if (!selectedMatch) return { homeScore: 0, awayScore: 0 };

        // A walkover or bye was never played, so it has no scoring events to add up. Deriving
        // from events would render the awarded result as 0-0 and hide who actually won.
        if (selectedMatch.resultType === 'WALKOVER' || selectedMatch.resultType === 'BYE') {
            return {
                homeScore: selectedMatch.homeScore ?? 0,
                awayScore: selectedMatch.awayScore ?? 0,
            };
        }

        let homeScore = 0;
        let awayScore = 0;
        events.forEach(event => {
            const points = SCORING_RULES[event.eventType] || 0;
            if (event.teamId === selectedMatch.homeTeamId) homeScore += points;
            else if (event.teamId === selectedMatch.awayTeamId) awayScore += points;
        });
        return { homeScore, awayScore };
    }, [events, selectedMatch]);

    // Breadcrumbs Config
    const breadcrumbs = useMemo(() => {
        const items: BreadcrumbItem[] = [
            { label: 'Tournaments', path: '/dashboard/tournaments' }
        ];

        if (selectedMatch?.tournamentId) {
            items.push({
                label: selectedMatch.tournamentName || 'Tournament',
                path: `/dashboard/tournaments/${selectedMatch.tournamentId}?tab=matches`
            });
        }

        const hasMultiVenues = Boolean(selectedMatch?.hasMultipleVenues);
        const matchVenueText = formatMatchVenueLabel(
            selectedMatch?.matchNumber,
            selectedMatch?.venue,
            hasMultiVenues,
            'Match ',
            selectedMatch?.fixtureRef
        );
        const numPrefix = matchVenueText ? `${matchVenueText}: ` : '';
        const matchLabel = selectedMatch?.homeTeamName && selectedMatch?.awayTeamName
            ? `${numPrefix}${selectedMatch.homeTeamName} vs ${selectedMatch.awayTeamName}`
            : (matchVenueText || (selectedMatch?.matchCode || 'Match'));

        items.push({ label: matchLabel });
        return items;
    }, [selectedMatch]);

    if (loadingDetail) return <div className="p-12 text-center text-slate-400">Loading Match Interface...</div>;
    if (error || !selectedMatch) return <div className="p-12 text-center text-red-400">Match not found.</div>;

    // Filters for Logic
    const isMatchLocked = selectedMatch.status === 'CANCELLED' || (selectedMatch.status === 'COMPLETED' && !isAdmin);
    const hasBothLineups =
        matchLineups.home.some(p => p.playerId && p.playerId.trim().length > 0) &&
        matchLineups.away.some(p => p.playerId && p.playerId.trim().length > 0);

    const getPlayersForPicker = () => {
        const teamId = draftAction?.teamId;
        if (!teamId || !selectedMatch) return { starters: [], bench: [], other: [] };

        const isHome = teamId === selectedMatch.homeTeamId;
        const currentLineup = isHome ? matchLineups.home : matchLineups.away;

        if (!currentLineup || currentLineup.length === 0) {
            return { starters: [], bench: [], other: teamSquads[teamId] ?? [] };
        }

        const formatP = (l: { playerId: string; playerName: string; jerseyNumber?: number }) => ({
            id: l.playerId,
            name: l.playerName,
            number: l.jerseyNumber || 0
        });

        if (draftAction?.type === 'SUBSTITUTION') {
            const teamSubs = events.filter(e => e.eventType === 'SUBSTITUTION' && e.teamId === teamId);
            const timeline = computeSubstitutionTimeline(currentLineup, teamSubs);

            if (subStep === 'OUT') {
                // Players on the field now
                const onFieldPlayers = timeline
                    .filter(p => p.onFieldAtEnd)
                    .map(formatP)
                    .sort((a, b) => (a.number || 999) - (b.number || 999));
                return { starters: onFieldPlayers, bench: [], other: [] };
            } else {
                // Players not on the field now (bench and previously replaced players)
                const offFieldPlayers = timeline
                    .filter(p => !p.onFieldAtEnd)
                    .map(formatP)
                    .sort((a, b) => (a.number || 999) - (b.number || 999));
                return { starters: [], bench: offFieldPlayers, other: [] };
            }
        }

        return getPlayersForTeam(teamId);
    };

    const getPlayersForTeam = (teamId?: string) => {
        if (!teamId || !selectedMatch) return { starters: [], bench: [], other: [] };

        const isHome = teamId === selectedMatch.homeTeamId;
        const currentLineup = isHome ? matchLineups.home : matchLineups.away;

        // Helper to format
        const formatP = (l: any) => ({
            id: l.playerId,
            name: l.playerName,
            number: l.jerseyNumber || 0
        });

        if (currentLineup && currentLineup.length > 0) {
            // The saved lineup is the team sheet; who is on the field now comes from the substitutions
            const teamSubs = events.filter(e => e.eventType === 'SUBSTITUTION' && e.teamId === teamId);
            const timeline = computeSubstitutionTimeline(currentLineup, teamSubs);

            const starters = timeline
                .filter(p => p.onFieldAtEnd)
                .map(formatP)
                .sort((a, b) => (a.number || 999) - (b.number || 999));

            const bench = timeline
                .filter(p => !p.onFieldAtEnd && (p.role === 'BENCH' || p.played))
                .map(formatP)
                .sort((a, b) => (a.number || 999) - (b.number || 999));

            return { starters, bench, other: [] };
        }

        // No lineup: the team's squad for this tournament (loaded above).
        return { starters: [], bench: [], other: teamSquads[teamId] ?? [] };
    };

    const renderTeamEventSummary = (teamId: string) => events
        .filter(event => event.teamId === teamId && (
            (SCORING_RULES[event.eventType] || 0) > 0 || event.eventType === 'YELLOW_CARD' || event.eventType === 'RED_CARD'
        ))
        .sort((a, b) => (a.minute ?? 0) - (b.minute ?? 0))
        .map((event, index) => {
            const parts = (event.playerName || 'Team').trim().split(/\s+/);
            const playerName = parts.length > 2 ? `${parts[0]} ${parts[parts.length - 1]}` : (event.playerName || 'Team');
            const label = event.eventType.replace(/_/g, ' ').toLowerCase().replace(/\b\w/g, (char: string) => char.toUpperCase());
            const isCard = event.eventType === 'YELLOW_CARD' || event.eventType === 'RED_CARD';

            return (
                <div key={`${event.id}-${index}`} className="flex items-center gap-2 text-xs md:text-sm" title={`${event.minute ?? 0}' ${event.playerName ?? ''} · ${label}`}>
                    <span className="shrink-0 w-7 text-right tabular-nums font-semibold text-slate-400">{event.minute ?? 0}'</span>
                    <span className="flex-1 min-w-0 truncate font-semibold text-slate-700 dark:text-slate-200">{playerName}</span>
                    {isCard ? (
                        <span aria-label={label} className={`shrink-0 w-2.5 h-3.5 rounded-sm ${event.eventType === 'RED_CARD' ? 'bg-red-500' : 'bg-yellow-400'}`} />
                    ) : (
                        <span className="shrink-0 tabular-nums font-bold text-slate-500 dark:text-slate-400">+{SCORING_RULES[event.eventType] || 0}</span>
                    )}
                </div>
            );
        });



    const homeEventLines = renderTeamEventSummary(selectedMatch.homeTeamId);
    const awayEventLines = renderTeamEventSummary(selectedMatch.awayTeamId);

    return (
        <div className="space-y-6 max-w-[1600px] mx-auto pb-24">

            {/* Header & Controls */}
            <div className="space-y-3">
                <Breadcrumbs items={breadcrumbs} />
                <Card className="w-full !p-4 md:!p-5">
                    <h1 className="sr-only">
                        {selectedMatch.homeTeamName} vs {selectedMatch.awayTeamName}
                    </h1>
                    <div
                        aria-hidden="true"
                        className="grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] items-stretch gap-1.5 sm:gap-2 md:gap-4"
                    >
                        <div className="min-w-0 min-h-[5rem] sm:min-h-[5.5rem] rounded-xl border border-line-subtle bg-surface-sunken px-2 sm:px-3 py-3 flex flex-col items-center justify-center gap-1 text-center">
                            <span className="text-label text-content-tertiary">HOME</span>
                            <span
                                className="text-sm font-semibold leading-snug line-clamp-3 sm:text-h3 sm:line-clamp-2 text-content-primary text-center [text-wrap:balance] [overflow-wrap:anywhere]"
                                title={selectedMatch.homeTeamName}
                            >
                                {selectedMatch.homeTeamName}
                            </span>
                        </div>

                        <div className="flex items-center justify-center">
                            <span className="h-8 w-8 sm:h-9 sm:w-9 rounded-full border border-line-subtle bg-surface-sunken text-label text-content-secondary flex items-center justify-center shrink-0">
                                VS
                            </span>
                        </div>

                        <div className="min-w-0 min-h-[5rem] sm:min-h-[5.5rem] rounded-xl border border-line-subtle bg-surface-sunken px-2 sm:px-3 py-3 flex flex-col items-center justify-center gap-1 text-center">
                            <span className="text-label text-content-tertiary">AWAY</span>
                            <span
                                className="text-sm font-semibold leading-snug line-clamp-3 sm:text-h3 sm:line-clamp-2 text-content-primary text-center [text-wrap:balance] [overflow-wrap:anywhere]"
                                title={selectedMatch.awayTeamName}
                            >
                                {selectedMatch.awayTeamName}
                            </span>
                        </div>
                    </div>

                    <div className="flex flex-wrap items-center justify-center gap-x-4 gap-y-1 border-t border-line-subtle pt-3 mt-3 text-xs md:text-sm text-muted-foreground">
                        <div className="flex items-center gap-1">
                            <CalendarBlank className="w-4 h-4 shrink-0" />
                            <span>{new Date(selectedMatch.matchDate).toLocaleDateString()}</span>
                        </div>
                        <div className="flex items-center gap-1 min-w-0 max-w-full sm:max-w-md">
                            <MapPin className="w-4 h-4 shrink-0" />
                            <span className="truncate">{selectedMatch.venue || 'TBA'}</span>
                        </div>
                    </div>
                </Card>
            </div>

            {/* Tab Navigation */}
            <div className="flex gap-1 p-1 bg-black/5 dark:bg-white/5 rounded-xl border border-black/5 dark:border-white/10 w-full sm:w-fit sm:mx-auto">
                <button
                    onClick={() => setActiveTab('overview')}
                    className={`
                        flex-1 sm:flex-none justify-center px-2 sm:px-4 py-2 rounded-lg font-medium text-xs sm:text-sm flex items-center gap-1.5 sm:gap-2 whitespace-nowrap transition-all
                        ${activeTab === 'overview'
                            ? 'bg-white dark:bg-white/10 text-primary-600 dark:text-white shadow-sm ring-1 ring-black/5 dark:ring-white/10'
                            : 'text-muted-foreground hover:text-foreground hover:bg-black/5 dark:hover:bg-white/5'
                        }
                    `}
                >
                    <PresentationChart className="w-4 h-4" />
                    Overview
                </button>
                <button
                    onClick={() => setActiveTab('lineups')}
                    className={`
                        flex-1 sm:flex-none justify-center px-2 sm:px-4 py-2 rounded-lg font-medium text-xs sm:text-sm flex items-center gap-1.5 sm:gap-2 whitespace-nowrap transition-all
                        ${activeTab === 'lineups'
                            ? 'bg-white dark:bg-white/10 text-primary-600 dark:text-white shadow-sm ring-1 ring-black/5 dark:ring-white/10'
                            : 'text-muted-foreground hover:text-foreground hover:bg-black/5 dark:hover:bg-white/5'
                        }
                    `}
                >
                    <Users className="w-4 h-4" />
                    Lineups & Subs
                </button>
                <button
                    onClick={() => setActiveTab('moments')}
                    className={`
                        flex-1 sm:flex-none justify-center px-2 sm:px-4 py-2 rounded-lg font-medium text-xs sm:text-sm flex items-center gap-1.5 sm:gap-2 whitespace-nowrap transition-all
                        ${activeTab === 'moments'
                            ? 'bg-white dark:bg-white/10 text-primary-600 dark:text-white shadow-sm ring-1 ring-black/5 dark:ring-white/10'
                            : 'text-muted-foreground hover:text-foreground hover:bg-black/5 dark:hover:bg-white/5'
                        }
                    `}
                >
                    <FilmStrip className="w-4 h-4" />
                    Moments
                </button>
            </div>

            {/* Overview Content */}
            {activeTab === 'overview' && (
                <div className="grid grid-cols-1 xl:grid-cols-12 gap-6">

                    {/* Left Column (Stats Entry & Score) - spans 8 */}
                    <div className="xl:col-span-8 space-y-6">

                        {/* Score Card */}
                        <GlassCard className="p-0 overflow-hidden">
                            <GlassCardContent className="p-4 md:p-8 relative z-10">
                              <div className="grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] items-center gap-2 md:gap-6">
                                {/* Background texture or gradient for flair */}
                                <div className="absolute inset-0 bg-gradient-to-br from-blue-500/5 to-purple-500/5 dark:from-blue-500/10 dark:to-purple-500/10 pointer-events-none" />

                                <div className="text-center relative z-10 min-w-0">
                                    <h3 className="text-slate-500 dark:text-slate-400 text-xs font-bold uppercase tracking-widest mb-2">HOME</h3>
                                    {selectedMatch.homeTeamLogoUrl && (
                                        <img
                                            src={getImageUrl(selectedMatch.homeTeamLogoUrl)}
                                            alt={`${selectedMatch.homeTeamName} logo`}
                                            className="w-12 h-12 md:w-16 md:h-16 mx-auto mb-2 object-contain"
                                        />
                                    )}
                                    <div className="text-lg sm:text-2xl md:text-3xl font-black text-navy dark:text-navy-tint mb-0.5 leading-tight truncate" title={selectedMatch.homeTeamName}>
                                        {selectedMatch.homeTeamShortName || selectedMatch.homeTeamName}
                                    </div>
                                    {selectedMatch.homeTeamShortName && (
                                        <div className="text-xs md:text-sm font-medium text-slate-500 dark:text-slate-400 truncate mx-auto leading-tight">
                                            {selectedMatch.homeTeamName || ''}
                                        </div>
                                    )}
                                </div>

                                <div className="flex flex-col items-center relative z-10">
                                    <div className="text-4xl md:text-6xl font-black font-mono tracking-tighter text-navy dark:text-navy-tint flex items-center gap-2 md:gap-6 drop-shadow-sm">
                                        <span>{calculatedScores.homeScore}</span>
                                        <span className="text-slate-300 dark:text-slate-700 text-2xl md:text-4xl font-light">-</span>
                                        <span className="text-red-600 dark:text-red-400">{calculatedScores.awayScore}</span>
                                    </div>
                                    <div className="mt-2 px-3 py-1 rounded-full bg-slate-100 dark:bg-white/10 text-xs font-medium text-slate-500 dark:text-slate-300 backdrop-blur-sm border border-slate-200 dark:border-white/10">
                                        {isHalfTime ? 'HALF TIME' : (selectedMatch.status === 'COMPLETED' ? 'FULL TIME' : (isTimerRunning ? 'LIVE' : selectedMatch.status))}
                                    </div>
                                    {/* Without this the awarded result is indistinguishable from a played one. */}
                                    {isUnplayedResult && (
                                        <div className="mt-2 px-3 py-1 rounded-full bg-amber-500/15 text-xs font-bold uppercase tracking-wider text-amber-600 dark:text-amber-400 border border-amber-500/30">
                                            {selectedMatch.resultType === 'BYE' ? 'Bye' : 'Walkover'}
                                            {selectedMatch.winnerTeamId && (
                                                <span className="font-medium normal-case tracking-normal">
                                                    {' | '}
                                                    {selectedMatch.winnerTeamId === selectedMatch.homeTeamId
                                                        ? selectedMatch.homeTeamName
                                                        : selectedMatch.awayTeamName}
                                                    {' wins'}
                                                </span>
                                            )}
                                        </div>
                                    )}
                                </div>

                                <div className="text-center relative z-10 min-w-0">
                                    <h3 className="text-slate-500 dark:text-slate-400 text-xs font-bold uppercase tracking-widest mb-2">AWAY</h3>
                                    {selectedMatch.awayTeamLogoUrl && (
                                        <img
                                            src={getImageUrl(selectedMatch.awayTeamLogoUrl)}
                                            alt={`${selectedMatch.awayTeamName} logo`}
                                            className="w-12 h-12 md:w-16 md:h-16 mx-auto mb-2 object-contain"
                                        />
                                    )}
                                    <div className="text-lg sm:text-2xl md:text-3xl font-black text-red-600 dark:text-red-400 mb-0.5 leading-tight truncate" title={selectedMatch.awayTeamName}>
                                        {selectedMatch.awayTeamShortName || selectedMatch.awayTeamName}
                                    </div>
                                    {selectedMatch.awayTeamShortName && (
                                        <div className="text-xs md:text-sm font-medium text-slate-500 dark:text-slate-400 truncate mx-auto leading-tight">
                                            {selectedMatch.awayTeamName}
                                        </div>
                                    )}
                                </div>
                              </div>

                              {/* Scorers and cards: their own row under the score, one column per team, so
                                  fixed-width lists no longer push the away side off the card on phones. */}
                              {(homeEventLines.length > 0 || awayEventLines.length > 0) && (
                              <div className="grid grid-cols-2 gap-2 md:gap-6 mt-4">
                                  <div className="min-w-0 space-y-1.5 rounded-xl bg-white/50 dark:bg-black/15 border border-slate-200/60 dark:border-white/5 p-2.5 md:p-3 text-left self-start">
                                      {homeEventLines.length > 0 ? homeEventLines : <p className="text-xs text-slate-400">—</p>}
                                  </div>
                                  <div className="min-w-0 space-y-1.5 rounded-xl bg-white/50 dark:bg-black/15 border border-slate-200/60 dark:border-white/5 p-2.5 md:p-3 text-left self-start">
                                      {awayEventLines.length > 0 ? awayEventLines : <p className="text-xs text-slate-400">—</p>}
                                  </div>
                              </div>
                              )}
                            </GlassCardContent>
                        </GlassCard>

                        {/* Moved Match Controls Here */}
                        {selectedMatch.decidedBy === 'JOINT_WINNERS' && (
                            <p className="text-center font-semibold text-emerald-700 dark:text-emerald-300">
                                {t('match:tieBreak.jointWinners')}
                            </p>
                        )}
                        <div className="flex justify-center w-full">
                            <MatchControls
                                match={selectedMatch}
                                isHalfTime={isHalfTime}
                                onStartMatch={handleStartMatch}
                                onHalfTime={handleHalfTime}
                                onResume={handleResume}
                                onFullTime={handleFullTime}
                                onCancelMatch={handleCancelMatch}
                                onRecordWalkover={handleRecordWalkover}
                                showDecideLevelMatch={Boolean(
                                    selectedMatch?.status === 'COMPLETED'
                                    && selectedMatch?.stage?.knockout
                                    && calculatedScores.homeScore === calculatedScores.awayScore
                                    && !selectedMatch.decidedBy
                                    && !selectedMatch.resultType
                                )}
                                onDecideLevelMatch={() => setIsTieBreakModalOpen(true)}
                                isExtraTimeLive={isExtraTimeLive && calculatedScores.homeScore !== calculatedScores.awayScore}
                                onGoldenScoreEnd={handleGoldenScoreEnd}
                                isAdmin={isAdmin!}
                                matchTimeSeconds={matchTimeSeconds}
                                isTimerRunning={isTimerRunning}
                                onTimerStart={handleTimerStart}
                                onTimerPause={handleTimerPause}
                                onTimerAdjust={handleTimerAdjust}
                                onTimeUpdate={(newSeconds) => setMatchTimeSeconds(newSeconds)}
                                isOneWayMatch={!!isOneWayMatch}
                                // Lineups are no longer required to start: without them, scores are
                                // saved against the team and players are added to each score later.
                                startMatchNote={hasBothLineups
                                    ? undefined
                                    : 'No lineups yet. Scores will be saved against the team; add players to them later.'}
                            />
                        </div>

                        {/* Stats Entry Area (Admin Only) */}
                        {isAdmin && !isMatchLocked && (
                            <div className="space-y-4 animate-in fade-in slide-in-from-bottom-4 duration-500">
                                <div className="flex items-center justify-between px-1">
                                    <h3 className="text-lg font-bold text-slate-800 dark:text-white flex items-center gap-2">
                                        <GameController className="w-5 h-5 text-navy dark:text-navy-tint" />
                                        Live Action Recording
                                    </h3>
                                    {/* Undo Button embedded in header */}
                                    {events.length > 0 && (
                                        <button
                                            title="Undo Last Action"
                                            onClick={handleUndoLastEvent}
                                            className="text-xs flex items-center gap-1.5 px-3 py-1.5 bg-white dark:bg-slate-800 hover:bg-slate-50 dark:hover:bg-slate-700 text-slate-600 dark:text-slate-300 border border-slate-200 dark:border-slate-700 rounded-full transition-all shadow-sm hover:shadow"
                                            aria-label="Undo Last Action"
                                        >
                                            <ArrowCounterClockwise className="w-4 h-4" />
                                            <span>Undo Last</span>
                                        </button>
                                    )}
                                </div>

                                {/* Reusing Operations Components */}
                                <PrimaryActionGrid onAction={handleActionTrigger} />
                                <SecondaryActionRow onAction={handleActionTrigger} />
                            </div>
                        )}

                        {/* Event Log (Detailed) */}
                        <GlassCard className="overflow-hidden">
                            <GlassCardHeader className="border-b border-slate-100 dark:border-white/5 pb-4">
                                <GlassCardTitle>Match Events</GlassCardTitle>
                            </GlassCardHeader>
                            <GlassCardContent className="p-0">
                                <div className="max-h-[400px] overflow-y-auto custom-scrollbar">
                                    {(() => {
                                        const reversedEvents = [...events].reverse();

                                        const parseSubInName = (event: (typeof events)[number]) =>
                                            resolveSubstitutionInName({
                                                eventType: event.eventType,
                                                playerInName: event.playerInName ?? event.relatedPlayerName ?? null,
                                                notes: event.notes ?? undefined,
                                            });

                                        const renderEventAction = (event: (typeof events)[number]) => (
                                            <div className="flex items-center gap-2 min-w-0">
                                                <span className="shrink-0">{getEventIcon(event.eventType)}</span>
                                                <div className="flex flex-wrap items-center gap-1.5 min-w-0">
                                                    <span className="font-semibold text-slate-800 dark:text-white break-words">{event.eventType}</span>
                                                    {SCORING_RULES[event.eventType] > 0 && (
                                                        <span className="text-xs bg-green-100 dark:bg-green-900/30 text-green-700 dark:text-green-400 px-1.5 py-0.5 rounded border border-green-200 dark:border-green-800 font-bold whitespace-nowrap">
                                                            +{SCORING_RULES[event.eventType]}
                                                        </span>
                                                    )}
                                                    {isSecondYellowRedCard({
                                                        eventType: event.eventType,
                                                        secondYellow: event.secondYellow,
                                                        notes: event.notes ?? undefined,
                                                    }) && (
                                                        <span className="text-xs bg-amber-100 dark:bg-amber-900/30 text-amber-700 dark:text-amber-400 px-1.5 py-0.5 rounded border border-amber-200 dark:border-amber-800 font-bold whitespace-nowrap">
                                                            2nd YC
                                                        </span>
                                                    )}
                                                </div>
                                            </div>
                                        );

                                        const renderMinuteCell = (event: (typeof events)[number], compact: boolean) => (
                                            editingEvent?.id === event.id ? (
                                                <input
                                                    type="number"
                                                    inputMode="numeric"
                                                    aria-label="Edit match minute"
                                                    className={compact
                                                        ? 'w-16 min-h-[44px] px-2 py-1 bg-surface-page border border-line-strong rounded text-center text-base tabular-nums'
                                                        : 'w-12 px-1 py-0.5 bg-white dark:bg-slate-800 border border-slate-300 dark:border-slate-600 rounded text-center text-sm'}
                                                    value={editingEvent.minute}
                                                    onChange={(e) => setEditingEvent({ ...editingEvent, minute: parseInt(e.target.value) || 0 })}
                                                    onBlur={handleSaveEventMinute}
                                                    onKeyDown={(e) => e.key === 'Enter' && handleSaveEventMinute()}
                                                    autoFocus
                                                />
                                            ) : (
                                                <span className={compact ? 'text-sm font-bold tabular-nums text-content-secondary' : undefined}>
                                                    {event.minute}'
                                                </span>
                                            )
                                        );

                                        const renderEventPlayer = (event: (typeof events)[number], subInName: string, compact: boolean) => {
                                            const subOutName = event.playerName;
                                            if (event.eventType === 'SUBSTITUTION' && subInName) {
                                                const outEntry = findDashboardLineupEntry(subOutName, event.teamId);
                                                const inEntry = findDashboardLineupEntry(subInName, event.teamId);
                                                return (
                                                    <div className="flex flex-col gap-0.5 text-xs">
                                                        <div className="flex flex-wrap items-center gap-1.5 text-red-500 dark:text-red-400">
                                                            <ArrowDown className="w-3.5 h-3.5 flex-shrink-0" />
                                                            <span className="font-medium break-words">{subOutName || 'Unknown'}</span>
                                                            {outEntry && (
                                                                <div className="flex items-center gap-1 text-xs font-normal">
                                                                    <span className={`
                                                                        inline-flex items-center justify-center px-1.5 py-0.5 rounded text-xs font-bold whitespace-nowrap
                                                                        ${outEntry.jerseyNumber != null && outEntry.jerseyNumber > 0
                                                                            ? 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 border border-slate-200 dark:border-slate-700'
                                                                            : 'bg-amber-50 dark:bg-amber-900/20 text-amber-600 dark:text-amber-400 border border-amber-200 dark:border-amber-800'
                                                                        }
                                                                    `}>
                                                                        #{outEntry.jerseyNumber != null && outEntry.jerseyNumber > 0 ? outEntry.jerseyNumber : '—'}
                                                                    </span>
                                                                    <span className="text-slate-400 dark:text-slate-500">
                                                                        ({outEntry.positionDisplay || getPositionName(outEntry.orderIndex, format)})
                                                                    </span>
                                                                </div>
                                                            )}
                                                        </div>
                                                        <div className="flex flex-wrap items-center gap-1.5 text-green-600 dark:text-green-400">
                                                            <ArrowUp className="w-3.5 h-3.5 flex-shrink-0" />
                                                            <span className="font-medium break-words">{subInName}</span>
                                                            {inEntry && (
                                                                <div className="flex items-center gap-1 text-xs font-normal">
                                                                    <span className={`
                                                                        inline-flex items-center justify-center px-1.5 py-0.5 rounded text-xs font-bold whitespace-nowrap
                                                                        ${inEntry.jerseyNumber != null && inEntry.jerseyNumber > 0
                                                                            ? 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 border border-slate-200 dark:border-slate-700'
                                                                            : 'bg-amber-50 dark:bg-amber-900/20 text-amber-600 dark:text-amber-400 border border-amber-200 dark:border-amber-800'
                                                                        }
                                                                    `}>
                                                                        #{inEntry.jerseyNumber != null && inEntry.jerseyNumber > 0 ? inEntry.jerseyNumber : '—'}
                                                                    </span>
                                                                    <span className="text-slate-400 dark:text-slate-500">
                                                                        ({inEntry.positionDisplay || getPositionName(inEntry.orderIndex, format)})
                                                                    </span>
                                                                </div>
                                                            )}
                                                        </div>
                                                    </div>
                                                );
                                            }
                                            if (event.playerName) {
                                                const entry = findDashboardLineupEntry(event.playerName, event.teamId);
                                                return (
                                                    <div className="flex flex-wrap items-center gap-1.5 text-slate-700 dark:text-slate-300 font-medium text-sm">
                                                        <span className="break-words">{event.playerName}</span>
                                                        {entry && (
                                                            <div className="flex items-center gap-1 text-xs font-normal">
                                                                <span className={`
                                                                    inline-flex items-center justify-center px-1.5 py-0.5 rounded text-xs font-bold whitespace-nowrap
                                                                    ${entry.jerseyNumber != null && entry.jerseyNumber > 0
                                                                        ? 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 border border-slate-200 dark:border-slate-700'
                                                                        : 'bg-amber-50 dark:bg-amber-900/20 text-amber-600 dark:text-amber-400 border border-amber-200 dark:border-amber-800'
                                                                    }
                                                                `}>
                                                                    #{entry.jerseyNumber != null && entry.jerseyNumber > 0 ? entry.jerseyNumber : '—'}
                                                                </span>
                                                                <span className="text-slate-400 dark:text-slate-500">
                                                                    ({entry.positionDisplay || getPositionName(entry.orderIndex, format)})
                                                                </span>
                                                            </div>
                                                        )}
                                                    </div>
                                                );
                                            }
                                            if (isAdmin && !isMatchLocked && !['SCRUM', 'LINEOUT'].includes(event.eventType)) {
                                                return (
                                                    <button
                                                        type="button"
                                                        onClick={() => setAssigningEvent({ id: event.id, teamId: event.teamId, teamName: event.teamName })}
                                                        aria-label={`Add player to ${event.eventType} at ${event.minute}' for ${event.teamName}`}
                                                        className={compact
                                                            ? 'inline-flex items-center gap-1 min-h-[44px] text-xs font-semibold text-navy dark:text-navy-tint px-2.5 py-1 rounded-md border border-dashed border-blue-300 dark:border-blue-700 hover:bg-blue-50 dark:hover:bg-blue-900/20 whitespace-nowrap'
                                                            : 'inline-flex items-center gap-1 text-xs font-semibold text-navy dark:text-navy-tint px-2 py-1 rounded-md border border-dashed border-blue-300 dark:border-blue-700 hover:bg-blue-50 dark:hover:bg-blue-900/20 whitespace-nowrap'}
                                                    >
                                                        + Add player
                                                    </button>
                                                );
                                            }
                                            if (['SCRUM', 'LINEOUT'].includes(event.eventType)) {
                                                return compact ? null : <span>-</span>;
                                            }
                                            return <span>Team</span>;
                                        };

                                        const confirmDeleteEvent = (event: (typeof events)[number]) => {
                                            setConfirmModal({
                                                isOpen: true,
                                                title: 'Delete Event',
                                                message: 'Permanently delete this event?',
                                                onConfirm: async () => {
                                                    await removeEvent(event.id, selectedMatch.id);
                                                    await loadMatchDetail(selectedMatch.id);
                                                    showToast.success('Deleted');
                                                }
                                            });
                                        };

                                        if (isCompact) {
                                            if (reversedEvents.length === 0) {
                                                return (
                                                    <div className="text-center py-12 px-4 text-slate-400 dark:text-slate-500">
                                                        No events recorded yet. Start the match and tap an action.
                                                    </div>
                                                );
                                            }
                                            return (
                                                <RecordCardList className="p-3 space-y-2" aria-label="Match events">
                                                    {reversedEvents.map((event) => {
                                                        const subInName = parseSubInName(event);
                                                        const playerNode = renderEventPlayer(event, subInName, true);
                                                        return (
                                                            <RecordCard
                                                                key={event.id}
                                                                dense
                                                                title={renderEventAction(event)}
                                                                status={renderMinuteCell(event, true)}
                                                                body={
                                                                    <div className="flex items-center justify-between gap-2 min-w-0">
                                                                        <dl className="min-w-0 flex-1 space-y-0.5">
                                                                            {event.teamName && (
                                                                                <div className="min-w-0">
                                                                                    <dt className="sr-only">Team</dt>
                                                                                    <dd className="text-xs text-content-secondary truncate">
                                                                                        {event.teamName}
                                                                                    </dd>
                                                                                </div>
                                                                            )}
                                                                            {playerNode && (
                                                                                <div className="min-w-0">
                                                                                    <dt className="sr-only">Player</dt>
                                                                                    <dd className="min-w-0">
                                                                                        {playerNode}
                                                                                    </dd>
                                                                                </div>
                                                                            )}
                                                                        </dl>
                                                                        {isAdmin && !isMatchLocked && (
                                                                            <div className="shrink-0 flex items-center gap-0.5 -mr-1.5">
                                                                                <button
                                                                                    type="button"
                                                                                    title="Edit Minute"
                                                                                    aria-label={`Edit minute for ${event.eventType} at ${event.minute}'`}
                                                                                    onClick={() => setEditingEvent({ id: event.id, minute: event.minute || 0 })}
                                                                                    className="inline-flex items-center justify-center min-w-[44px] min-h-[44px] text-content-secondary hover:text-navy dark:hover:text-navy-tint transition-colors rounded-md hover:bg-black/5 dark:hover:bg-white/5"
                                                                                >
                                                                                    <Pencil className="w-4 h-4" />
                                                                                </button>
                                                                                <button
                                                                                    type="button"
                                                                                    title="Delete Event"
                                                                                    aria-label={`Delete ${event.eventType} at ${event.minute}'`}
                                                                                    onClick={() => confirmDeleteEvent(event)}
                                                                                    className="inline-flex items-center justify-center min-w-[44px] min-h-[44px] text-content-secondary hover:text-crimson dark:hover:text-crimson-tint transition-colors rounded-md hover:bg-crimson/10"
                                                                                >
                                                                                    <Trash className="w-4 h-4" />
                                                                                </button>
                                                                            </div>
                                                                        )}
                                                                    </div>
                                                                }
                                                            />
                                                        );
                                                    })}
                                                </RecordCardList>
                                            );
                                        }

                                        return (
                                            <Table>
                                                <TableHeader className="bg-slate-50/50 dark:bg-slate-900/50 sticky top-0 z-10 backdrop-blur-sm">
                                                    <TableRow className="border-slate-100 dark:border-white/5 hover:bg-transparent">
                                                        <TableHead className="w-16 text-slate-500 dark:text-slate-400 font-semibold">Min</TableHead>
                                                        <TableHead className="text-slate-500 dark:text-slate-400 font-semibold">Team</TableHead>
                                                        <TableHead className="text-slate-500 dark:text-slate-400 font-semibold">Action</TableHead>
                                                        <TableHead className="text-slate-500 dark:text-slate-400 font-semibold">Player</TableHead>
                                                        <TableHead className="w-12"></TableHead>
                                                    </TableRow>
                                                </TableHeader>
                                                <TableBody>
                                                    {reversedEvents.length === 0 ? (
                                                        <TableRow className="hover:bg-transparent">
                                                            <TableCell colSpan={5} className="text-center py-12 text-slate-400 dark:text-slate-500">
                                                                No events recorded yet. Start the match and tap an action.
                                                            </TableCell>
                                                        </TableRow>
                                                    ) : (
                                                        reversedEvents.map((event) => {
                                                            const subInName = parseSubInName(event);
                                                            return (
                                                                <TableRow key={event.id} className="border-slate-100 dark:border-slate-800/50 hover:bg-slate-50/80 dark:hover:bg-slate-800/30 transition-colors">
                                                                    <TableCell className="font-mono text-slate-600 dark:text-slate-300 font-bold">
                                                                        {renderMinuteCell(event, false)}
                                                                    </TableCell>
                                                                    <TableCell className="text-slate-700 dark:text-slate-300 font-medium">{event.teamName}</TableCell>
                                                                    <TableCell>
                                                                        {renderEventAction(event)}
                                                                    </TableCell>
                                                                    <TableCell className="text-slate-500 dark:text-slate-400">
                                                                        {renderEventPlayer(event, subInName, false)}
                                                                    </TableCell>
                                                                    <TableCell>
                                                                        {isAdmin && !isMatchLocked && (
                                                                            <div className="flex items-center gap-1">
                                                                                <button
                                                                                    type="button"
                                                                                    title="Edit Minute"
                                                                                    aria-label={`Edit minute for ${event.eventType} at ${event.minute}'`}
                                                                                    onClick={() => setEditingEvent({ id: event.id, minute: event.minute || 0 })}
                                                                                    className="text-slate-400 hover:text-navy dark:hover:text-navy-tint dark:text-slate-500 transition-colors p-1.5 rounded-md hover:bg-black/5 dark:hover:bg-white/5"
                                                                                >
                                                                                    <Pencil className="w-4 h-4" />
                                                                                </button>
                                                                                <button
                                                                                    type="button"
                                                                                    title="Delete Event"
                                                                                    aria-label={`Delete ${event.eventType} at ${event.minute}'`}
                                                                                    onClick={() => confirmDeleteEvent(event)}
                                                                                    className="text-slate-400 hover:text-red-500 dark:text-slate-500 dark:hover:text-red-400 transition-colors p-1.5 rounded-md hover:bg-red-50 dark:hover:bg-red-900/20"
                                                                                >
                                                                                    <Trash className="w-4 h-4" />
                                                                                </button>
                                                                            </div>
                                                                        )}
                                                                    </TableCell>
                                                                </TableRow>
                                                            );
                                                        })
                                                    )}
                                                </TableBody>
                                            </Table>
                                        );
                                    })()}
                                </div>
                            </GlassCardContent>
                        </GlassCard>

                    </div>

                    {/* Right Column (Integrity & Context) - spans 4 */}
                    <div className="xl:col-span-4 space-y-6">

                        {/* Integrity Console - Now Wrapped in GlassCard */}
                        {isAdmin && (
                            <div className="animate-in fade-in slide-in-from-right-4 duration-500 delay-100">
                                <GlassCard className="overflow-hidden bg-white/40 dark:bg-slate-900/40">
                                    <GlassCardHeader className="pb-2 border-b border-slate-100 dark:border-white/5">
                                        <div className="flex items-center justify-between">
                                            <GlassCardTitle className="text-sm uppercase tracking-wider text-slate-500 dark:text-slate-400">Integrity Audit</GlassCardTitle>
                                            <div className="px-2 py-0.5 rounded bg-slate-100 dark:bg-white/5 text-label font-mono text-slate-500 border border-slate-200 dark:border-white/5">LIVE</div>
                                        </div>
                                    </GlassCardHeader>
                                    <GlassCardContent className="pt-4">
                                        <MatchIntegrityConsole
                                            events={events}
                                        />
                                    </GlassCardContent>
                                </GlassCard>
                            </div>
                        )}

                        {/* Momentum / Timeline Visual */}
                        <GlassCard variant="subtle">
                            <GlassCardHeader className="pb-2">
                                <GlassCardTitle className="text-sm uppercase tracking-wider text-slate-500 dark:text-slate-400">Momentum</GlassCardTitle>
                            </GlassCardHeader>
                            <GlassCardContent>
                                <div className="max-h-[300px] overflow-y-auto pl-3 pr-2 py-2">
                                    <div className="relative border-l-2 border-slate-200 dark:border-slate-700 space-y-6">
                                        {/* Simple vertical timeline of scoring events */}
                                        {events.filter(e => SCORING_RULES[e.eventType] > 0).length === 0 && (
                                            <div className="text-sm text-slate-400 dark:text-slate-500 italic pl-6 pt-6">No scoring events yet.</div>
                                        )}
                                        {[...events].filter(e => SCORING_RULES[e.eventType] > 0).reverse().map(e => (
                                            <div key={e.id} className="relative pl-6 group">
                                                <div className={`absolute -left-[9px] top-1 w-4 h-4 rounded-full border-4 border-white dark:border-slate-900 ${e.teamId === selectedMatch.homeTeamId ? 'bg-navy' : 'bg-crimson'} shadow transition-transform group-hover:scale-125`} />
                                                <div className="flex flex-col">
                                                    <span className="text-label text-slate-400 dark:text-slate-500 font-mono mb-0.5">{e.minute} MIN</span>
                                                    <span className="text-base font-bold text-slate-800 dark:text-white leading-none">{e.eventType}</span>
                                                    <span className="text-xs text-slate-500 dark:text-slate-400 mt-1">{e.teamName}</span>
                                                </div>
                                            </div>
                                        ))}
                                    </div>
                                </div>
                            </GlassCardContent>
                        </GlassCard>

                        {/* Match Officials Component */}
                        <div className="animate-in fade-in slide-in-from-right-4 duration-500 delay-200">
                            <MatchOfficialAssignments 
                                matchId={selectedMatch.id} 
                                isLocked={isMatchLocked && !isAdmin} 
                            />
                        </div>

                    </div>
                </div>
            )}

            {/* Lineups Content */}
            {activeTab === 'lineups' && selectedMatch && (
                <div className="space-y-6 animate-in fade-in slide-in-from-bottom-4 duration-500">

                    {/* Team Switcher */}
                    <div className="flex justify-center">
                        <div className="bg-slate-100 dark:bg-white/5 p-1 rounded-lg inline-flex items-center border border-slate-200 dark:border-white/10">
                            <button
                                onClick={() => setLineupViewTeam('home')}
                                className={`
                                    px-4 py-1.5 rounded-md text-sm font-bold flex items-center gap-2 transition-all
                                    ${lineupViewTeam === 'home'
                                        ? 'bg-white dark:bg-slate-700 text-navy dark:text-navy-tint shadow-sm'
                                        : 'text-slate-500 dark:text-slate-400 hover:text-slate-700 dark:hover:text-slate-200'
                                    }
                                `}
                            >
                                <span className={`w-2 h-2 rounded-full ${lineupViewTeam === 'home' ? 'bg-navy' : 'bg-slate-300 dark:bg-slate-600'}`} />
                                {selectedMatch.homeTeamName}
                                <span className="text-label opacity-60 ml-1 shrink-0">HOME</span>
                            </button>
                            <button
                                onClick={() => setLineupViewTeam('away')}
                                className={`
                                    px-4 py-1.5 rounded-md text-sm font-bold flex items-center gap-2 transition-all
                                    ${lineupViewTeam === 'away'
                                        ? 'bg-white dark:bg-slate-700 text-red-600 dark:text-red-400 shadow-sm'
                                        : 'text-slate-500 dark:text-slate-400 hover:text-slate-700 dark:hover:text-slate-200'
                                    }
                                `}
                            >
                                <span className={`w-2 h-2 rounded-full ${lineupViewTeam === 'away' ? 'bg-red-500' : 'bg-slate-300 dark:bg-slate-600'}`} />
                                {selectedMatch.awayTeamName}
                                <span className="text-label opacity-60 ml-1 shrink-0">AWAY</span>
                            </button>
                        </div>
                    </div>

                    {/* Conditional Rendering based on Selection */}
                    <div className="min-h-[500px]">
                        {lineupViewTeam === 'home' ? (
                            <div className="space-y-4 animate-in fade-in slide-in-from-left-4 duration-300">
                                <div className="flex items-center gap-3 mb-2">
                                    <h2 className="text-xl font-bold text-foreground">Home Squad</h2>
                                </div>
                                <MatchLineupEditor
                                    matchId={selectedMatch.id}
                                    teamId={selectedMatch.homeTeamId}
                                    homeTeamId={selectedMatch.homeTeamId}
                                    matchStatus={selectedMatch.status}
                                    isLocked={!isAdmin}
                                    maxStarters={selectedMatch.startersCount || 15}
                                    maxBench={selectedMatch.maxBenchCount || 10}
                                    onLineupUpdate={fetchLineups}
                                />
                            </div>
                        ) : (
                            <div className="space-y-4 animate-in fade-in slide-in-from-right-4 duration-300">
                                <div className="flex items-center gap-3 mb-2">
                                    <h2 className="text-xl font-bold text-foreground">Away Squad</h2>
                                </div>
                                <MatchLineupEditor
                                    matchId={selectedMatch.id}
                                    teamId={selectedMatch.awayTeamId}
                                    homeTeamId={selectedMatch.homeTeamId} // Always pass home team ID to identifying logic
                                    matchStatus={selectedMatch.status}
                                    isLocked={!isAdmin}
                                    maxStarters={selectedMatch.startersCount || 15}
                                    maxBench={selectedMatch.maxBenchCount || 10}
                                    onLineupUpdate={fetchLineups}
                                />
                            </div>
                        )}
                    </div>
                </div>
            )}

            {/* Moments Tab */}
            {activeTab === 'moments' && (
                <div className="max-w-4xl mx-auto mt-6">
                    <MatchMoments match={{
                        ...selectedMatch,
                        homeTeamName: selectedMatch.homeTeamName || '',
                        awayTeamName: selectedMatch.awayTeamName || '',
                        stage: selectedMatch.stage?.name,
                        matchTime: "",
                        venue: selectedMatch.venue || undefined,
                        events: events.map(e => ({
                            id: e.id,
                            matchId: e.matchId,
                            teamId: e.teamId,
                            teamName: e.teamName,
                            playerId: e.playerId || undefined,
                            playerName: e.playerName || undefined,
                            playerInName: e.playerInName ?? e.relatedPlayerName ?? undefined,
                            secondYellow: e.secondYellow,
                            eventType: e.eventType,
                            minute: e.minute === null ? undefined : e.minute,
                            notes: e.notes || undefined,
                            points: SCORING_RULES[e.eventType] || 0
                        })),
                        homeScore: calculatedScores.homeScore,
                        awayScore: calculatedScores.awayScore
                    }}
                        fullTimeMinutes={(() => {
                            if (formatConfig?.matchDurationMinutes) return formatConfig.matchDurationMinutes;

                            const starters = selectedMatch.startersCount || 15;
                            switch (starters) {
                                case 7: return 14; // Sevens (7 min halves)
                                case 10: return 20; // Tens (10 min halves)
                                case 15: return 80; // Union (40 min halves)
                                case 13: return 80; // League (40 min halves)
                                case 6: return 40; // Touch (20 min halves) - common international format
                                default: return 80;
                            }
                        })()}
                        isOneWay={formatConfig?.isOneWayMatch || false}
                    />
                </div>
            )}

            {/* Overlays */}

            {/* Team Selector Overlay */}
            {interactionState === 'SELECT_TEAM' && (
                <div className="fixed inset-0 z-[100] bg-black/80 backdrop-blur-sm flex items-center justify-center p-6 animate-in fade-in duration-200">
                    <div className="w-full max-w-sm space-y-4">
                        <h2 className="text-2xl font-bold text-white text-center mb-8">Select Team</h2>

                        <button
                            onClick={() => handleTeamSelect(selectedMatch.homeTeamId, selectedMatch.homeTeamName || '')}
                            className="w-full bg-navy hover:bg-deep-navy dark:hover:bg-[#1F5BB3] text-white p-6 rounded-2xl text-xl font-black uppercase tracking-wider shadow-lg flex justify-between items-center group transition-all hover:scale-[1.02]"
                        >
                            <span>{selectedMatch.homeTeamName}</span>
                            <span className="text-sm bg-black/20 px-2 py-1 rounded group-hover:bg-black/30">HOME</span>
                        </button>

                        <button
                            onClick={() => handleTeamSelect(selectedMatch.awayTeamId, selectedMatch.awayTeamName || '')}
                            className="w-full bg-red-600 hover:bg-red-500 text-white p-6 rounded-2xl text-xl font-black uppercase tracking-wider shadow-lg flex justify-between items-center group transition-all hover:scale-[1.02]"
                        >
                            <span>{selectedMatch.awayTeamName}</span>
                            <span className="text-sm bg-black/20 px-2 py-1 rounded group-hover:bg-black/30">AWAY</span>
                        </button>

                        <button
                            onClick={() => { setInteractionState('IDLE'); setDraftAction(null); }}
                            className="w-full mt-8 p-4 text-slate-400 font-bold hover:text-white transition-colors"
                        >
                            Cancel
                        </button>
                    </div>
                </div>
            )}

            {/* Player Picker Overlay */}
            {interactionState === 'SELECT_PLAYER' && draftAction && (
                <PlayerPicker
                    teamName={draftAction.teamName || 'Team'}
                    players={getPlayersForPicker()}
                    onSelect={handlePlayerSelect}
                    onCancel={() => { setInteractionState('IDLE'); setDraftAction(null); setSubStep('OUT'); }}
                    isSubstitution={draftAction.type === 'SUBSTITUTION'}
                    subStep={subStep}
                />
            )}

            {/* Player Picker: attach a player to a team-only score */}
            {assigningEvent && (
                <PlayerPicker
                    teamName={assigningEvent.teamName || 'Team'}
                    players={getPlayersForTeam(assigningEvent.teamId)}
                    onSelect={handleAssignPlayer}
                    onCancel={() => setAssigningEvent(null)}
                    title="Who scored this?"
                    hideTeamOnly
                />
            )}

            {/* Confirm Modal */}
            <ConfirmModal
                isOpen={confirmModal.isOpen}
                title={confirmModal.title}
                message={confirmModal.message}
                onConfirm={() => {
                    confirmModal.onConfirm();
                    setConfirmModal(prev => ({ ...prev, isOpen: false }));
                }}
                onClose={() => setConfirmModal(prev => ({ ...prev, isOpen: false }))}
            />

            {/* Walkover: pick the side that advances. No score is recorded. */}
            <Modal
                isOpen={walkoverModalOpen}
                onClose={() => setWalkoverModalOpen(false)}
                title="Record Walkover"
                size="sm"
            >
                <div className="space-y-4">
                    <p className="text-sm text-muted-foreground leading-relaxed">
                        Choose the team that advances. The match is awarded 28–0 to that side,
                        the World Rugby convention for a forfeit, and counts in the standings.
                    </p>
                    <div className="space-y-2">
                        <Button
                            variant="outline"
                            className="w-full justify-center"
                            onClick={() => submitWalkover(selectedMatch.homeTeamId!)}
                            disabled={!selectedMatch.homeTeamId}
                        >
                            {selectedMatch.homeTeamName || 'Home'} wins
                        </Button>
                        <Button
                            variant="outline"
                            className="w-full justify-center"
                            onClick={() => submitWalkover(selectedMatch.awayTeamId!)}
                            disabled={!selectedMatch.awayTeamId}
                        >
                            {selectedMatch.awayTeamName || 'Away'} wins
                        </Button>
                    </div>
                    <div className="flex justify-end pt-2">
                        <Button variant="cancel" onClick={() => setWalkoverModalOpen(false)}>
                            Cancel
                        </Button>
                    </div>
                </div>
            </Modal>

            {/* Level Knockout Tie-Break Modal */}
            {selectedMatch && (
                <LevelKnockoutTieBreakModal
                    isOpen={isTieBreakModalOpen}
                    onClose={() => setIsTieBreakModalOpen(false)}
                    match={selectedMatch}
                    calculatedScores={calculatedScores}
                    formatConfig={formatConfig}
                    onSuccess={async () => {
                        setIsTieBreakModalOpen(false);
                        setIsTimerRunning(false);
                        setIsExtraTimeLive(false);
                        await loadMatchDetail(selectedMatch.id);
                    }}
                    onStartExtraTime={handleStartExtraTime}
                />
            )}
        </div>
    );
};
