export type MatchDecidedBy =
    | 'FIRST_TRY'
    | 'EXTRA_TIME'
    | 'DROP_KICKS'
    | 'COIN_TOSS'
    | 'JOINT_WINNERS';

export type MatchResultType = 'NORMAL' | 'WALKOVER' | 'BYE';

export interface MatchOutcomeInput {
    status?: string | null;
    homeScore?: number | null;
    awayScore?: number | null;
    homeTeamId?: string | null;
    awayTeamId?: string | null;
    winnerTeamId?: string | null;
    decidedBy?: MatchDecidedBy | null;
    dropKicksHome?: number | null;
    dropKicksAway?: number | null;
    resultType?: MatchResultType | null;
}

export interface MatchOutcome {
    hasScores: boolean;
    homeScore: number;
    awayScore: number;
    isCompleted: boolean;
    isLive: boolean;
    isScheduled: boolean;
    isCancelled: boolean;
    isJointWinner: boolean;
    isHomeWinner: boolean;
    isAwayWinner: boolean;
    isTie: boolean;
}

export type MatchOutcomeTranslateFn = (key: string, options?: Record<string, unknown>) => string;

/**
 * Computes winner/tie/status flags shared by public MatchCard and AdminMatchCard.
 * Winner flags follow MatchCard's exact rules: whenever scores exist, the leading side
 * (or tie-break winnerTeamId when level) is marked winner regardless of whether the match
 * is completed or still live. For completed walkovers/byes without scores, winnerTeamId
 * determines the winner.
 */
export function getMatchOutcome(match: MatchOutcomeInput): MatchOutcome {
    const status = (match.status || '').toUpperCase();
    const isCompleted = ['COMPLETED', 'FULL_TIME', 'FINISHED'].includes(status);
    const isLive = ['LIVE', 'ONGOING', 'IN_PROGRESS'].includes(status);
    const isScheduled = status === 'SCHEDULED';
    const isCancelled = ['CANCELLED', 'ABANDONED'].includes(status);

    const hasScores =
        match.homeScore !== undefined &&
        match.awayScore !== undefined &&
        match.homeScore !== null &&
        match.awayScore !== null;
    const homeScore = match.homeScore ?? 0;
    const awayScore = match.awayScore ?? 0;

    const isJointWinner = isCompleted && match.decidedBy === 'JOINT_WINNERS';
    const winnerMatchesHome = Boolean(
        match.winnerTeamId && match.homeTeamId && match.winnerTeamId === match.homeTeamId
    );
    const winnerMatchesAway = Boolean(
        match.winnerTeamId && match.awayTeamId && match.winnerTeamId === match.awayTeamId
    );

    const isHomeWinner =
        isJointWinner ||
        (hasScores
            ? homeScore > awayScore || (homeScore === awayScore && winnerMatchesHome)
            : isCompleted && winnerMatchesHome);

    const isAwayWinner =
        isJointWinner ||
        (hasScores
            ? awayScore > homeScore || (homeScore === awayScore && winnerMatchesAway)
            : isCompleted && winnerMatchesAway);

    const isTie = hasScores && homeScore === awayScore && !match.winnerTeamId;

    return {
        hasScores,
        homeScore,
        awayScore,
        isCompleted,
        isLive,
        isScheduled,
        isCancelled,
        isJointWinner,
        isHomeWinner,
        isAwayWinner,
        isTie,
    };
}

/**
 * Formats the short tie-break label shown beneath the score (shared by MatchCard and AdminMatchCard).
 */
export function formatShortTieBreak(
    match: Pick<MatchOutcomeInput, 'decidedBy' | 'dropKicksHome' | 'dropKicksAway'>,
    t: MatchOutcomeTranslateFn
): string | null {
    if (!match.decidedBy) return null;
    if (match.decidedBy === 'JOINT_WINNERS') return t('match:tieBreak.jointWinners');
    if (match.decidedBy === 'FIRST_TRY') return t('match:tieBreak.shortFirstTry');
    if (match.decidedBy === 'EXTRA_TIME') return t('match:tieBreak.shortExtraTime');
    if (match.decidedBy === 'DROP_KICKS') {
        return t('match:tieBreak.shortDropKicks', {
            home: match.dropKicksHome ?? 0,
            away: match.dropKicksAway ?? 0,
        });
    }
    if (match.decidedBy === 'COIN_TOSS') return t('match:tieBreak.shortCoinToss');
    return null;
}
