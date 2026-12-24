import { create } from 'zustand';
import { auditApi } from '../api/audit.api';
import { AuditLogEntry, AuditLogFilter, AuditLogResponse } from '../types/audit.types';

interface AuditState {
    logs: AuditLogEntry[];
    isLoading: boolean;
    error: string | null;
    totalPages: number;
    totalElements: number;
    currentPage: number;
    pageSize: number;

    fetchGlobalLogs: (params?: AuditLogFilter) => Promise<void>;
    fetchOrgLogs: (orgId: string, params?: AuditLogFilter) => Promise<void>;
    fetchUserLogs: (userId: string, params?: AuditLogFilter) => Promise<void>;
    fetchEntityLogs: (entityType: string, entityId: string, params?: AuditLogFilter) => Promise<void>;
    clearLogs: () => void;
}

const EMPTY_LOGS_STATE = {
    logs: [] as AuditLogEntry[],
    totalPages: 0,
    totalElements: 0,
    currentPage: 0,
};

let requestSeq = 0;
let activeScopeKey: string | null = null;

export const useAuditStore = create<AuditState>((set) => {
    const runFetch = async (
        scopeKey: string,
        fetcher: () => Promise<AuditLogResponse>
    ) => {
        const seq = ++requestSeq;
        const isDifferentScope = activeScopeKey !== scopeKey;
        activeScopeKey = scopeKey;

        if (isDifferentScope) {
            set({ ...EMPTY_LOGS_STATE, isLoading: true, error: null });
        } else {
            set({ isLoading: true, error: null });
        }

        try {
            const response = await fetcher();
            if (seq !== requestSeq) {
                return;
            }
            set({
                logs: response.content,
                totalPages: response.totalPages,
                totalElements: response.totalElements,
                currentPage: response.number,
                pageSize: response.size,
                isLoading: false,
            });
        } catch (error: unknown) {
            if (seq !== requestSeq) {
                return;
            }
            const message =
                error instanceof Error ? error.message : 'Failed to fetch audit logs';
            set({
                ...EMPTY_LOGS_STATE,
                isLoading: false,
                error: message,
            });
        }
    };

    return {
        ...EMPTY_LOGS_STATE,
        isLoading: false,
        error: null,
        pageSize: 20,

        fetchGlobalLogs: (params) =>
            runFetch('global', () => auditApi.getRecentGlobal(params)),

        fetchOrgLogs: (orgId, params) =>
            runFetch(`org:${orgId}`, () => auditApi.getRecentForOrg(orgId, params)),

        fetchUserLogs: (userId, params) =>
            runFetch(`user:${userId}`, () => auditApi.getRecentForUser(userId, params)),

        fetchEntityLogs: (entityType, entityId, params) =>
            runFetch(`entity:${entityType}:${entityId}`, () =>
                auditApi.getRecentForEntity(entityType, entityId, params)
            ),

        clearLogs: () => {
            requestSeq += 1;
            activeScopeKey = null;
            set({ ...EMPTY_LOGS_STATE, isLoading: false, error: null });
        },
    };
});
