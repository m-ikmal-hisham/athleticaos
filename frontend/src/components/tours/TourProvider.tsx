import { ReactNode, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/store/auth.store';
import { useUIStore } from '@/store/ui.store';
import { useTournamentsStore } from '@/store/tournaments.store';
import { isFeatureEnabled } from '@/config/features';
import { getTourById } from './definitions';
import { TourContext } from './tourContext';
import {
    readTourProgress,
    writeTourProgress,
} from './tourStorage';
import {
    TourDefinition,
    TourId,
    TourProgress,
    TourRuntimeContext,
    TourStep,
} from './tourTypes';

const ANCHOR_TIMEOUT_MS = 3000;
const DESKTOP_MEDIA_QUERY = '(min-width: 1024px)';

function escapeAttrValue(value: string): string {
    if (typeof CSS !== 'undefined' && typeof CSS.escape === 'function') {
        return CSS.escape(value);
    }
    return value.replace(/["\\]/g, '\\$&');
}

function findVisibleAnchor(anchorId: string): HTMLElement | null {
    if (typeof document === 'undefined') return null;
    const selector = `[data-tour="${escapeAttrValue(anchorId)}"]`;
    const candidates = document.querySelectorAll<HTMLElement>(selector);
    for (const el of candidates) {
        if (el.getClientRects().length === 0) continue;
        const rect = el.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) continue;
        const style = window.getComputedStyle(el);
        if (style.display === 'none' || style.visibility === 'hidden') continue;
        return el;
    }
    return null;
}

function isStepEligible(step: TourStep, ctx: TourRuntimeContext): boolean {
    if (step.roles && step.roles.length > 0) {
        const hasRole = step.roles.some((role) => ctx.roles.includes(role));
        if (!hasRole) return false;
    }
    if (step.when && !step.when(ctx)) {
        return false;
    }
    return true;
}

function resolveStepAnchorId(
    step: TourStep,
    ctx: TourRuntimeContext,
    isDesktop: boolean
): string | undefined {
    if (isDesktop) {
        return step.anchor;
    }
    if (typeof step.anchorMobile === 'function') {
        return step.anchorMobile(ctx);
    }
    return step.anchorMobile;
}

interface TourProviderProps {
    children: ReactNode;
}

export function TourProvider({ children }: TourProviderProps) {
    const navigate = useNavigate();
    const location = useLocation();
    const user = useAuthStore((s) => s.user);
    const overlayCount = useUIStore((s) => s.overlayCount);

    const toursEnabled = isFeatureEnabled('guidedTours');
    const userId = user?.id;

    const [progress, setProgress] = useState<TourProgress>(() => readTourProgress(userId));
    const [sessionDismissed, setSessionDismissed] = useState(false);

    const [activeTour, setActiveTour] = useState<TourDefinition | null>(null);
    const [rawStepIndex, setRawStepIndex] = useState(0);
    const [skippedIds, setSkippedIds] = useState<string[]>([]);
    const [currentAnchorEl, setCurrentAnchorEl] = useState<HTMLElement | null>(null);
    const [isResolvingAnchor, setIsResolvingAnchor] = useState(false);

    const [resolvedTournament, setResolvedTournament] = useState<{
        tournamentId: string | null;
        canManageTournament: boolean;
    }>({
        tournamentId: null,
        canManageTournament: false,
    });

    const [isDesktop, setIsDesktop] = useState<boolean>(() => {
        if (typeof window === 'undefined') return true;
        return window.matchMedia(DESKTOP_MEDIA_QUERY).matches;
    });

    const directionRef = useRef<1 | -1>(1);
    const runIdRef = useRef(0);
    const locationRef = useRef(location);
    locationRef.current = location;

    // Reload progress when authenticated user changes
    useEffect(() => {
        setProgress(readTourProgress(userId));
        setSessionDismissed(false);
    }, [userId]);

    // Track desktop (>= lg) vs phone/tablet (< lg) breakpoint
    useEffect(() => {
        if (typeof window === 'undefined') return;
        const mq = window.matchMedia(DESKTOP_MEDIA_QUERY);
        const onChange = () => setIsDesktop(mq.matches);
        onChange();
        mq.addEventListener('change', onChange);
        return () => mq.removeEventListener('change', onChange);
    }, []);

    // Increment/decrement ui.store overlayCount while a tour is open (same pattern as Modal)
    const isTourActive = activeTour !== null;
    useEffect(() => {
        if (!isTourActive) return;
        const { incrementOverlayCount, decrementOverlayCount } = useUIStore.getState();
        incrementOverlayCount();
        return () => decrementOverlayCount();
    }, [isTourActive]);

    const persistProgress = useCallback(
        (updater: (prev: TourProgress) => TourProgress) => {
            setProgress((prev) => {
                const updated = updater(prev);
                writeTourProgress(userId, updated);
                return updated;
            });
        },
        [userId]
    );

    const markWelcomeDismissed = useCallback(() => {
        persistProgress((prev) => ({
            ...prev,
            dismissedWelcome: true,
            version: 1,
        }));
        setSessionDismissed(true);
    }, [persistProgress]);

    const dismissWelcomeSession = useCallback(() => {
        setSessionDismissed(true);
    }, []);

    const dismissWelcomeForever = useCallback(() => {
        markWelcomeDismissed();
    }, [markWelcomeDismissed]);

    const setShowTourTips = useCallback(
        (show: boolean) => {
            persistProgress((prev) => ({
                ...prev,
                dismissedWelcome: !show,
                version: 1,
            }));
            setSessionDismissed(!show);
        },
        [persistProgress]
    );

    const runtimeContext = useMemo<TourRuntimeContext>(() => {
        const roles = user?.roles ?? [];
        const isSuperOrOrgAdmin = roles.some(
            (r) => r === 'ROLE_SUPER_ADMIN' || r === 'ROLE_ORG_ADMIN'
        );
        return {
            user,
            roles,
            isSuperOrOrgAdmin,
            isDesktop,
            tournamentId: resolvedTournament.tournamentId,
            canManageTournament: resolvedTournament.canManageTournament,
        };
    }, [user, isDesktop, resolvedTournament]);

    const visibleSteps = useMemo<TourStep[]>(() => {
        if (!activeTour) return [];
        const skippedSet = new Set(skippedIds);
        return activeTour.steps.filter(
            (step) => !skippedSet.has(step.id) && isStepEligible(step, runtimeContext)
        );
    }, [activeTour, skippedIds, runtimeContext]);

    const clampedIndex =
        visibleSteps.length === 0
            ? 0
            : Math.max(0, Math.min(rawStepIndex, visibleSteps.length - 1));
    const currentStep = visibleSteps[clampedIndex] ?? null;

    const stopTour = useCallback(() => {
        runIdRef.current += 1;
        setActiveTour(null);
        setRawStepIndex(0);
        setSkippedIds([]);
        setCurrentAnchorEl(null);
        setIsResolvingAnchor(false);
    }, []);

    const finishTour = useCallback(
        (tourId: TourId) => {
            persistProgress((prev) => ({
                completed: prev.completed.includes(tourId)
                    ? prev.completed
                    : [...prev.completed, tourId],
                dismissedWelcome: true,
                version: 1,
            }));
            stopTour();
        },
        [persistProgress, stopTour]
    );

    const skip = useCallback(() => {
        markWelcomeDismissed();
        stopTour();
    }, [markWelcomeDismissed, stopTour]);

    const next = useCallback(() => {
        if (!activeTour) return;
        directionRef.current = 1;
        if (clampedIndex >= visibleSteps.length - 1) {
            finishTour(activeTour.id);
            return;
        }
        setRawStepIndex(clampedIndex + 1);
    }, [activeTour, clampedIndex, visibleSteps.length, finishTour]);

    const back = useCallback(() => {
        if (!activeTour || clampedIndex <= 0) return;
        directionRef.current = -1;
        setRawStepIndex(clampedIndex - 1);
    }, [activeTour, clampedIndex]);

    const startTour = useCallback(
        (id: TourId) => {
            if (!toursEnabled) return;
            const tour = getTourById(id);
            if (!tour) return;

            const startRunId = ++runIdRef.current;
            markWelcomeDismissed();
            directionRef.current = 1;

            const launch = (tournamentId: string | null, canManageTournament: boolean) => {
                if (runIdRef.current !== startRunId) return;
                setResolvedTournament({ tournamentId, canManageTournament });
                setSkippedIds([]);
                setRawStepIndex(0);
                setCurrentAnchorEl(null);
                setActiveTour(tour);
            };

            if (id !== 'run-tournament') {
                launch(null, false);
                return;
            }

            // Guard rail 1: only resolve the run-tournament target when startTour('run-tournament') is called
            const resolveRunTournamentTarget = async () => {
                const roles = useAuthStore.getState().user?.roles ?? [];
                const isSuperAdmin = roles.includes('ROLE_SUPER_ADMIN');
                const activeTournamentId = useUIStore.getState().activeTournamentId;

                let list = useTournamentsStore.getState().tournaments;
                if (list.length === 0) {
                    try {
                        await useTournamentsStore.getState().getTournaments();
                        list = useTournamentsStore.getState().tournaments;
                    } catch {
                        list = [];
                    }
                }

                if (runIdRef.current !== startRunId) return;

                const spotlightMatch = activeTournamentId
                    ? list.find((t) => t.id === activeTournamentId)
                    : undefined;

                if (spotlightMatch) {
                    launch(
                        spotlightMatch.id,
                        isSuperAdmin || spotlightMatch.accessLevel === 'MANAGE'
                    );
                    return;
                }

                const firstManageable = list.find(
                    (t) => isSuperAdmin || t.accessLevel === 'MANAGE'
                );
                if (firstManageable) {
                    launch(firstManageable.id, true);
                    return;
                }

                launch(null, false);
            };

            void resolveRunTournamentTarget();
        },
        [toursEnabled, markWelcomeDismissed]
    );

    // Navigate if needed and resolve the current step's anchor element
    useEffect(() => {
        if (!activeTour || !currentStep) {
            setCurrentAnchorEl(null);
            setIsResolvingAnchor(false);
            return;
        }

        const stepRunId = ++runIdRef.current;
        const stepId = currentStep.id;

        // 1. Navigate if the step declares a route different from the current location
        const resolvedRoute =
            typeof currentStep.route === 'function'
                ? currentStep.route(runtimeContext)
                : currentStep.route;

        if (resolvedRoute) {
            const hasQuery = resolvedRoute.includes('?');
            const currentUrl = hasQuery
                ? `${locationRef.current.pathname}${locationRef.current.search}`
                : locationRef.current.pathname;
            if (currentUrl !== resolvedRoute) {
                navigate(resolvedRoute);
            }
        }

        // 2. Determine anchor ID for the current viewport
        const anchorId = resolveStepAnchorId(currentStep, runtimeContext, isDesktop);
        if (!anchorId) {
            setCurrentAnchorEl(null);
            setIsResolvingAnchor(false);
            return;
        }

        // 3. Immediate lookup
        const immediate = findVisibleAnchor(anchorId);
        if (immediate) {
            setCurrentAnchorEl(immediate);
            setIsResolvingAnchor(false);
            return;
        }

        // 4. Wait up to 3000 ms for the anchor to appear (MutationObserver + rAF)
        setCurrentAnchorEl(null);
        setIsResolvingAnchor(true);

        let resolved = false;
        let rafId: number | null = null;

        const finishWithElement = (el: HTMLElement) => {
            if (resolved || runIdRef.current !== stepRunId) return;
            resolved = true;
            cleanup();
            setCurrentAnchorEl(el);
            setIsResolvingAnchor(false);
        };

        const check = () => {
            if (resolved || runIdRef.current !== stepRunId) return;
            const found = findVisibleAnchor(anchorId);
            if (found) {
                finishWithElement(found);
            }
        };

        const scheduleCheck = () => {
            if (rafId !== null || resolved) return;
            rafId = window.requestAnimationFrame(() => {
                rafId = null;
                check();
            });
        };

        const observer = new MutationObserver(scheduleCheck);
        observer.observe(document.body, {
            childList: true,
            subtree: true,
            attributes: true,
            attributeFilter: ['class', 'style', 'data-tour', 'hidden'],
        });

        // Also poll via rAF briefly in case layout/visibility changes without DOM mutations
        const pollInterval = window.setInterval(check, 120);

        const timeoutId = window.setTimeout(() => {
            if (resolved || runIdRef.current !== stepRunId) return;
            resolved = true;
            cleanup();
            setIsResolvingAnchor(false);
            // Quietly skip step if anchor never appeared
            setSkippedIds((prev) => (prev.includes(stepId) ? prev : [...prev, stepId]));
            if (directionRef.current === -1) {
                setRawStepIndex((prev) => Math.max(0, prev - 1));
            }
        }, ANCHOR_TIMEOUT_MS);

        const cleanup = () => {
            observer.disconnect();
            window.clearInterval(pollInterval);
            window.clearTimeout(timeoutId);
            if (rafId !== null) {
                window.cancelAnimationFrame(rafId);
                rafId = null;
            }
        };

        return cleanup;
    }, [activeTour, currentStep, isDesktop, navigate, runtimeContext]);

    // If all steps ended up skipped, close the tour cleanly
    useEffect(() => {
        if (activeTour && visibleSteps.length === 0) {
            stopTour();
        }
    }, [activeTour, visibleSteps.length, stopTour]);

    const isUiKitRoute = location.pathname.startsWith('/dashboard/ui-kit');
    const showTourTips = !progress.dismissedWelcome;
    const shouldShowWelcome = Boolean(
        toursEnabled &&
            userId &&
            !progress.dismissedWelcome &&
            !sessionDismissed &&
            !isTourActive &&
            overlayCount === 0 &&
            !isUiKitRoute
    );

    const value = useMemo(
        () => ({
            activeTour,
            currentStep,
            currentAnchorEl,
            isDesktop,
            isResolvingAnchor,
            stepIndex: clampedIndex,
            totalSteps: visibleSteps.length,
            completedTourIds: progress.completed,
            shouldShowWelcome,
            showTourTips,
            startTour,
            stopTour,
            next,
            back,
            skip,
            dismissWelcomeSession,
            dismissWelcomeForever,
            setShowTourTips,
        }),
        [
            activeTour,
            currentStep,
            currentAnchorEl,
            isDesktop,
            isResolvingAnchor,
            clampedIndex,
            visibleSteps.length,
            progress.completed,
            shouldShowWelcome,
            showTourTips,
            startTour,
            stopTour,
            next,
            back,
            skip,
            dismissWelcomeSession,
            dismissWelcomeForever,
            setShowTourTips,
        ]
    );

    return <TourContext.Provider value={value}>{children}</TourContext.Provider>;
}
