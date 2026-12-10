import { useQueries, useQuery } from '@tanstack/react-query';
import {
    AudienceBreakdownResponse,
    AudienceDimension,
    AudienceEntityFilter,
    AudienceEntityType,
    AudienceTopResponse,
    getAudienceBreakdown,
    getAudienceHourly,
    getAudienceSummary,
    getAudienceTop,
} from '@/api/audience.api';
import { fetchTournaments } from '@/api/tournaments.api';
import { Tournament } from '@/types';

const LIVE_REFETCH_INTERVAL_MS = 60_000;

export const AUDIENCE_BREAKDOWN_DIMENSIONS: readonly AudienceDimension[] = [
    'page_type',
    'device',
    'lang',
    'country',
    'referrer_host',
] as const;

export const AUDIENCE_TOP_ENTITY_TYPES: readonly AudienceEntityType[] = [
    'tournament',
    'team',
    'player',
    'organisation',
] as const;

function filterKey(filter?: AudienceEntityFilter | null): string {
    if (!filter) return 'all';
    return `${filter.entityType}:${filter.entityId || ''}:${filter.entityRef || ''}`;
}

export function useAudienceSummary(
    from: string,
    to: string,
    filter: AudienceEntityFilter | null,
    includesToday: boolean,
    enabled: boolean
) {
    return useQuery({
        queryKey: ['audience', 'summary', from, to, filterKey(filter)],
        queryFn: () => getAudienceSummary({ from, to, filter }),
        enabled,
        refetchInterval: includesToday ? LIVE_REFETCH_INTERVAL_MS : false,
        refetchIntervalInBackground: false,
    });
}

export function useAudienceHourly(
    day: string,
    filter: AudienceEntityFilter | null,
    isToday: boolean,
    enabled: boolean
) {
    return useQuery({
        queryKey: ['audience', 'hourly', day, filterKey(filter)],
        queryFn: () => getAudienceHourly(day, filter),
        enabled,
        refetchInterval: isToday ? LIVE_REFETCH_INTERVAL_MS : false,
        refetchIntervalInBackground: false,
    });
}

export function useAudienceBreakdowns(
    from: string,
    to: string,
    filter: AudienceEntityFilter | null,
    includesToday: boolean,
    enabled: boolean
) {
    const queries = useQueries({
        queries: AUDIENCE_BREAKDOWN_DIMENSIONS.map((dimension) => ({
            queryKey: ['audience', 'breakdown', dimension, from, to, filterKey(filter)],
            queryFn: () => getAudienceBreakdown({ from, to, filter }, dimension),
            enabled,
            refetchInterval: includesToday ? LIVE_REFETCH_INTERVAL_MS : false,
            refetchIntervalInBackground: false,
        })),
    });

    const byDimension = {} as Record<
        AudienceDimension,
        {
            data: AudienceBreakdownResponse | undefined;
            isLoading: boolean;
            isError: boolean;
            refetch: () => void;
        }
    >;

    AUDIENCE_BREAKDOWN_DIMENSIONS.forEach((dimension, idx) => {
        const q = queries[idx];
        byDimension[dimension] = {
            data: q.data,
            isLoading: q.isLoading,
            isError: q.isError,
            refetch: () => {
                void q.refetch();
            },
        };
    });

    return byDimension;
}

export function useAudienceTopLists(
    from: string,
    to: string,
    includesToday: boolean,
    enabled: boolean
) {
    const queries = useQueries({
        queries: AUDIENCE_TOP_ENTITY_TYPES.map((entityType) => ({
            queryKey: ['audience', 'top', entityType, from, to],
            queryFn: () => getAudienceTop(from, to, entityType),
            enabled,
            refetchInterval: includesToday ? LIVE_REFETCH_INTERVAL_MS : false,
            refetchIntervalInBackground: false,
        })),
    });

    const byEntityType = {} as Record<
        Exclude<AudienceEntityType, 'match'>,
        {
            data: AudienceTopResponse | undefined;
            isLoading: boolean;
            isError: boolean;
            refetch: () => void;
        }
    >;

    AUDIENCE_TOP_ENTITY_TYPES.forEach((entityType, idx) => {
        const q = queries[idx];
        byEntityType[entityType as Exclude<AudienceEntityType, 'match'>] = {
            data: q.data,
            isLoading: q.isLoading,
            isError: q.isError,
            refetch: () => {
                void q.refetch();
            },
        };
    });

    return byEntityType;
}

export function useAudienceTournaments() {
    return useQuery<Tournament[]>({
        queryKey: ['audience', 'tournaments-filter'],
        queryFn: async () => {
            const res = await fetchTournaments();
            return Array.isArray(res.data) ? (res.data as Tournament[]) : [];
        },
        staleTime: 5 * 60_000,
    });
}
