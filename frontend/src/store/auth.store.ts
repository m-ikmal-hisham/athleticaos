import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import { User } from '@/types';
import { authApi } from '@/api/auth.api';
import { showToast } from '@/lib/customToast';
import { AxiosError } from 'axios';
import {
    clearSessionMarker,
    createForbiddenSessionCoordinator,
    decideSessionCheckOutcome,
    markSessionStarted,
    readSessionCheckParams,
    registerForbiddenHandler,
    type SessionCheckResult,
} from '@/utils/sessionLifecycle';

interface AuthState {
    user: User | null;
    token: string | null;
    isAuthenticated: boolean;
    isInitialized: boolean;
    primaryRole: string | null;
    sessionEnded: boolean;
    sessionEndedDialogOpen: boolean;
    isLoggingOut: boolean;

    // Actions
    login: (credentials: { email: string; password: string }) => Promise<void>;
    changePassword: (data: { email: string; currentPassword: string; newPassword: string }) => Promise<void>;
    setAuth: (user: User) => void;
    setUser: (user: User) => void;
    logout: () => Promise<void>;
    checkTokenValidity: (options?: { stayOnPage?: boolean }) => Promise<void>;
    dismissSessionEndedDialog: () => void;
    proceedToSignIn: () => void;
    hasRole: (role: string) => boolean;
    hasAnyRole: (roles: string[]) => boolean;
    getDefaultRoute: () => string;
    getPrimaryRole: () => string | null;
}

function getHttpStatus(error: unknown): number | undefined {
    if (!error || typeof error !== 'object') return undefined;
    if ('response' in error) {
        const response = (error as { response?: { status?: number } }).response;
        if (typeof response?.status === 'number') {
            return response.status;
        }
    }
    if ('status' in error && typeof (error as { status?: unknown }).status === 'number') {
        return (error as { status: number }).status;
    }
    return undefined;
}

export const useAuthStore = create<AuthState>()(
    persist(
        (set, get) => ({
            user: null,
            token: null,
            isAuthenticated: false,
            isInitialized: false,
            primaryRole: null,
            sessionEnded: false,
            sessionEndedDialogOpen: false,
            isLoggingOut: false,

            login: async (credentials) => {
                try {
                    // Login call sets the HttpOnly cookie
                    const response = await authApi.login(credentials);
                    const { user } = response.data;

                    // Determine primary role
                    const primaryRole = user.roles && user.roles.length > 0
                        ? user.roles[0].replace('ROLE_', '')
                        : null;

                    markSessionStarted({ preserveExisting: false });
                    set({
                        user,
                        isAuthenticated: true,
                        primaryRole,
                        isInitialized: true,
                        sessionEnded: false,
                        sessionEndedDialogOpen: false,
                        isLoggingOut: false,
                    });
                    showToast.success('Login successful!');
                } catch (error: unknown) {
                    const axiosError = error as AxiosError<{ message: string; code?: string }>;
                    // A forced password change is a step in the flow, not a failure; Login.tsx handles it
                    if (axiosError.response?.data?.code !== 'PASSWORD_CHANGE_REQUIRED') {
                        const errorMessage = axiosError.response?.data?.message || 'Login failed';
                        showToast.error(errorMessage);
                    }
                    throw error;
                }
            },

            changePassword: async (data) => {
                // Like login, a successful change sets the HttpOnly session cookie
                const response = await authApi.changePassword(data);
                const { user } = response.data;
                const primaryRole = user.roles && user.roles.length > 0
                    ? user.roles[0].replace('ROLE_', '')
                    : null;

                markSessionStarted({ preserveExisting: false });
                set({
                    user,
                    isAuthenticated: true,
                    primaryRole,
                    isInitialized: true,
                    sessionEnded: false,
                    sessionEndedDialogOpen: false,
                    isLoggingOut: false,
                });
                showToast.success('Password updated');
            },

            setAuth: (user: User) => {
                // Token is handled via cookies
                const primaryRole = user.roles && user.roles.length > 0
                    ? user.roles[0].replace('ROLE_', '')
                    : null;
                markSessionStarted({ preserveExisting: true });
                set({
                    user,
                    isAuthenticated: true,
                    primaryRole,
                    isInitialized: true,
                    sessionEnded: false,
                    sessionEndedDialogOpen: false,
                    isLoggingOut: false,
                });
            },

            setUser: (user: User) => {
                const primaryRole = user.roles && user.roles.length > 0
                    ? user.roles[0].replace('ROLE_', '')
                    : null;
                set({ user, primaryRole });
            },

            logout: async () => {
                clearSessionMarker();
                set({
                    isLoggingOut: true,
                    sessionEnded: false,
                    sessionEndedDialogOpen: false,
                });
                try {
                    await authApi.logout(); // Call backend to clear cookie
                } catch (e) {
                    console.error("Logout failed on server", e);
                }
                set({
                    user: null,
                    token: null,
                    isAuthenticated: false,
                    primaryRole: null,
                    isInitialized: true,
                    sessionEnded: false,
                    sessionEndedDialogOpen: false,
                });
                window.location.replace('/login?signedOut=1');
            },

            checkTokenValidity: async (options) => {
                const stayOnPage = options?.stayOnPage ?? false;
                const params = readSessionCheckParams();
                let result: SessionCheckResult;
                let fetchedUser: User | null = null;

                try {
                    const response = await authApi.getMe(params ?? undefined);
                    if (response.status === 204) {
                        result = { kind: 'unauthenticated' };
                    } else {
                        fetchedUser = response.data;
                        result = { kind: 'ok' };
                    }
                } catch (error: unknown) {
                    const status = getHttpStatus(error);
                    if (status === 401) {
                        result = { kind: 'unauthenticated' };
                    } else {
                        console.error('Token check FAILED:', error);
                        result = { kind: 'error' };
                    }
                }

                const state = get();
                const outcome = decideSessionCheckOutcome(result, {
                    wasAuthenticated: state.isAuthenticated,
                    wasSessionEnded: state.sessionEnded,
                    hadSignInTime: params !== null,
                    stayOnPage,
                });

                switch (outcome) {
                    case 'update-authenticated': {
                        if (!fetchedUser) return;
                        const primaryRole = fetchedUser.roles && fetchedUser.roles.length > 0
                            ? fetchedUser.roles[0].replace('ROLE_', '')
                            : null;
                        markSessionStarted({ preserveExisting: true });
                        set({
                            user: fetchedUser,
                            isAuthenticated: true,
                            primaryRole,
                            sessionEnded: false,
                            sessionEndedDialogOpen: false,
                            isInitialized: true,
                        });
                        break;
                    }
                    case 'clear-session-ended':
                        markSessionStarted({ preserveExisting: true });
                        set({
                            sessionEnded: false,
                            sessionEndedDialogOpen: false,
                        });
                        break;
                    case 'keep-authenticated':
                        if (result.kind === 'ok') {
                            markSessionStarted({ preserveExisting: true });
                        }
                        if (!state.isInitialized) {
                            set({ isInitialized: true });
                        }
                        break;
                    case 'ended-stay':
                        clearSessionMarker();
                        set({
                            sessionEnded: true,
                            sessionEndedDialogOpen: true,
                        });
                        break;
                    case 'ended-redirect':
                        clearSessionMarker();
                        set({
                            user: null,
                            token: null,
                            isAuthenticated: false,
                            primaryRole: null,
                            sessionEnded: true,
                            sessionEndedDialogOpen: false,
                            isInitialized: true,
                        });
                        break;
                    case 'guest':
                        set({
                            user: null,
                            token: null,
                            isAuthenticated: false,
                            primaryRole: null,
                            isInitialized: true,
                        });
                        break;
                    case 'keep-guest':
                        if (!state.isInitialized) {
                            set({ isInitialized: true });
                        }
                        break;
                }
            },

            dismissSessionEndedDialog: () => {
                set({ sessionEndedDialogOpen: false });
            },

            proceedToSignIn: () => {
                set({
                    user: null,
                    token: null,
                    isAuthenticated: false,
                    primaryRole: null,
                    sessionEnded: true,
                    sessionEndedDialogOpen: false,
                });
            },

            hasRole: (role: string) => {
                const { user } = get();
                return user?.roles?.includes(role) || false;
            },

            hasAnyRole: (roles: string[]) => {
                const { user } = get();
                return roles.some(role => user?.roles?.includes(role)) || false;
            },

            getPrimaryRole: () => {
                const { user } = get();
                if (!user || !user.roles || user.roles.length === 0) return null;
                return user.roles[0].replace('ROLE_', '');
            },

            getDefaultRoute: () => {
                // Every role lands on the dashboard; the stats and activity it shows are scoped server-side
                return '/dashboard';
            },
        }),
        {
            name: 'auth-storage',
            partialize: () => ({
                // We do NOT persist auth state anymore (user, isAuthenticated)
                // This ensures we rely on the session cookie + Boot Check
            }),
        }
    )
);

const forbiddenCoordinator = createForbiddenSessionCoordinator({
    isAuthenticated: () => useAuthStore.getState().isAuthenticated,
    isSessionEnded: () => useAuthStore.getState().sessionEnded,
    isLoggingOut: () => useAuthStore.getState().isLoggingOut,
    checkSession: () => useAuthStore.getState().checkTokenValidity({ stayOnPage: true }),
});

registerForbiddenHandler((method) => forbiddenCoordinator.handleForbidden(method));
