import { useEffect, useId, useRef, useState } from 'react';
import {
    DeviceMobile,
    Eye,
    Info,
    Translate,
    Users,
} from '@phosphor-icons/react';
import { Card } from '@/components/Card';
import { AudienceSummaryResponse } from '@/api/audience.api';

interface AudienceKpiGridProps {
    summary: AudienceSummaryResponse | undefined;
    isLoading: boolean;
    t: (key: string, opts?: Record<string, unknown>) => string;
}

const numberFormatter = new Intl.NumberFormat('en-MY');

function formatNumber(value: number): string {
    return numberFormatter.format(value);
}

function formatPct(pct: number, totalViews: number): string {
    if (totalViews <= 0) return '—';
    return `${pct.toFixed(1)}%`;
}

export function AudienceKpiGrid({ summary, isLoading, t }: AudienceKpiGridProps) {
    const [tipOpen, setTipOpen] = useState(false);
    const tipId = useId();
    const tipContainerRef = useRef<HTMLDivElement>(null);

    useEffect(() => {
        if (!tipOpen) return;
        const handleOutside = (event: MouseEvent) => {
            if (
                tipContainerRef.current &&
                !tipContainerRef.current.contains(event.target as Node)
            ) {
                setTipOpen(false);
            }
        };
        const handleKey = (event: KeyboardEvent) => {
            if (event.key === 'Escape') {
                setTipOpen(false);
            }
        };
        document.addEventListener('mousedown', handleOutside);
        document.addEventListener('keydown', handleKey);
        return () => {
            document.removeEventListener('mousedown', handleOutside);
            document.removeEventListener('keydown', handleKey);
        };
    }, [tipOpen]);

    if (isLoading) {
        return (
            <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
                {Array.from({ length: 4 }).map((_, idx) => (
                    <Card key={idx} className="p-4 md:p-5">
                        <div className="animate-pulse space-y-3">
                            <div className="h-4 w-24 rounded bg-surface-sunken" />
                            <div className="h-8 w-28 rounded bg-surface-sunken" />
                        </div>
                    </Card>
                ))}
            </div>
        );
    }

    const totalViews = summary?.totalViews ?? 0;
    const totalVisitors = summary?.totalVisitors ?? 0;
    const isVisitorDays = summary?.visitorMetric === 'visitor_days';

    return (
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            {/* Views */}
            <Card className="p-4 md:p-5 flex flex-col justify-between gap-2">
                <div className="flex items-center justify-between gap-2 text-content-secondary">
                    <span className="text-xs font-semibold uppercase tracking-wider">
                        {t('audience.kpi.views')}
                    </span>
                    <Eye className="w-5 h-5 shrink-0 text-brand-text" aria-hidden="true" />
                </div>
                <p className="text-2xl md:text-3xl font-bold text-content-primary tabular-nums">
                    {formatNumber(totalViews)}
                </p>
            </Card>

            {/* Visitors / Visitor-days */}
            <Card className="p-4 md:p-5 flex flex-col justify-between gap-2 relative">
                <div className="flex items-center justify-between gap-2 text-content-secondary">
                    <div className="flex items-center gap-1 min-w-0" ref={tipContainerRef}>
                        <span className="text-xs font-semibold uppercase tracking-wider truncate">
                            {isVisitorDays
                                ? t('audience.kpi.visitorDays')
                                : t('audience.kpi.visitors')}
                        </span>
                        {isVisitorDays && (
                            <div className="relative inline-flex items-center">
                                <button
                                    type="button"
                                    aria-label={t('audience.kpi.visitorDays')}
                                    aria-expanded={tipOpen}
                                    aria-describedby={tipOpen ? tipId : undefined}
                                    onClick={() => setTipOpen((prev) => !prev)}
                                    onMouseEnter={() => setTipOpen(true)}
                                    onMouseLeave={() => setTipOpen(false)}
                                    className="inline-flex items-center justify-center w-6 h-6 rounded-full text-content-tertiary hover:text-content-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
                                >
                                    <Info className="w-4 h-4" aria-hidden="true" />
                                </button>
                                {tipOpen && (
                                    <div
                                        id={tipId}
                                        role="tooltip"
                                        className="absolute left-0 top-full mt-2 z-40 w-64 max-w-[calc(100vw-2rem)] rounded-[10px] bg-surface-card border border-line-strong p-3 text-xs leading-relaxed text-content-primary shadow-md"
                                    >
                                        {t('audience.kpi.visitorDaysTooltip')}
                                    </div>
                                )}
                            </div>
                        )}
                    </div>
                    <Users className="w-5 h-5 shrink-0 text-brand-text" aria-hidden="true" />
                </div>
                <p className="text-2xl md:text-3xl font-bold text-content-primary tabular-nums">
                    {formatNumber(totalVisitors)}
                </p>
            </Card>

            {/* Phone share */}
            <Card className="p-4 md:p-5 flex flex-col justify-between gap-2">
                <div className="flex items-center justify-between gap-2 text-content-secondary">
                    <span className="text-xs font-semibold uppercase tracking-wider">
                        {t('audience.kpi.phoneShare')}
                    </span>
                    <DeviceMobile className="w-5 h-5 shrink-0 text-brand-text" aria-hidden="true" />
                </div>
                <p className="text-2xl md:text-3xl font-bold text-content-primary tabular-nums">
                    {formatPct(summary?.phoneSharePct ?? 0, totalViews)}
                </p>
            </Card>

            {/* Bahasa Melayu share */}
            <Card className="p-4 md:p-5 flex flex-col justify-between gap-2">
                <div className="flex items-center justify-between gap-2 text-content-secondary">
                    <span className="text-xs font-semibold uppercase tracking-wider">
                        {t('audience.kpi.msShare')}
                    </span>
                    <Translate className="w-5 h-5 shrink-0 text-brand-text" aria-hidden="true" />
                </div>
                <p className="text-2xl md:text-3xl font-bold text-content-primary tabular-nums">
                    {formatPct(summary?.msSharePct ?? 0, totalViews)}
                </p>
            </Card>
        </div>
    );
}
