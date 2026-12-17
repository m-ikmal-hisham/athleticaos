import { useState, useEffect } from 'react';
import { rosterService } from '@/services/rosterService';
import { PlayerSuspensionDTO } from '@/types/roster.types';
import { GlassCard } from '@/components/GlassCard';
import { Badge } from '@/components/Badge';
import { ShieldWarning, Warning } from '@phosphor-icons/react';

interface SuspensionWidgetProps {
    tournamentId: string;
}

export function SuspensionWidget({ tournamentId }: SuspensionWidgetProps) {
    const [suspensions, setSuspensions] = useState<PlayerSuspensionDTO[]>([]);
    const [loading, setLoading] = useState(true);

    useEffect(() => {
        loadSuspensions();
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [tournamentId]);

    const loadSuspensions = async () => {
        try {
            setLoading(true);
            // Fetch all suspensions (history)
            const data = await rosterService.getActiveSuspensions(tournamentId, false);
            setSuspensions(data);
        } catch (err) {
            console.error('Failed to load suspensions:', err);
        } finally {
            setLoading(false);
        }
    };

    if (loading) {
        return (
            <GlassCard>
                <div className="flex items-center justify-between gap-2 px-5 py-4 border-b border-line-subtle">
                    <h3 className="text-lg font-semibold">Suspensions</h3>
                </div>
                <div className="px-5 py-4 text-center text-slate-500">Loading...</div>
            </GlassCard>
        );
    }

    // Crimson only signals an active danger status (STYLE_GUIDE §2); history alone stays neutral
    const hasActive = suspensions.some((s) => s.isActive);

    return (
        <GlassCard>
            <div className="flex items-center justify-between gap-2 px-5 py-4 border-b border-line-subtle">
                <div className="flex items-center gap-2">
                    <ShieldWarning
                        className={hasActive ? 'w-5 h-5 text-crimson dark:text-crimson-tint' : 'w-5 h-5 text-content-secondary'}
                        weight={hasActive ? 'fill' : 'duotone'}
                    />
                    <h3 className="text-lg font-semibold">Suspensions</h3>
                </div>
                <span className="text-sm text-slate-500">{suspensions.length} total</span>
            </div>

            {suspensions.length === 0 ? (
                <div className="p-8 text-center text-slate-500">
                    <Warning className="w-12 h-12 mx-auto text-black/60 dark:text-white/60 mb-2" />
                    <p>No suspensions recorded</p>
                </div>
            ) : (
                <div className="divide-y divide-slate-200 dark:divide-slate-800 max-h-[400px] overflow-y-auto">
                    {suspensions.map((suspension) => (
                        <div key={suspension.id} className="px-5 py-4 hover:bg-slate-50 dark:hover:bg-slate-800/50 transition-colors">
                            <div className="flex items-start justify-between">
                                <div className="flex-1">
                                    <div className="flex items-center gap-2">
                                        <p className="font-medium text-slate-900 dark:text-white">
                                            {suspension.playerName}
                                        </p>
                                        {!suspension.isActive && (
                                            <Badge variant="secondary" className="text-label">
                                                SERVED
                                            </Badge>
                                        )}
                                    </div>
                                    <p className="text-xs text-slate-500 mt-0.5">
                                        {suspension.teamName}
                                    </p>
                                    <div className="text-sm text-slate-600 dark:text-slate-400 mt-1">
                                        {/* If we have match info, try to reconstruct a cleaner message or show link */}
                                        {suspension.matchId && suspension.matchLabel ? (
                                            <>
                                                <span>{suspension.reason.split(' in match')[0]} in match </span>
                                                <a
                                                    href={`/dashboard/matches/${suspension.matchId}`}
                                                    className="text-brand-text hover:underline font-medium"
                                                    target="_blank"
                                                    rel="noopener noreferrer"
                                                >
                                                    {suspension.matchLabel}
                                                </a>
                                            </>
                                        ) : (
                                            suspension.reason
                                        )}
                                    </div>
                                </div>
                                <div className="ml-4 text-right">
                                    {suspension.isActive ? (
                                        <Badge variant="danger">
                                            {suspension.matchesRemaining} left
                                        </Badge>
                                    ) : (
                                        <Badge variant="secondary">
                                            Cleared
                                        </Badge>
                                    )}
                                </div>
                            </div>
                        </div>
                    ))}
                </div>
            )}
        </GlassCard>
    );
}
