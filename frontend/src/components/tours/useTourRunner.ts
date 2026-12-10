import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useUIStore } from '@/store/ui.store';
import { BaseTourDefinition, BaseTourStep } from './tourTypes';

/**
 * Audience-neutral tour engine shared by the admin TourProvider and the public visitor tour.
 * Owns the active tour, step index, anchor lookup (immediate, then MutationObserver + polling
 * for up to ANCHOR_TIMEOUT_MS before quietly skipping), route navigation and the ui.store
 * overlayCount while a tour is open. It imports no admin stores or components.
 */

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

function isStepEligible<TCtx>(step: BaseTourStep<TCtx>, ctx: TCtx, roles: string[]): boolean {
    if (step.roles && step.roles.length > 0) {
        const hasRole = step.roles.some((role) => roles.includes(role));
        if (!hasRole) return false;
    }
    if (step.when && !step.when(ctx)) {
        return false;
    }
    return true;
}

function resolveStepAnchorId<TCtx>(
    step: BaseTourStep<TCtx>,
    ctx: TCtx,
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

/** Desktop (>= lg) vs phone/tablet (< lg) breakpoint used by every tour. */
export function useTourIsDesktop(): boolean {
    const [isDesktop, setIsDesktop] = useState<boolean>(() => {
        if (typeof window === 'undefined') return true;
        return window.matchMedia(DESKTOP_MEDIA_QUERY).matches;
    });

    useEffect(() => {
        if (typeof window === 'undefined') return;
        const mq = window.matchMedia(DESKTOP_MEDIA_QUERY);
        const onChange = () => setIsDesktop(mq.matches);
        onChange();
        mq.addEventListener('change', onChange);
        return () => mq.removeEventListener('change', onChange);
    }, []);

    return isDesktop;
}

interface UseTourRunnerOptions<TId extends string, TCtx> {
    runtimeContext: TCtx;
    isDesktop: boolean;
    /** Roles used for step.roles filtering (visitor tours pass []) */
    roles: string[];
    /** Called when Next is pressed on the last visible step, before the tour stops */
    onComplete?: (tour: BaseTourDefinition<TId, TCtx>) => void;
    /** Called when the tour is skipped (Skip button or Escape), before the tour stops */
    onSkip?: () => void;
}

export interface TourRunner<TId extends string, TCtx> {
    activeTour: BaseTourDefinition<TId, TCtx> | null;
    currentStep: BaseTourStep<TCtx> | null;
    currentAnchorEl: HTMLElement | null;
    isResolvingAnchor: boolean;
    stepIndex: number;
    totalSteps: number;
    /** Starts a new run: invalidates pending async starts and step lookups. Returns the run id. */
    reserveRun: () => number;
    /** True while no newer run (start, stop or step change) has happened since reserveRun. */
    isRunCurrent: (runId: number) => boolean;
    /** Opens the tour at its first step. */
    launch: (tour: BaseTourDefinition<TId, TCtx>) => void;
    stopTour: () => void;
    next: () => void;
    back: () => void;
    skip: () => void;
}

export function useTourRunner<TId extends string, TCtx>({
    runtimeContext,
    isDesktop,
    roles,
    onComplete,
    onSkip,
}: UseTourRunnerOptions<TId, TCtx>): TourRunner<TId, TCtx> {
    const navigate = useNavigate();
    const location = useLocation();

    const [activeTour, setActiveTour] = useState<BaseTourDefinition<TId, TCtx> | null>(null);
    const [rawStepIndex, setRawStepIndex] = useState(0);
    const [skippedIds, setSkippedIds] = useState<string[]>([]);
    const [currentAnchorEl, setCurrentAnchorEl] = useState<HTMLElement | null>(null);
    const [isResolvingAnchor, setIsResolvingAnchor] = useState(false);

    const directionRef = useRef<1 | -1>(1);
    const runIdRef = useRef(0);
    const locationRef = useRef(location);
    locationRef.current = location;

    const onCompleteRef = useRef(onComplete);
    onCompleteRef.current = onComplete;
    const onSkipRef = useRef(onSkip);
    onSkipRef.current = onSkip;

    // Increment/decrement ui.store overlayCount while a tour is open (same pattern as Modal)
    const isTourActive = activeTour !== null;
    useEffect(() => {
        if (!isTourActive) return;
        const { incrementOverlayCount, decrementOverlayCount } = useUIStore.getState();
        incrementOverlayCount();
        return () => decrementOverlayCount();
    }, [isTourActive]);

    const visibleSteps = useMemo<BaseTourStep<TCtx>[]>(() => {
        if (!activeTour) return [];
        const skippedSet = new Set(skippedIds);
        return activeTour.steps.filter(
            (step) => !skippedSet.has(step.id) && isStepEligible(step, runtimeContext, roles)
        );
    }, [activeTour, skippedIds, runtimeContext, roles]);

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

    const reserveRun = useCallback(() => {
        const runId = ++runIdRef.current;
        directionRef.current = 1;
        return runId;
    }, []);

    const isRunCurrent = useCallback((runId: number) => runIdRef.current === runId, []);

    const launch = useCallback((tour: BaseTourDefinition<TId, TCtx>) => {
        setSkippedIds([]);
        setRawStepIndex(0);
        setCurrentAnchorEl(null);
        setActiveTour(tour);
    }, []);

    const skip = useCallback(() => {
        onSkipRef.current?.();
        stopTour();
    }, [stopTour]);

    const next = useCallback(() => {
        if (!activeTour) return;
        directionRef.current = 1;
        if (clampedIndex >= visibleSteps.length - 1) {
            onCompleteRef.current?.(activeTour);
            stopTour();
            return;
        }
        setRawStepIndex(clampedIndex + 1);
    }, [activeTour, clampedIndex, visibleSteps.length, stopTour]);

    const back = useCallback(() => {
        if (!activeTour || clampedIndex <= 0) return;
        directionRef.current = -1;
        setRawStepIndex(clampedIndex - 1);
    }, [activeTour, clampedIndex]);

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

    return {
        activeTour,
        currentStep,
        currentAnchorEl,
        isResolvingAnchor,
        stepIndex: clampedIndex,
        totalSteps: visibleSteps.length,
        reserveRun,
        isRunCurrent,
        launch,
        stopTour,
        next,
        back,
        skip,
    };
}
