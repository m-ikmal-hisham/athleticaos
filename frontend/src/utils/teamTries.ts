export interface TeamTriesSource {
    teamId?: string | null;
    triesScored?: number | null;
}

/**
 * Returns the team's total tries scored when the stats payload is backed by a
 * valid teamId and a finite number. Returns null otherwise so backend error
 * fallbacks (all zeros with no teamId) are not shown as 0 tries.
 */
export function getTeamTriesScored(
    stats: TeamTriesSource | null | undefined,
): number | null {
    if (!stats || typeof stats.teamId !== 'string' || stats.teamId.trim().length === 0) {
        return null;
    }
    if (typeof stats.triesScored !== 'number' || !Number.isFinite(stats.triesScored)) {
        return null;
    }
    return stats.triesScored;
}
