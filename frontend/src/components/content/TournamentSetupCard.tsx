import { useMemo } from 'react';
import { useTranslation } from 'react-i18next';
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

interface TournamentSetupCardProps {
    tournament: Tournament;
    stats: {
        totalTeams?: number;
        totalMatches?: number;
        totalPlayers?: number;
    } | null;
    bracket: BracketViewResponse | null;
    teams: Team[] | null;
    readiness: TournamentReadinessResponse | null;
    setupLoaded: boolean;
    onSelectTab: (tabId: string) => void;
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

export function TournamentSetupCard({
    tournament,
    stats,
    bracket,
    teams,
    readiness,
    setupLoaded,
    onSelectTab,
    className = '',
}: TournamentSetupCardProps) {
    const { t } = useTranslation('admin');

    const { steps, completed, currentIndex, allDone } = useMemo(() => {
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

        const stepList: SetupStep[] = [
            { id: 'teams', tabId: 'teams', label: t('tournamentSetup.steps.teams') },
            { id: 'format', tabId: 'format', label: t('tournamentSetup.steps.format') },
            { id: 'matches', tabId: 'matches', label: t('tournamentSetup.steps.matches') },
            ...(hasKnockoutFormat
                ? [{ id: 'bracket', tabId: 'bracket', label: t('tournamentSetup.steps.bracket') }]
                : []),
            { id: 'rosters', tabId: 'rosters', label: t('tournamentSetup.steps.rosters') },
        ];

        const doneSet = new Set<string>();
        if (teamsDone) doneSet.add('teams');
        if (formatDone) doneSet.add('format');
        if (matchesDone) doneSet.add('matches');
        if (hasKnockoutFormat && bracketDone) doneSet.add('bracket');
        if (rostersDone) doneSet.add('rosters');

        const firstIncomplete = stepList.findIndex((step) => !doneSet.has(step.id));
        const isAllDone = firstIncomplete === -1;

        return {
            steps: stepList,
            completed: doneSet,
            currentIndex: isAllDone ? stepList.length : firstIncomplete,
            allDone: isAllDone,
        };
    }, [
        tournament.categories,
        tournament.competitionType,
        tournament.rugbyFormat,
        stats?.totalTeams,
        stats?.totalMatches,
        bracket,
        teams,
        readiness,
        t,
    ]);

    const readinessErrorCount = useMemo(
        () => readiness?.issues.filter((issue) => issue.severity === 'ERROR').length ?? 0,
        [readiness]
    );

    // Hold rendering until initial overview setup data resolves so completed tournaments don't flash expanded
    if (!setupLoaded) {
        return null;
    }

    if (allDone) {
        if (readinessErrorCount > 0) {
            return (
                <GlassCard className={`px-4 py-3 ${className}`}>
                    <div className="flex items-center gap-2.5 text-sm font-medium text-content-primary">
                        <WarningCircle
                            className="w-5 h-5 text-crimson dark:text-crimson-tint shrink-0"
                            weight="fill"
                            aria-hidden="true"
                        />
                        <span>
                            {t('tournamentSetup.stepsDoneWithErrors', {
                                count: readinessErrorCount,
                            })}
                        </span>
                    </div>
                </GlassCard>
            );
        }

        return (
            <GlassCard className={`px-4 py-3 ${className}`}>
                <div className="flex items-center gap-2.5 text-sm font-medium text-content-primary">
                    <CheckCircle
                        className="w-5 h-5 text-navy dark:text-navy-tint shrink-0"
                        weight="fill"
                        aria-hidden="true"
                    />
                    <span>{t('tournamentSetup.complete')}</span>
                </div>
            </GlassCard>
        );
    }

    return (
        <GlassCard className={`p-4 md:p-5 ${className}`}>
            <div className="flex flex-wrap items-center justify-between gap-2 mb-4">
                <h3 className="text-sm md:text-base font-semibold text-content-primary">
                    {t('tournamentSetup.title')}
                </h3>
                <span className="text-xs font-medium text-content-secondary tabular-nums">
                    {t('tournamentSetup.progress', {
                        completed: completed.size,
                        total: steps.length,
                    })}
                </span>
            </div>
            <Stepper
                steps={steps}
                currentIndex={currentIndex}
                completed={completed}
                orientation="auto"
                clickableSteps="all"
                onStepClick={(index) => {
                    const target = steps[index];
                    if (target) {
                        onSelectTab(target.tabId);
                    }
                }}
                ariaLabel={t('tournamentSetup.ariaLabel')}
            />
        </GlassCard>
    );
}
