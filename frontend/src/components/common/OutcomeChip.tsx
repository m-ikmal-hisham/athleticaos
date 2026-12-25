import { useTranslation } from 'react-i18next';

export type MatchOutcome = 'W' | 'L' | 'D';

export interface OutcomeChipProps {
    outcome: MatchOutcome;
    mode: 'public' | 'admin';
}

export function OutcomeChip({ outcome, mode }: OutcomeChipProps) {
    const { t } = useTranslation(['profile']);

    const labels: Record<MatchOutcome, { short: string; full: string; styles: string }> = {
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
}
