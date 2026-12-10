import { useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
    ChartBar,
    DownloadSimple,
    Info,
    WarningCircle,
    X,
} from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { PageHeader } from '@/components/PageHeader';
import { Card } from '@/components/Card';
import { Button } from '@/components/Button';
import { Input } from '@/components/Input';
import { Select } from '@/components/Select';
import { showToast } from '@/lib/customToast';
import {
    AudienceEntityFilter,
    downloadAudienceCsv,
} from '@/api/audience.api';
import {
    AUDIENCE_BREAKDOWN_DIMENSIONS,
    AUDIENCE_TOP_ENTITY_TYPES,
    useAudienceBreakdowns,
    useAudienceHourly,
    useAudienceSummary,
    useAudienceTopLists,
    useAudienceTournaments,
} from '@/hooks/useAudienceData';
import { AudienceKpiGrid } from '@/components/admin/audience/AudienceKpiGrid';
import { AudienceTrafficChart } from '@/components/admin/audience/AudienceTrafficChart';
import { AudienceTopListCard } from '@/components/admin/audience/AudienceTopListCard';
import { AudienceBreakdownCard } from '@/components/admin/audience/AudienceBreakdownCard';
import { formatIsoDate, parseCalendarDate, todayInMalaysia } from '@/utils/malaysiaDate';
import { formatDisplayDate } from '@/utils/formatters';

type RangePreset = 'today' | 'yesterday' | 'last7' | 'last30' | 'last90' | 'custom';

const MAX_RANGE_DAYS = 366;
const RAW_RETENTION_DAYS = 90;

function shiftDays(base: Date, deltaDays: number): Date {
    return new Date(base.getFullYear(), base.getMonth(), base.getDate() + deltaDays);
}

function diffDaysInclusive(fromIso: string, toIso: string): number {
    const a = parseCalendarDate(fromIso);
    const b = parseCalendarDate(toIso);
    if (!a || !b) return 0;
    const msPerDay = 24 * 60 * 60 * 1000;
    return Math.round((b.getTime() - a.getTime()) / msPerDay) + 1;
}

const PRESET_LIST: readonly { id: RangePreset; labelKey: string }[] = [
    { id: 'today', labelKey: 'audience.presets.today' },
    { id: 'yesterday', labelKey: 'audience.presets.yesterday' },
    { id: 'last7', labelKey: 'audience.presets.last7' },
    { id: 'last30', labelKey: 'audience.presets.last30' },
    { id: 'last90', labelKey: 'audience.presets.last90' },
    { id: 'custom', labelKey: 'audience.presets.custom' },
];

export default function AudienceDashboard() {
    const { i18n } = useTranslation();
    const t = useMemo(() => i18n.getFixedT('en', 'admin'), [i18n]);

    const todayDate = useMemo(() => todayInMalaysia(), []);
    const todayIso = useMemo(() => formatIsoDate(todayDate), [todayDate]);
    const rawWindowStartIso = useMemo(
        () => formatIsoDate(shiftDays(todayDate, -(RAW_RETENTION_DAYS - 1))),
        [todayDate]
    );

    const [preset, setPreset] = useState<RangePreset>('last7');
    const [customFrom, setCustomFrom] = useState<string>(() =>
        formatIsoDate(shiftDays(todayDate, -6))
    );
    const [customTo, setCustomTo] = useState<string>(() => todayIso);
    const [selectedTournamentId, setSelectedTournamentId] = useState<string>('');
    const [isExporting, setIsExporting] = useState(false);

    const { from, to } = useMemo(() => {
        switch (preset) {
            case 'today':
                return { from: todayIso, to: todayIso };
            case 'yesterday': {
                const y = formatIsoDate(shiftDays(todayDate, -1));
                return { from: y, to: y };
            }
            case 'last7':
                return { from: formatIsoDate(shiftDays(todayDate, -6)), to: todayIso };
            case 'last30':
                return { from: formatIsoDate(shiftDays(todayDate, -29)), to: todayIso };
            case 'last90':
                return { from: formatIsoDate(shiftDays(todayDate, -89)), to: todayIso };
            case 'custom':
                return { from: customFrom, to: customTo };
        }
    }, [preset, todayDate, todayIso, customFrom, customTo]);

    const rangeError = useMemo(() => {
        if (!from || !to) return t('audience.customRange.invalidOrder');
        if (from > to) return t('audience.customRange.invalidOrder');
        if (to > todayIso) return t('audience.customRange.futureDate');
        if (diffDaysInclusive(from, to) > MAX_RANGE_DAYS) {
            return t('audience.customRange.tooLong');
        }
        return null;
    }, [from, to, todayIso, t]);

    const isRangeValid = rangeError === null;
    const isSingleDay = isRangeValid && from === to;
    const includesToday = isRangeValid && to === todayIso;
    const canLoadHourly = isSingleDay && from >= rawWindowStartIso;

    const { data: tournaments = [] } = useAudienceTournaments();

    const selectedTournament = useMemo(
        () => tournaments.find((item) => item.id === selectedTournamentId) ?? null,
        [tournaments, selectedTournamentId]
    );

    const entityFilter: AudienceEntityFilter | null = useMemo(() => {
        if (!selectedTournamentId) return null;
        return {
            entityType: 'tournament',
            entityId: selectedTournamentId,
            ...(selectedTournament?.slug ? { entityRef: selectedTournament.slug } : {}),
        };
    }, [selectedTournamentId, selectedTournament]);

    const tournamentOptions = useMemo(() => {
        const statusOrder: Record<string, number> = {
            ONGOING: 0,
            LIVE: 0,
            UPCOMING: 1,
            PUBLISHED: 1,
            COMPLETED: 2,
            DRAFT: 3,
        };
        const sorted = [...tournaments].sort((a, b) => {
            const sa = statusOrder[a.status || 'COMPLETED'] ?? 2;
            const sb = statusOrder[b.status || 'COMPLETED'] ?? 2;
            if (sa !== sb) return sa - sb;
            return a.name.localeCompare(b.name);
        });
        return [
            { value: '', label: t('audience.tournamentFilter.all') },
            ...sorted.map((item) => ({
                value: item.id,
                label: item.name,
            })),
        ];
    }, [tournaments, t]);

    const summaryQuery = useAudienceSummary(from, to, entityFilter, includesToday, isRangeValid);
    const hourlyQuery = useAudienceHourly(from, entityFilter, includesToday, canLoadHourly);
    const breakdowns = useAudienceBreakdowns(from, to, entityFilter, includesToday, isRangeValid);
    const topLists = useAudienceTopLists(from, to, includesToday, isRangeValid && !entityFilter);

    const handleSelectPreset = (nextPreset: RangePreset) => {
        if (nextPreset === 'custom' && preset !== 'custom') {
            setCustomFrom(from);
            setCustomTo(to);
        }
        setPreset(nextPreset);
    };

    const handleExportCsv = async () => {
        if (!isRangeValid || isExporting) return;
        setIsExporting(true);
        try {
            await downloadAudienceCsv({ from, to, filter: entityFilter });
        } catch {
            showToast.error(t('audience.exportError'));
        } finally {
            setIsExporting(false);
        }
    };

    const summary = summaryQuery.data;
    const visitorMetric = summary?.visitorMetric ?? (isSingleDay ? 'visitors' : 'visitor_days');
    const isEmpty =
        isRangeValid &&
        !summaryQuery.isLoading &&
        !summaryQuery.isError &&
        summary !== undefined &&
        summary.totalViews === 0;

    return (
        <div className="space-y-6">
            <PageHeader
                title={t('audience.title')}
                description={t('audience.subtitle')}
                className="mb-4"
                action={
                    <div className="flex flex-wrap items-center gap-3">
                        {includesToday && (
                            <div className="flex items-center gap-2">
                                <span className="inline-flex items-center gap-1.5 rounded-[6px] bg-crimson px-2.5 py-1 text-xs font-semibold uppercase tracking-wider text-white">
                                    <span
                                        className="w-2 h-2 rounded-full bg-white motion-safe:animate-pulse"
                                        aria-hidden="true"
                                    />
                                    {t('audience.live')}
                                </span>
                                <span className="text-xs text-content-tertiary hidden sm:inline">
                                    {t('audience.liveHint')}
                                </span>
                            </div>
                        )}
                        <Button
                            variant="secondary"
                            size="md"
                            onClick={handleExportCsv}
                            isLoading={isExporting}
                            disabled={!isRangeValid}
                        >
                            <DownloadSimple className="w-4 h-4" aria-hidden="true" />
                            {isExporting ? t('audience.exporting') : t('audience.exportCsv')}
                        </Button>
                    </div>
                }
            />

            {/* Controls bar */}
            <Card className="p-4 md:p-5 space-y-4">
                <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-4">
                    {/* Range preset pills */}
                    <div
                        className="flex flex-wrap items-center gap-2"
                        role="group"
                        aria-label="Date range"
                    >
                        {PRESET_LIST.map((item) => {
                            const active = preset === item.id;
                            return (
                                <button
                                    key={item.id}
                                    type="button"
                                    onClick={() => handleSelectPreset(item.id)}
                                    aria-pressed={active}
                                    className={clsx(
                                        'min-h-[44px] px-3.5 rounded-[10px] text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                                        active
                                            ? 'bg-brand text-white'
                                            : 'bg-surface-sunken text-content-primary hover:bg-black/10 dark:hover:bg-white/12'
                                    )}
                                >
                                    {t(item.labelKey)}
                                </button>
                            );
                        })}
                    </div>

                    {/* Tournament filter */}
                    <div className="flex items-center gap-2 w-full lg:w-80">
                        <div className="flex-1 min-w-0">
                            <Select
                                aria-label={t('audience.tournamentFilter.label')}
                                value={selectedTournamentId}
                                onChange={(val) => setSelectedTournamentId(String(val))}
                                options={tournamentOptions}
                                searchable={true}
                                placeholder={t('audience.tournamentFilter.all')}
                            />
                        </div>
                        {selectedTournamentId && (
                            <Button
                                variant="ghost"
                                size="md"
                                onClick={() => setSelectedTournamentId('')}
                                aria-label={t('audience.tournamentFilter.clear')}
                                className="px-2.5 shrink-0"
                            >
                                <X className="w-4 h-4" aria-hidden="true" />
                            </Button>
                        )}
                    </div>
                </div>

                {/* Custom date inputs */}
                {preset === 'custom' && (
                    <div className="pt-3 border-t border-line-subtle space-y-2">
                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 max-w-lg">
                            <Input
                                type="date"
                                label={t('audience.customRange.from')}
                                value={customFrom}
                                max={todayIso}
                                onChange={(e) => setCustomFrom(e.target.value)}
                            />
                            <Input
                                type="date"
                                label={t('audience.customRange.to')}
                                value={customTo}
                                max={todayIso}
                                onChange={(e) => setCustomTo(e.target.value)}
                            />
                        </div>
                        {rangeError && (
                            <p className="text-xs font-medium text-accent-text">{rangeError}</p>
                        )}
                    </div>
                )}

                {/* Freshness & approximate notices */}
                <div className="pt-2 border-t border-line-subtle flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2 text-xs text-content-secondary">
                    <p>{t('audience.freshnessNote')}</p>
                    {summary?.visitorsApproximate && summary.approximateBefore && (
                        <p className="inline-flex items-center gap-1.5 text-content-primary font-medium">
                            <Info className="w-4 h-4 shrink-0 text-brand-text" aria-hidden="true" />
                            {t('audience.approximateNote', {
                                date: formatDisplayDate(summary.approximateBefore, 'en'),
                            })}
                        </p>
                    )}
                </div>
            </Card>

            {/* Error state */}
            {isRangeValid && summaryQuery.isError ? (
                <Card className="p-8 flex flex-col items-center justify-center text-center gap-3">
                    <WarningCircle className="w-8 h-8 text-accent-text" aria-hidden="true" />
                    <h2 className="text-base font-semibold text-content-primary">
                        {t('audience.error.title')}
                    </h2>
                    <p className="text-sm text-content-secondary max-w-md">
                        {t('audience.error.description')}
                    </p>
                    <Button
                        variant="secondary"
                        size="md"
                        onClick={() => {
                            void summaryQuery.refetch();
                            if (canLoadHourly) {
                                void hourlyQuery.refetch();
                            }
                        }}
                    >
                        {t('audience.error.retry')}
                    </Button>
                </Card>
            ) : isEmpty ? (
                /* Empty state */
                <Card className="p-10 flex flex-col items-center justify-center text-center gap-3">
                    <div className="w-12 h-12 rounded-full bg-surface-sunken flex items-center justify-center">
                        <ChartBar className="w-6 h-6 text-content-secondary" aria-hidden="true" />
                    </div>
                    <h2 className="text-base font-semibold text-content-primary">
                        {t('audience.empty.title')}
                    </h2>
                    <p className="text-sm text-content-secondary max-w-md">
                        {t('audience.empty.description')}
                    </p>
                </Card>
            ) : (
                <>
                    {/* KPI tiles */}
                    <AudienceKpiGrid
                        summary={summary}
                        isLoading={summaryQuery.isLoading}
                        t={t}
                    />

                    {/* Main traffic chart (daily or hourly) */}
                    <AudienceTrafficChart
                        isSingleDay={isSingleDay}
                        canLoadHourly={canLoadHourly}
                        series={summary?.series ?? []}
                        hourly={hourlyQuery.data}
                        visitorMetric={visitorMetric}
                        isLoading={
                            summaryQuery.isLoading || (canLoadHourly && hourlyQuery.isLoading)
                        }
                        t={t}
                    />

                    {/* Top lists */}
                    <section className="space-y-4">
                        <h2 className="text-lg font-semibold text-content-primary">
                            {t('audience.top.sectionTitle')}
                        </h2>
                        {entityFilter ? (
                            <Card className="p-4 md:p-5 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                                <p className="text-sm text-content-secondary">
                                    {t('audience.tournamentFilter.topHiddenNote')}
                                </p>
                                <Button
                                    variant="secondary"
                                    size="sm"
                                    onClick={() => setSelectedTournamentId('')}
                                    className="self-start sm:self-auto"
                                >
                                    {t('audience.tournamentFilter.clear')}
                                </Button>
                            </Card>
                        ) : (
                            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                                {AUDIENCE_TOP_ENTITY_TYPES.map((entityType) => {
                                    const typed = entityType as Exclude<typeof entityType, 'match'>;
                                    const state = topLists[typed];
                                    return (
                                        <AudienceTopListCard
                                            key={typed}
                                            entityType={typed}
                                            title={t(`audience.top.${typed}`)}
                                            rows={state.data?.rows ?? []}
                                            visitorMetric={
                                                state.data?.visitorMetric ?? visitorMetric
                                            }
                                            isLoading={state.isLoading}
                                            isError={state.isError}
                                            onRetry={state.refetch}
                                            t={t}
                                        />
                                    );
                                })}
                            </div>
                        )}
                    </section>

                    {/* Breakdowns */}
                    <section className="space-y-4">
                        <h2 className="text-lg font-semibold text-content-primary">
                            {t('audience.breakdowns.sectionTitle')}
                        </h2>
                        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-6">
                            {AUDIENCE_BREAKDOWN_DIMENSIONS.map((dimension) => {
                                const state = breakdowns[dimension];
                                return (
                                    <AudienceBreakdownCard
                                        key={dimension}
                                        dimension={dimension}
                                        title={t(`audience.breakdowns.${dimension}`)}
                                        rows={state.data?.rows ?? []}
                                        totalViews={
                                            state.data?.totalViews ?? summary?.totalViews ?? 0
                                        }
                                        isLoading={state.isLoading}
                                        isError={state.isError}
                                        onRetry={state.refetch}
                                        t={t}
                                    />
                                );
                            })}
                        </div>
                    </section>
                </>
            )}
        </div>
    );
}
