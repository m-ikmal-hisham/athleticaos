import {
    Area,
    AreaChart,
    Bar,
    BarChart,
    CartesianGrid,
    Legend,
    ResponsiveContainer,
    Tooltip,
    XAxis,
    YAxis,
} from 'recharts';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/Card';
import { AudienceHourlyResponse, DailyPoint, VisitorMetric } from '@/api/audience.api';
import { formatDisplayDate } from '@/utils/formatters';

interface AudienceTrafficChartProps {
    isSingleDay: boolean;
    canLoadHourly: boolean;
    series: DailyPoint[];
    hourly: AudienceHourlyResponse | undefined;
    visitorMetric: VisitorMetric;
    isLoading: boolean;
    t: (key: string, opts?: Record<string, unknown>) => string;
}

const numberFormatter = new Intl.NumberFormat('en-MY');

function formatShortDay(isoDay: string): string {
    const d = new Date(`${isoDay}T00:00:00+08:00`);
    if (isNaN(d.getTime())) return isoDay;
    return new Intl.DateTimeFormat('en-MY', {
        timeZone: 'Asia/Kuala_Lumpur',
        day: 'numeric',
        month: 'short',
    }).format(d);
}

function formatHourLabel(hour: number): string {
    return `${String(hour).padStart(2, '0')}:00`;
}

interface TooltipPayloadEntry {
    name?: string;
    value?: number;
    dataKey?: string;
    color?: string;
}

interface CustomTooltipProps {
    active?: boolean;
    payload?: TooltipPayloadEntry[];
    label?: string | number;
    isHourly: boolean;
}

function ChartTooltip({ active, payload, label, isHourly }: CustomTooltipProps) {
    if (!active || !payload || payload.length === 0) return null;

    const heading = isHourly
        ? formatHourLabel(Number(label))
        : formatDisplayDate(String(label), 'en');

    return (
        <div className="rounded-[10px] bg-surface-card border border-line-strong px-3 py-2.5 shadow-md text-xs space-y-1.5">
            <p className="font-semibold text-content-primary">{heading}</p>
            <div className="space-y-1">
                {payload.map((entry) => (
                    <div
                        key={String(entry.dataKey)}
                        className="flex items-center justify-between gap-4 tabular-nums"
                    >
                        <span className="flex items-center gap-1.5 text-content-secondary">
                            <span
                                className="inline-block w-2 h-2 rounded-full"
                                style={{ backgroundColor: entry.color }}
                            />
                            {entry.name}
                        </span>
                        <span className="font-semibold text-content-primary">
                            {numberFormatter.format(Number(entry.value ?? 0))}
                        </span>
                    </div>
                ))}
            </div>
        </div>
    );
}

export function AudienceTrafficChart({
    isSingleDay,
    canLoadHourly,
    series,
    hourly,
    visitorMetric,
    isLoading,
    t,
}: AudienceTrafficChartProps) {
    const visitorsLabel =
        visitorMetric === 'visitors'
            ? t('audience.chart.visitors')
            : t('audience.chart.visitorDays');
    const viewsLabel = t('audience.chart.views');

    const showHourly = isSingleDay && canLoadHourly;
    const title = showHourly ? t('audience.chart.hourlyTitle') : t('audience.chart.dailyTitle');

    if (isLoading) {
        return (
            <Card className="p-4 md:p-6">
                <div className="animate-pulse space-y-4">
                    <div className="h-5 w-40 rounded bg-surface-sunken" />
                    <div className="h-[280px] w-full rounded-[10px] bg-surface-sunken" />
                </div>
            </Card>
        );
    }

    return (
        <Card className="p-4 md:p-6">
            <CardHeader className="mb-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2">
                <CardTitle className="text-base font-semibold text-content-primary">
                    {title}
                </CardTitle>
                {isSingleDay && !canLoadHourly && (
                    <p className="text-xs text-content-secondary">
                        {t('audience.chart.hourlyRetentionNote')}
                    </p>
                )}
            </CardHeader>
            <CardContent>
                <div className="h-[280px] sm:h-[320px] w-full">
                    <ResponsiveContainer width="100%" height="100%">
                        {showHourly ? (
                            <BarChart
                                data={hourly?.hours ?? []}
                                margin={{ top: 8, right: 8, left: 0, bottom: 4 }}
                            >
                                <CartesianGrid
                                    strokeDasharray="3 3"
                                    stroke="var(--line-subtle)"
                                    vertical={false}
                                />
                                <XAxis
                                    dataKey="hour"
                                    tickFormatter={(h) => String(h).padStart(2, '0')}
                                    tick={{ fill: 'var(--content-tertiary)', fontSize: 12 }}
                                    axisLine={{ stroke: 'var(--line-subtle)' }}
                                    tickLine={false}
                                    interval="preserveStartEnd"
                                />
                                <YAxis
                                    allowDecimals={false}
                                    tick={{ fill: 'var(--content-tertiary)', fontSize: 12 }}
                                    axisLine={false}
                                    tickLine={false}
                                    width={44}
                                />
                                <Tooltip
                                    cursor={{ fill: 'var(--surface-sunken)' }}
                                    content={<ChartTooltip isHourly />}
                                />
                                <Legend
                                    wrapperStyle={{ fontSize: 12, paddingTop: 8 }}
                                />
                                <Bar
                                    dataKey="views"
                                    name={viewsLabel}
                                    fill="rgb(var(--brand))"
                                    radius={[4, 4, 0, 0]}
                                />
                                <Bar
                                    dataKey="visitors"
                                    name={t('audience.chart.visitors')}
                                    fill="rgb(var(--accent-text))"
                                    radius={[4, 4, 0, 0]}
                                />
                            </BarChart>
                        ) : (
                            <AreaChart
                                data={series}
                                margin={{ top: 8, right: 8, left: 0, bottom: 4 }}
                            >
                                <CartesianGrid
                                    strokeDasharray="3 3"
                                    stroke="var(--line-subtle)"
                                    vertical={false}
                                />
                                <XAxis
                                    dataKey="day"
                                    tickFormatter={formatShortDay}
                                    tick={{ fill: 'var(--content-tertiary)', fontSize: 12 }}
                                    axisLine={{ stroke: 'var(--line-subtle)' }}
                                    tickLine={false}
                                    minTickGap={24}
                                />
                                <YAxis
                                    allowDecimals={false}
                                    tick={{ fill: 'var(--content-tertiary)', fontSize: 12 }}
                                    axisLine={false}
                                    tickLine={false}
                                    width={44}
                                />
                                <Tooltip
                                    cursor={{ stroke: 'var(--line-strong)', strokeDasharray: '4 4' }}
                                    content={<ChartTooltip isHourly={false} />}
                                />
                                <Legend
                                    wrapperStyle={{ fontSize: 12, paddingTop: 8 }}
                                />
                                <Area
                                    type="monotone"
                                    dataKey="views"
                                    name={viewsLabel}
                                    stroke="rgb(var(--brand-text))"
                                    strokeWidth={2}
                                    fill="rgb(var(--brand))"
                                    fillOpacity={0.12}
                                />
                                <Area
                                    type="monotone"
                                    dataKey="visitors"
                                    name={visitorsLabel}
                                    stroke="rgb(var(--accent-text))"
                                    strokeWidth={2}
                                    fill="rgb(var(--accent))"
                                    fillOpacity={0.08}
                                />
                            </AreaChart>
                        )}
                    </ResponsiveContainer>
                </div>
            </CardContent>
        </Card>
    );
}
