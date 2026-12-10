import api from './axios';

const ADMIN_API_BASE = `${import.meta.env.VITE_API_URL || ''}/api/admin`;

export type AudienceDimension = 'page_type' | 'device' | 'lang' | 'country' | 'referrer_host';
export type AudienceEntityType = 'tournament' | 'team' | 'player' | 'organisation' | 'match';
export type VisitorMetric = 'visitors' | 'visitor_days';

export interface AudienceEntityFilter {
    entityType: AudienceEntityType;
    entityId?: string;
    entityRef?: string;
}

export interface AudienceRangeParams {
    from: string; // YYYY-MM-DD (MYT)
    to: string;   // YYYY-MM-DD (MYT)
    filter?: AudienceEntityFilter | null;
}

export interface DailyPoint {
    day: string;
    views: number;
    visitors: number;
}

export interface AudienceSummaryResponse {
    from: string;
    to: string;
    totalViews: number;
    totalVisitors: number;
    visitorMetric: VisitorMetric;
    includesToday: boolean;
    visitorsApproximate: boolean;
    approximateBefore: string | null;
    phoneViews: number;
    phoneSharePct: number;
    msViews: number;
    msSharePct: number;
    series: DailyPoint[];
}

export interface BreakdownRow {
    value: string | null;
    views: number;
    visitors: number;
}

export interface AudienceBreakdownResponse {
    dimension: AudienceDimension;
    visitorMetric: VisitorMetric;
    visitorsApproximate: boolean;
    approximateBefore: string | null;
    totalViews: number;
    rows: BreakdownRow[];
}

export interface TopEntityRow {
    entityId: string | null;
    entityRef: string;
    displayName: string;
    views: number;
    visitors: number;
}

export interface AudienceTopResponse {
    entityType: AudienceEntityType;
    visitorMetric: VisitorMetric;
    visitorsApproximate: boolean;
    approximateBefore: string | null;
    rows: TopEntityRow[];
}

export interface HourlyPoint {
    hour: number;
    views: number;
    visitors: number;
}

export interface AudienceHourlyResponse {
    day: string;
    isToday: boolean;
    totalViews: number;
    totalVisitors: number;
    hours: HourlyPoint[];
}

function buildFilterQuery(filter?: AudienceEntityFilter | null): Record<string, string> {
    if (!filter) return {};
    const params: Record<string, string> = { entityType: filter.entityType };
    if (filter.entityId) params.entityId = filter.entityId;
    if (filter.entityRef) params.entityRef = filter.entityRef;
    return params;
}

export async function getAudienceSummary(
    { from, to, filter }: AudienceRangeParams
): Promise<AudienceSummaryResponse> {
    const response = await api.get<AudienceSummaryResponse>('/audience/summary', {
        baseURL: ADMIN_API_BASE,
        params: { from, to, ...buildFilterQuery(filter) },
    });
    return response.data;
}

export async function getAudienceBreakdown(
    { from, to, filter }: AudienceRangeParams,
    dimension: AudienceDimension
): Promise<AudienceBreakdownResponse> {
    const response = await api.get<AudienceBreakdownResponse>('/audience/breakdown', {
        baseURL: ADMIN_API_BASE,
        params: { from, to, dimension, ...buildFilterQuery(filter) },
    });
    return response.data;
}

export async function getAudienceTop(
    from: string,
    to: string,
    entityType: AudienceEntityType
): Promise<AudienceTopResponse> {
    const response = await api.get<AudienceTopResponse>('/audience/top', {
        baseURL: ADMIN_API_BASE,
        params: { from, to, entityType },
    });
    return response.data;
}

export async function getAudienceHourly(
    day: string,
    filter?: AudienceEntityFilter | null
): Promise<AudienceHourlyResponse> {
    const response = await api.get<AudienceHourlyResponse>('/audience/hourly', {
        baseURL: ADMIN_API_BASE,
        params: { day, ...buildFilterQuery(filter) },
    });
    return response.data;
}

export async function downloadAudienceCsv(
    { from, to, filter }: AudienceRangeParams
): Promise<void> {
    const response = await api.get<Blob>('/audience/export.csv', {
        baseURL: ADMIN_API_BASE,
        params: { from, to, ...buildFilterQuery(filter) },
        responseType: 'blob',
    });

    const disposition = response.headers['content-disposition'] as string | undefined;
    const match = disposition?.match(/filename="?([^";]+)"?/i);
    const filename = match?.[1] || `audience-${from}-to-${to}.csv`;

    const blob = new Blob([response.data], { type: 'text/csv;charset=utf-8' });
    const url = window.URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
}
