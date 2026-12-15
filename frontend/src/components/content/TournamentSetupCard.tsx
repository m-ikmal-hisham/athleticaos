import { useEffect, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { clsx } from 'clsx';
import { CheckCircle, WarningCircle } from '@phosphor-icons/react';
import { GlassCard } from '@/components/GlassCard';
import { Stepper, type StepItem } from '@/components/common/Stepper';
import type {
    BracketViewResponse,
    Team,
    Tournament,
    TournamentStageBracket,
} from '@/types';
import type { TournamentReadinessResponse } from '@/services/tournamentService';

export interface TournamentSetupStats {
    totalTeams?: number;
    totalMatches?: number;
    totalPlayers?: number;
}

export interface TournamentSetupCardProps {
    tournament: Tournament;
    stats: TournamentSetupStats | null;
    bracket: BracketViewResponse | null;
    teams: Team[] | null;
    readiness: TournamentReadinessResponse | null;
    setupLoaded: boolean;
    activeTab: string;
    compact?: boolean;
    onSelectTab: (tabId: string) => void;
    onOpenSetupCheck?: () => void;
    className?: string;
}

interface SetupStep extends StepItem {
    tabId: string;
}

function isKnockoutStageBracket(entry: TournamentStageBracket): boolean {
    const { stage } = entry;
    if (stage.knockoutStage) return true;
    return stage.stageType !== 'POOL' && !stage.groupStage && !stage.roundRobin;
}

export function computeTournamentSetupProgress({
    tournament,
    stats,
    bracket,
    teams,
    readiness,
}: {
    tournament: Tournament;
    stats: TournamentSetupStats | null;
    bracket: BracketViewResponse | null;
    teams: Team[] | null;
    readiness: TournamentReadinessResponse | null;
}) {
    const categories = tournament.categories ?? [];
    const hasCategories = categories.length > 0;
    const stages = bracket?.stages ?? [];
    const knockoutStages = stages.filter(isKnockoutStageBracket);

    const hasKnockoutFormat =
        tournament.competitionType === 'KNOCKOUT' ||
        tournament.competitionType === 'CUP' ||
        tournament.competitionType === 'GROUP_KNOCKOUT' ||
        knockoutStages.length > 0;

    // 1. Teams: at least 2 teams (per category if categories exist)
    const totalTeams = stats?.totalTeams ?? 0;
    const teamsDone = hasCategories
        ? teams !== null &&
          categories.every(
              (cat) => teams.filter((team) => team.tournamentCategoryId === cat.id).length >= 2
          )
        : totalTeams >= 2;

    // 2. Format & stages: pools, round robin, or knockout stage configured (or global format saved)
    const hasConfiguredStage = stages.some(
        (entry) =>
            entry.stage.groupStage ||
            entry.stage.roundRobin ||
            entry.stage.knockoutStage ||
            entry.stage.stageType === 'POOL'
    );
    const formatDone = hasConfiguredStage || Boolean(tournament.rugbyFormat);

    // 3. Matches: at least 1 match generated
    const matchesDone = (stats?.totalMatches ?? 0) >= 1;

    // 4. Bracket (only when format has a knockout stage): at least 1 knockout match exists
    const bracketDone = knockoutStages.some((entry) => entry.matches.length >= 1);

    // 5. Rosters: at least 1 team and readiness reports zero TEAM_WITHOUT_ROSTER issues
    const rostersDone =
        totalTeams > 0 &&
        readiness !== null &&
        !readiness.issues.some((issue) => issue.code === 'TEAM_WITHOUT_ROSTER');

    const stepIds = [
        'teams',
        'format',
        'matches',
        ...(hasKnockoutFormat ? ['bracket'] : []),
        'rosters',
    ] as const;

    const doneSet = new Set<string>();
    if (teamsDone) doneSet.add('teams');
    if (formatDone) doneSet.add('format');
    if (matchesDone) doneSet.add('matches');
    if (hasKnockoutFormat && bracketDone) doneSet.add('bracket');
    if (rostersDone) doneSet.add('rosters');

    const firstIncomplete = stepIds.findIndex((stepId) => !doneSet.has(stepId));
    const allDone = firstIncomplete === -1;
    const readinessErrorCount =
        readiness?.issues.filter((issue) => issue.severity === 'ERROR').length ?? 0;
    const isSetupComplete = allDone && readinessErrorCount === 0;

    return {
        hasKnockoutFormat,
        completed: doneSet,
        firstIncomplete,
        allDone,
        readinessErrorCount,
        isSetupComplete,
    };
}

export function TournamentSetupCard({
    tournament,
    stats,
    bracket,
    teams,
    readiness,
    setupLoaded,
    activeTab,
    compact = false,
    onSelectTab,
    onOpenSetupCheck,
    className = '',
}: TournamentSetupCardProps) {
    const { t } = useTranslation('admin');
    const [showStepsWhenComplete, setShowStepsWhenComplete] = useState(false);

    useEffect(() => {
        setShowStepsWhenComplete(false);
    }, [tournament.id]);

    const {
        steps,
        completed,
        currentIndex,
        allDone,
        readinessErrorCount,
        isSetupComplete,
    } = useMemo(() => {
        const progress = computeTournamentSetupProgress({
            tournament,
            stats,
            bracket,
            teams,
            readiness,
        });

        const stepList: SetupStep[] = [
            {
                id: 'teams',
                tabId: 'teams',
                label: t('tournamentSetup.steps.teams'),
                shortLabel: t('tournamentSetup.stepsShort.teams'),
            },
            {
                id: 'format',
                tabId: 'format',
                label: t('tournamentSetup.steps.format'),
                shortLabel: t('tournamentSetup.stepsShort.format'),
            },
            {
                id: 'matches',
                tabId: 'matches',
                label: t('tournamentSetup.steps.matches'),
                shortLabel: t('tournamentSetup.stepsShort.matches'),
            },
            ...(progress.hasKnockoutFormat
                ? [
                      {
                          id: 'bracket',
                          tabId: 'bracket',
                          label: t('tournamentSetup.steps.bracket'),
                          shortLabel: t('tournamentSetup.stepsShort.bracket'),
                      },
                  ]
                : []),
            {
                id: 'rosters',
                tabId: 'rosters',
                label: t('tournamentSetup.steps.rosters'),
                shortLabel: t('tournamentSetup.stepsShort.rosters'),
            },
        ];

        const activeTabIndex = stepList.findIndex((step) => step.tabId === activeTab);
        const resolvedCurrentIndex =
            activeTabIndex !== -1
                ? activeTabIndex
                : progress.allDone
                  ? stepList.length
                  : progress.firstIncomplete;

        return {
            steps: stepList,
            completed: progress.completed,
            currentIndex: resolvedCurrentIndex,
            allDone: progress.allDone,
            readinessErrorCount: progress.readinessErrorCount,
            isSetupComplete: progress.isSetupComplete,
        };
    }, [tournament, stats, bracket, teams, readiness, activeTab, t]);

    // Hold rendering until initial setup + readiness data resolves so completed tournaments don't flash expanded
    if (!setupLoaded) {
        return null;
    }

    const handleStepClick = (index: number) => {
        const target = steps[index];
        if (target) {
            onSelectTab(target.tabId);
        }
    };

    const handleSetupCheckClick = () => {
        if (onOpenSetupCheck) {
            onOpenSetupCheck();
        } else {
            onSelectTab('overview');
        }
    };

    if (isSetupComplete) {
        return (
            <GlassCard className={clsx('px-4 py-3', className)}>
                <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2.5 text-sm font-medium text-content-primary">
                        <CheckCircle
                            className="w-5 h-5 text-navy dark:text-navy-tint shrink-0"
                            weight="fill"
                            aria-hidden="true"
                        />
                        <span>{t('tournamentSetup.complete')}</span>
                    </div>
                    <button
                        type="button"
                        onClick={() => setShowStepsWhenComplete((prev) => !prev)}
                        aria-expanded={showStepsWhenComplete}
                        className="text-xs font-semibold text-navy dark:text-navy-tint hover:underline px-2 py-1 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
                    >
                        {showStepsWhenComplete
                            ? t('tournamentSetup.hideSteps')
                            : t('tournamentSetup.showSteps')}
                    </button>
                </div>
                {showStepsWhenComplete && (
                    <div className="mt-3 pt-3 border-t border-line-subtle">
                        <Stepper
                            steps={steps}
                            currentIndex={currentIndex}
                            completed={completed}
                            orientation="auto"
                            clickableSteps="all"
                            onStepClick={handleStepClick}
                            ariaLabel={t('tournamentSetup.ariaLabel')}
                        />
                    </div>
                )}
            </GlassCard>
        );
    }

    const hasReadinessErrorsAfterSteps = allDone && readinessErrorCount > 0;
    const progressText = t('tournamentSetup.progress', {
        completed: completed.size,
        total: steps.length,
    });
    const errorsText = t('tournamentSetup.stepsDoneWithErrors', {
        count: readinessErrorCount,
    });

    const statusBadge = hasReadinessErrorsAfterSteps ? (
        <button
            type="button"
            onClick={handleSetupCheckClick}
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-crimson dark:text-crimson-tint hover:underline leading-none focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint rounded"
        >
            <WarningCircle
                className="w-3.5 h-3.5 shrink-0"
                weight="fill"
                aria-hidden="true"
            />
            <span className="truncate">{errorsText}</span>
        </button>
    ) : (
        <span className="text-xs font-medium text-content-secondary tabular-nums leading-none">
            {progressText}
        </span>
    );

    if (compact) {
        return (
            <div className={clsx('w-full', className)}>
                <div className="lg:hidden flex items-center justify-center mb-0.5 min-w-0">
                    {statusBadge}
                </div>
                <div className="lg:flex lg:items-center lg:gap-4">
                    <Stepper
                        steps={steps}
                        currentIndex={currentIndex}
                        completed={completed}
                        orientation="auto"
                        compact
                        clickableSteps="all"
                        onStepClick={handleStepClick}
                        ariaLabel={t('tournamentSetup.ariaLabel')}
                        className="lg:flex-1 lg:min-w-0"
                    />
                    <div className="hidden lg:flex items-center shrink-0">
                        {statusBadge}
                    </div>
                </div>
            </div>
        );
    }

    return (
        <div className={clsx('w-full', className)}>
            <div className="flex flex-wrap items-center justify-between gap-2 mb-3">
                <h3 className="text-h3 text-content-primary">
                    {t('tournamentSetup.title')}
                </h3>
                {statusBadge}
            </div>
            <Stepper
                steps={steps}
                currentIndex={currentIndex}
                completed={completed}
                orientation="auto"
                clickableSteps="all"
                onStepClick={handleStepClick}
                ariaLabel={t('tournamentSetup.ariaLabel')}
            />
        </div>
    );
}
