import { Link } from 'react-router-dom';
import { ArrowSquareOut, WarningCircle } from '@phosphor-icons/react';
import { Card } from '@/components/Card';
import { Button } from '@/components/Button';
import { AudienceEntityType, TopEntityRow, VisitorMetric } from '@/api/audience.api';

interface AudienceTopListCardProps {
    entityType: Exclude<AudienceEntityType, 'match'>;
    title: string;
    rows: TopEntityRow[];
    visitorMetric: VisitorMetric;
    isLoading: boolean;
    isError: boolean;
    onRetry: () => void;
    t: (key: string, opts?: Record<string, unknown>) => string;
}

const numberFormatter = new Intl.NumberFormat('en-MY');

function getPublicEntityPath(
    entityType: Exclude<AudienceEntityType, 'match'>,
    entityRef: string
): string {
    const encoded = encodeURIComponent(entityRef);
    switch (entityType) {
        case 'tournament':
            return `/tournaments/${encoded}`;
        case 'team':
            return `/teams/${encoded}`;
        case 'player':
            return `/players/${encoded}`;
        case 'organisation':
            return `/organisations/${encoded}`;
    }
}

export function AudienceTopListCard({
    entityType,
    title,
    rows,
    visitorMetric,
    isLoading,
    isError,
    onRetry,
    t,
}: AudienceTopListCardProps) {
    const visitorsHeader =
        visitorMetric === 'visitors'
            ? t('audience.top.visitors')
            : t('audience.top.visitorDays');

    return (
        <Card className="p-0 overflow-hidden flex flex-col">
            <div className="px-4 py-3.5 md:px-6 md:py-4 border-b border-line-subtle flex items-center justify-between gap-2">
                <h3 className="text-base font-semibold text-content-primary">{title}</h3>
                {!isLoading && !isError && rows.length > 0 && (
                    <span className="text-xs font-medium text-content-tertiary tabular-nums">
                        {rows.length}
                    </span>
                )}
            </div>

            {isLoading ? (
                <div className="p-4 md:p-6 space-y-3 animate-pulse">
                    {Array.from({ length: 5 }).map((_, idx) => (
                        <div key={idx} className="flex items-center justify-between gap-4">
                            <div className="h-4 flex-1 rounded bg-surface-sunken" />
                            <div className="h-4 w-12 rounded bg-surface-sunken" />
                            <div className="h-4 w-12 rounded bg-surface-sunken" />
                        </div>
                    ))}
                </div>
            ) : isError ? (
                <div className="p-6 flex flex-col items-center justify-center text-center gap-3">
                    <WarningCircle className="w-6 h-6 text-accent-text" aria-hidden="true" />
                    <p className="text-sm text-content-secondary">
                        {t('audience.error.description')}
                    </p>
                    <Button variant="secondary" size="sm" onClick={onRetry}>
                        {t('audience.error.retry')}
                    </Button>
                </div>
            ) : rows.length === 0 ? (
                <div className="p-6 text-center text-sm text-content-secondary">
                    {t('audience.top.empty')}
                </div>
            ) : (
                <div className="w-full overflow-x-auto max-h-[420px] overflow-y-auto custom-scrollbar">
                    <table className="w-full text-sm border-collapse">
                        <thead className="sticky top-0 z-10 bg-surface-sunken border-b border-line-subtle">
                            <tr>
                                <th className="py-2.5 pl-4 pr-2 md:pl-6 text-left text-xs font-semibold text-content-secondary w-10">
                                    {t('audience.top.rank')}
                                </th>
                                <th className="py-2.5 px-2 text-left text-xs font-semibold text-content-secondary">
                                    {t('audience.top.name')}
                                </th>
                                <th className="py-2.5 px-2 text-right text-xs font-semibold text-content-secondary whitespace-nowrap">
                                    {t('audience.top.views')}
                                </th>
                                <th className="py-2.5 pl-2 pr-4 md:pr-6 text-right text-xs font-semibold text-content-secondary whitespace-nowrap">
                                    {visitorsHeader}
                                </th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-line-subtle">
                            {rows.map((row, idx) => (
                                <tr
                                    key={`${row.entityId ?? row.entityRef}-${idx}`}
                                    className="hover:bg-surface-sunken transition-colors"
                                >
                                    <td className="py-2.5 pl-4 pr-2 md:pl-6 text-xs text-content-tertiary tabular-nums">
                                        {idx + 1}
                                    </td>
                                    <td className="py-2.5 px-2 max-w-[220px] sm:max-w-[280px]">
                                        <Link
                                            to={getPublicEntityPath(entityType, row.entityRef)}
                                            className="inline-flex items-center gap-1.5 text-brand-text hover:underline font-medium min-h-[24px] max-w-full"
                                        >
                                            <span className="truncate">
                                                {row.displayName || row.entityRef}
                                            </span>
                                            <ArrowSquareOut
                                                className="w-3.5 h-3.5 shrink-0 opacity-75"
                                                weight="bold"
                                                aria-hidden="true"
                                            />
                                        </Link>
                                    </td>
                                    <td className="py-2.5 px-2 text-right font-medium text-content-primary tabular-nums">
                                        {numberFormatter.format(row.views)}
                                    </td>
                                    <td className="py-2.5 pl-2 pr-4 md:pr-6 text-right text-content-secondary tabular-nums">
                                        {numberFormatter.format(row.visitors)}
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            )}
        </Card>
    );
}
