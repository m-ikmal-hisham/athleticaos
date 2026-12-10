import { WarningCircle } from '@phosphor-icons/react';
import { Card } from '@/components/Card';
import { Button } from '@/components/Button';
import { AudienceDimension, BreakdownRow } from '@/api/audience.api';

interface AudienceBreakdownCardProps {
    dimension: AudienceDimension;
    title: string;
    rows: BreakdownRow[];
    totalViews: number;
    isLoading: boolean;
    isError: boolean;
    onRetry: () => void;
    t: (key: string, opts?: Record<string, unknown>) => string;
}

const numberFormatter = new Intl.NumberFormat('en-MY');

const regionDisplayNames =
    typeof Intl !== 'undefined' && typeof Intl.DisplayNames === 'function'
        ? new Intl.DisplayNames(['en'], { type: 'region' })
        : null;

function formatDimensionValue(
    dimension: AudienceDimension,
    raw: string | null,
    t: (key: string, opts?: Record<string, unknown>) => string
): string {
    if (!raw) {
        return dimension === 'referrer_host'
            ? t('audience.breakdowns.direct')
            : t('audience.breakdowns.unknown');
    }

    switch (dimension) {
        case 'page_type':
            return t(`audience.breakdowns.pageTypes.${raw}`, { defaultValue: raw });
        case 'device':
            return t(`audience.breakdowns.devices.${raw}`, { defaultValue: raw });
        case 'lang':
            return t(`audience.breakdowns.langs.${raw}`, { defaultValue: raw });
        case 'country': {
            try {
                const name = regionDisplayNames?.of(raw.toUpperCase());
                return name && name !== raw.toUpperCase() ? `${name} (${raw.toUpperCase()})` : raw.toUpperCase();
            } catch {
                return raw.toUpperCase();
            }
        }
        case 'referrer_host':
            return raw;
    }
}

export function AudienceBreakdownCard({
    dimension,
    title,
    rows,
    totalViews,
    isLoading,
    isError,
    onRetry,
    t,
}: AudienceBreakdownCardProps) {
    const denominator = totalViews > 0 ? totalViews : rows.reduce((sum, r) => sum + r.views, 0);

    return (
        <Card className="p-4 md:p-5 flex flex-col gap-4">
            <h3 className="text-base font-semibold text-content-primary">{title}</h3>

            {isLoading ? (
                <div className="space-y-3 animate-pulse">
                    {Array.from({ length: 4 }).map((_, idx) => (
                        <div key={idx} className="space-y-1.5">
                            <div className="flex justify-between gap-2">
                                <div className="h-3.5 w-28 rounded bg-surface-sunken" />
                                <div className="h-3.5 w-16 rounded bg-surface-sunken" />
                            </div>
                            <div className="h-2 w-full rounded-full bg-surface-sunken" />
                        </div>
                    ))}
                </div>
            ) : isError ? (
                <div className="py-4 flex flex-col items-center justify-center text-center gap-3">
                    <WarningCircle className="w-6 h-6 text-accent-text" aria-hidden="true" />
                    <p className="text-sm text-content-secondary">
                        {t('audience.error.description')}
                    </p>
                    <Button variant="secondary" size="sm" onClick={onRetry}>
                        {t('audience.error.retry')}
                    </Button>
                </div>
            ) : rows.length === 0 ? (
                <p className="py-4 text-sm text-content-secondary text-center">
                    {t('audience.breakdowns.empty')}
                </p>
            ) : (
                <ul className="space-y-3 max-h-[340px] overflow-y-auto custom-scrollbar pr-1">
                    {rows.map((row, idx) => {
                        const pct = denominator > 0 ? (row.views / denominator) * 100 : 0;
                        const label = formatDimensionValue(dimension, row.value, t);
                        return (
                            <li key={`${row.value ?? 'null'}-${idx}`} className="space-y-1">
                                <div className="flex items-baseline justify-between gap-2 text-xs">
                                    <span className="font-medium text-content-primary truncate">
                                        {label}
                                    </span>
                                    <span className="shrink-0 text-content-secondary tabular-nums">
                                        <span className="font-semibold text-content-primary">
                                            {numberFormatter.format(row.views)}
                                        </span>
                                        {' · '}
                                        {pct.toFixed(1)}%
                                    </span>
                                </div>
                                <div
                                    className="h-2 w-full rounded-full bg-surface-sunken overflow-hidden"
                                    aria-hidden="true"
                                >
                                    <div
                                        className="h-full rounded-full bg-brand"
                                        style={{ width: `${Math.max(pct, row.views > 0 ? 2 : 0)}%` }}
                                    />
                                </div>
                            </li>
                        );
                    })}
                </ul>
            )}
        </Card>
    );
}
