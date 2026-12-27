import { useEffect, useState, useMemo } from 'react';
import { MagnifyingGlass, Plus, Calendar, Trash, CheckSquare, X } from '@phosphor-icons/react';
import { useNavigate } from 'react-router-dom';
import { PageHeader } from '@/components/PageHeader';
import { Button } from '@/components/Button';
import { Input } from '@/components/Input';
import { AdminMatchCard, AdminMatchCardSkeleton } from '@/components/match/AdminMatchCard';
import { useMatchesStore } from '@/store/matches.store';
import { MatchStatus } from '@/types';
import { useAuthStore } from '@/store/auth.store';
import { updateMatch } from '@/api/matches.api';
import { SmartFilterPills, FilterOption } from '@/components/SmartFilterPills';
import { EmptyState } from '@/components/EmptyState';
import { clsx } from 'clsx';
import { showToast } from '@/lib/customToast';

import { ConfirmModal } from '@/components/ConfirmModal';
import { useTranslation } from 'react-i18next';
import { useSpotlightTournament } from '@/hooks/useSpotlightTournament';

export const Matches = () => {
    const navigate = useNavigate();
    const { i18n } = useTranslation();
    const t = i18n.getFixedT('en', 'admin');
    const { tournaments } = useSpotlightTournament({ isAdmin: true });
    const { matches, loadingList, filters, setFilters, loadMatches, deleteMatch, deleteMatches } = useMatchesStore();
    const { user } = useAuthStore();
    const [searchTerm, setSearchTerm] = useState('');
    const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
    const [isSelectionMode, setIsSelectionMode] = useState(false);
    const [confirmModal, setConfirmModal] = useState({
        isOpen: false,
        title: '',
        message: '',
        onConfirm: () => { },
        variant: 'primary' as 'primary' | 'destructive',
        confirmText: 'Confirm'
    });

    useEffect(() => {
        loadMatches();
    }, [loadMatches, filters]);

    const isAdmin = user?.roles?.some(r => ['ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_CLUB_ADMIN'].includes(r));
    const canDelete = user?.roles?.some(r => ['ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN'].includes(r));

    const filteredMatches = matches.filter(m =>
        (m.homeTeamName || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
        (m.awayTeamName || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
        (m.venue && m.venue.toLowerCase().includes(searchTerm.toLowerCase()))
    );

    const displayedMatches = useMemo(() => {
        if (filters.status === 'COMPLETED') {
            return [...filteredMatches].sort((a, b) => {
                const dateA = a.matchDate || '';
                const dateB = b.matchDate || '';
                const dateCmp = dateB.localeCompare(dateA);
                if (dateCmp !== 0) return dateCmp;
                const timeA = a.kickOffTime || '';
                const timeB = b.kickOffTime || '';
                return timeB.localeCompare(timeA);
            });
        }
        return filteredMatches;
    }, [filteredMatches, filters.status]);

    const handleStartMatch = (matchId: string, e: React.MouseEvent) => {
        e.stopPropagation();

        setConfirmModal({
            isOpen: true,
            title: 'Start Match',
            message: 'Start this match? This will change the status to ONGOING.',
            confirmText: 'Start Match',
            variant: 'primary',
            onConfirm: async () => {
                try {
                    const match = matches.find(m => m.id === matchId);
                    if (!match) return;

                    await updateMatch(matchId, {
                        matchDate: match.matchDate,
                        kickOffTime: match.kickOffTime,
                        venue: match.venue,
                        status: 'ONGOING',
                        homeScore: 0,
                        awayScore: 0,
                        phase: match.phase,
                        matchCode: match.matchCode
                    });

                    await loadMatches();
                } catch (error) {
                    console.error('Failed to start match', error);
                }
            }
        });
    };

    const handleEdit = (matchId: string, e: React.MouseEvent) => {
        e.stopPropagation();
        navigate(`/dashboard/matches/${matchId}/edit`);
    };

    const toggleSelection = (matchId: string) => {
        const newSelected = new Set(selectedIds);
        if (newSelected.has(matchId)) {
            newSelected.delete(matchId);
        } else {
            newSelected.add(matchId);
        }
        setSelectedIds(newSelected);
        if (newSelected.size === 0) {
            setIsSelectionMode(false);
        }
    };

    const handleSelectAll = () => {
        if (selectedIds.size === filteredMatches.length) {
            setSelectedIds(new Set());
            setIsSelectionMode(false);
        } else {
            setSelectedIds(new Set(filteredMatches.map(m => m.id)));
            setIsSelectionMode(true);
        }
    };

    const toggleSelectionMode = () => {
        if (isSelectionMode) {
            setSelectedIds(new Set());
            setIsSelectionMode(false);
        } else {
            setIsSelectionMode(true);
        }
    };

    const handleBulkDelete = () => {
        setConfirmModal({
            isOpen: true,
            title: 'Delete Matches',
            message: `Are you sure you want to delete ${selectedIds.size} matches? This action cannot be undone.`,
            confirmText: 'Delete',
            variant: 'destructive',
            onConfirm: async () => {
                try {
                    await deleteMatches(Array.from(selectedIds));
                    setSelectedIds(new Set());
                    setIsSelectionMode(false);
                    showToast.success('Matches deleted successfully');
                } catch (error) {
                    console.error('Failed to bulk delete', error);
                    showToast.error('Failed to delete matches');
                }
            }
        });
    };

    const handleDelete = (matchId: string, e: React.MouseEvent) => {
        e.stopPropagation();
        setConfirmModal({
            isOpen: true,
            title: 'Delete Match',
            message: 'Are you sure you want to delete this match? This action cannot be undone.',
            confirmText: 'Delete',
            variant: 'destructive',
            onConfirm: async () => {
                try {
                    await deleteMatch(matchId);
                    // Toast is handled by store or we can add here if store doesn't
                } catch (error) {
                    console.error('Failed to delete match', error);
                }
            }
        });
    };

    // Filter Options
    const statusOptions: FilterOption[] = useMemo(() => [
        { id: 'SCHEDULED', label: 'Scheduled', count: matches.filter(m => m.status === 'SCHEDULED').length },
        { id: 'ONGOING', label: 'Live', count: matches.filter(m => m.status === 'ONGOING').length },
        { id: 'COMPLETED', label: 'Finished', count: matches.filter(m => m.status === 'COMPLETED').length },
        { id: 'CANCELLED', label: 'Cancelled' },
    ], [matches]);

    return (
        <div className="space-y-6 animate-in fade-in duration-500 relative">
            <PageHeader
                title="Matches"
                description="View and manage match schedules and results."
                action={
                    <div className="flex gap-2">
                        {isAdmin && (
                            <Button
                                variant={isSelectionMode ? "secondary" : "ghost"}
                                onClick={toggleSelectionMode}
                                title="Toggle Selection Mode"
                            >
                                <CheckSquare className={clsx("w-5 h-5", isSelectionMode && "text-navy dark:text-navy-tint")} />
                            </Button>
                        )}
                        {isAdmin && (
                            <Button onClick={() => navigate('/dashboard/matches/new')} className="gap-2">
                                <Plus className="w-4 h-4" />
                                New Match
                            </Button>
                        )}
                    </div>
                }
            />

            {/* Controls Layout */}
            <div className="flex flex-col md:flex-row gap-4 items-start md:items-center justify-between">
                <div className="flex gap-2 w-full md:w-auto flex-1 max-w-lg">
                    <div className="relative flex-1">
                        <MagnifyingGlass className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-muted border-line-subtle" />
                        <Input
                            enterKeyHint="search"
                            placeholder="Search matches by team or venue..."
                            className="pl-9 bg-glass-bg border-line-subtle transition-colors"
                            value={searchTerm}
                            onChange={(e) => setSearchTerm(e.target.value)}
                        />
                    </div>
                </div>

                <SmartFilterPills
                    options={statusOptions}
                    selectedId={filters.status && filters.status !== 'ALL' ? filters.status : null}
                    onSelect={(id) => setFilters({ status: (id as MatchStatus) || 'ALL' })}
                    className="w-full md:w-auto"
                />
            </div>

            {filters.tournamentId && (
                <div className="flex items-center gap-2">
                    <span className="inline-flex items-center gap-2 px-3 py-1.5 rounded-full text-xs font-semibold bg-navy/10 dark:bg-white/10 text-navy dark:text-navy-tint border border-navy/20 dark:border-white/20">
                        <span>
                            {t('matches.filterChip', {
                                name:
                                    tournaments.find((t) => t.id === filters.tournamentId)?.name ||
                                    'Tournament',
                            })}
                        </span>
                        <button
                            type="button"
                            onClick={() => {
                                setFilters({ tournamentId: undefined });
                                void loadMatches();
                            }}
                            className="hover:opacity-75 transition-opacity p-0.5 rounded-full hover:bg-black/10 dark:hover:bg-white/10"
                            aria-label={t('matches.clearFilter')}
                        >
                            <X size={14} weight="bold" />
                        </button>
                    </span>
                </div>
            )}

            {loadingList ? (
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
                    {Array.from({ length: 9 }).map((_, i) => (
                        <AdminMatchCardSkeleton key={i} />
                    ))}
                </div>
            ) : filteredMatches.length === 0 ? (
                <EmptyState
                    icon={Calendar}
                    title="No matches found"
                    description="Try adjusting your search or filters."
                    actionLabel={isAdmin ? "Schedule Match" : undefined}
                    onAction={isAdmin ? () => navigate('/dashboard/matches/new') : undefined}
                    className="min-h-[400px] border-dashed border-white/10"
                />
            ) : (
                <>
                    {/* Bulk Actions Bar */}
                    {isSelectionMode && selectedIds.size > 0 && (
                        <div className="sticky top-4 z-40 bg-glass-bg backdrop-blur-xl border border-line-subtle rounded-xl p-3 flex items-center justify-between shadow-2xl animate-in slide-in-from-top-4 mb-4">
                            <div className="flex items-center gap-4 px-2">
                                <Button
                                    size="sm"
                                    variant="ghost"
                                    onClick={() => setSelectedIds(new Set())}
                                    className="h-8 w-8 p-0"
                                >
                                    <X className="w-4 h-4" />
                                </Button>
                                <div className="text-sm font-medium">
                                    <span className="text-primary-400 font-bold">{selectedIds.size}</span> selected
                                </div>
                                <div className="h-4 w-px bg-white/10" />
                                <Button
                                    size="sm"
                                    variant="ghost"
                                    onClick={handleSelectAll}
                                    className="text-xs h-7"
                                >
                                    {selectedIds.size === filteredMatches.length ? 'Deselect All' : 'Select All'}
                                </Button>
                            </div>

                            <div className="flex items-center gap-2">
                                {canDelete && (
                                    <Button
                                        size="sm"
                                        className="bg-red-500/10 text-red-500 hover:bg-red-500 hover:text-white border-0"
                                        onClick={handleBulkDelete}
                                    >
                                        <Trash className="w-4 h-4 mr-2" />
                                        Delete Selected
                                    </Button>
                                )}
                            </div>
                        </div>
                    )}

                    <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
                        {displayedMatches.map((m) => (
                            <AdminMatchCard
                                key={m.id}
                                match={m}
                                isAdmin={Boolean(isAdmin)}
                                canDelete={Boolean(canDelete)}
                                isSelectionMode={isSelectionMode}
                                isSelected={selectedIds.has(m.id)}
                                onToggleSelect={toggleSelection}
                                onStart={handleStartMatch}
                                onEdit={handleEdit}
                                onDelete={handleDelete}
                            />
                        ))}
                    </div>
                </>
            )}
            {/* Other existing modals/content */}
            <ConfirmModal
                isOpen={confirmModal.isOpen}
                onClose={() => setConfirmModal(prev => ({ ...prev, isOpen: false }))}
                onConfirm={confirmModal.onConfirm}
                title={confirmModal.title}
                message={confirmModal.message}
                confirmText={confirmModal.confirmText}
                variant={confirmModal.variant}
            />
        </div>
    );
};
