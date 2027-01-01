export const SESSION_STARTED_AT_KEY = 'athos-session-started-at';
export const SESSION_TAB_KEY = 'athos-session-tab';
export const MAX_SIGNED_IN_MINUTES = 100000;

const WRITE_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

export interface StorageLike {
    getItem(key: string): string | null;
    setItem(key: string, value: string): void;
    removeItem(key: string): void;
}

export interface SessionCheckParams {
    signedInMinutes: number;
    sameTab: boolean;
}

export type SessionCheckResult =
    | { kind: 'ok' }
    | { kind: 'unauthenticated' }
    | { kind: 'error' };

export interface SessionCheckContext {
    wasAuthenticated: boolean;
    wasSessionEnded: boolean;
    hadSignInTime: boolean;
    stayOnPage: boolean;
}

export type SessionCheckOutcome =
    | 'update-authenticated'
    | 'keep-authenticated'
    | 'clear-session-ended'
    | 'ended-stay'
    | 'ended-redirect'
    | 'guest'
    | 'keep-guest';

export interface ForbiddenCoordinatorOptions {
    isAuthenticated: () => boolean;
    isSessionEnded: () => boolean;
    isLoggingOut: () => boolean;
    checkSession: () => Promise<void>;
}

export interface ForbiddenSessionCoordinator {
    handleForbidden: (method?: string) => Promise<void>;
}

function getLocalStorage(override?: StorageLike | null): StorageLike | null {
    if (override !== undefined) return override;
    try {
        return typeof window !== 'undefined' ? window.localStorage : null;
    } catch {
        return null;
    }
}

function getSessionStorage(override?: StorageLike | null): StorageLike | null {
    if (override !== undefined) return override;
    try {
        return typeof window !== 'undefined' ? window.sessionStorage : null;
    } catch {
        return null;
    }
}

function readValidTimestamp(storage: StorageLike | null): number | null {
    if (!storage) return null;
    try {
        const raw = storage.getItem(SESSION_STARTED_AT_KEY);
        if (!raw || !/^\d+$/.test(raw)) return null;
        const parsed = Number(raw);
        return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
    } catch {
        return null;
    }
}

export function markSessionStarted(options?: {
    preserveExisting?: boolean;
    now?: number;
    local?: StorageLike | null;
    session?: StorageLike | null;
}): void {
    const local = getLocalStorage(options?.local);
    const session = getSessionStorage(options?.session);
    const now = options?.now ?? Date.now();
    const preserveExisting = options?.preserveExisting ?? false;

    if (local) {
        try {
            const existing = preserveExisting ? readValidTimestamp(local) : null;
            if (existing === null) {
                local.setItem(SESSION_STARTED_AT_KEY, String(Math.trunc(now)));
            }
        } catch {
            // Storage unavailable
        }
    }

    if (session) {
        try {
            session.setItem(SESSION_TAB_KEY, '1');
        } catch {
            // Storage unavailable
        }
    }
}

export function clearSessionMarker(options?: {
    local?: StorageLike | null;
    session?: StorageLike | null;
}): void {
    const local = getLocalStorage(options?.local);
    const session = getSessionStorage(options?.session);

    if (local) {
        try {
            local.removeItem(SESSION_STARTED_AT_KEY);
        } catch {
            // Storage unavailable
        }
    }

    if (session) {
        try {
            session.removeItem(SESSION_TAB_KEY);
        } catch {
            // Storage unavailable
        }
    }
}

export function readSessionCheckParams(options?: {
    now?: number;
    local?: StorageLike | null;
    session?: StorageLike | null;
}): SessionCheckParams | null {
    const local = getLocalStorage(options?.local);
    const startedAt = readValidTimestamp(local);
    if (startedAt === null) {
        return null;
    }

    const now = options?.now ?? Date.now();
    const elapsedMinutes = Math.floor((now - startedAt) / 60_000);
    const signedInMinutes = Math.min(MAX_SIGNED_IN_MINUTES, Math.max(0, elapsedMinutes));

    const session = getSessionStorage(options?.session);
    let sameTab = false;
    if (session) {
        try {
            sameTab = session.getItem(SESSION_TAB_KEY) === '1';
        } catch {
            sameTab = false;
        }
    }

    return { signedInMinutes, sameTab };
}

export function decideSessionCheckOutcome(
    result: SessionCheckResult,
    context: SessionCheckContext,
): SessionCheckOutcome {
    if (result.kind === 'ok') {
        if (context.stayOnPage) {
            return context.wasSessionEnded ? 'clear-session-ended' : 'keep-authenticated';
        }
        return 'update-authenticated';
    }

    if (result.kind === 'unauthenticated') {
        if (context.stayOnPage) {
            return context.wasAuthenticated || context.hadSignInTime ? 'ended-stay' : 'guest';
        }
        return context.wasAuthenticated || context.hadSignInTime ? 'ended-redirect' : 'guest';
    }

    return context.wasAuthenticated ? 'keep-authenticated' : 'keep-guest';
}

export function isWriteMethod(method?: string): boolean {
    if (!method) return false;
    return WRITE_METHODS.has(method.toUpperCase());
}

export function isSessionCheckUrl(url?: string): boolean {
    if (!url) return false;
    const path = url.split('?')[0];
    return path === '/auth/me' || path.endsWith('/api/v1/auth/me');
}

export function createForbiddenSessionCoordinator(
    options: ForbiddenCoordinatorOptions,
): ForbiddenSessionCoordinator {
    let inFlight: Promise<void> | null = null;

    return {
        handleForbidden(method?: string): Promise<void> {
            if (options.isLoggingOut()) {
                return Promise.resolve();
            }
            if (!options.isAuthenticated()) {
                return Promise.resolve();
            }
            if (options.isSessionEnded() && !isWriteMethod(method)) {
                return Promise.resolve();
            }
            if (inFlight) {
                return inFlight;
            }
            let checkPromise: Promise<void>;
            try {
                checkPromise = Promise.resolve(options.checkSession());
            } catch {
                checkPromise = Promise.resolve();
            }
            inFlight = checkPromise
                .catch(() => {
                    // Errors are handled inside checkSession
                })
                .finally(() => {
                    inFlight = null;
                });
            return inFlight;
        },
    };
}

let forbiddenHandler: ((method?: string) => Promise<void>) | null = null;

export function registerForbiddenHandler(handler: ((method?: string) => Promise<void>) | null): void {
    forbiddenHandler = handler;
}

export function notifyForbiddenResponse(method?: string): void {
    if (!forbiddenHandler) return;
    void forbiddenHandler(method);
}
