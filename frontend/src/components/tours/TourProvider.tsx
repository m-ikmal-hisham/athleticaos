import { ReactNode, useCallback, useEffect, useMemo, useState } from 'react';
import { useLocation } from 'react-router-dom';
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
import { useTourIsDesktop, useTourRunner } from './useTourRunner';

interface TourProviderProps {
    children: ReactNode;
}

/**
 * Admin guided tours (story #232). Mounted only in AppLayout, gated by 'guidedTours',
 * progress stored per user under athos-tours:<userId>. Step execution is delegated to the
 * shared useTourRunner engine; this provider adds admin progress, the welcome card state and
 * the run-tournament target lookup.
 */
export function TourProvider({ children }: TourProviderProps) {
    const location = useLocation();
    const user = useAuthStore((s) => s.user);
    const overlayCount = useUIStore((s) => s.overlayCount);

    const toursEnabled = isFeatureEnabled('guidedTours');
    const userId = user?.id;

    const [progress, setProgress] = useState<TourProgress>(() => readTourProgress(userId));
    const [sessionDismissed, setSessionDismissed] = useState(false);

    const [resolvedTournament, setResolvedTournament] = useState<{
        tournamentId: string | null;
        canManageTournament: boolean;
    }>({
        tournamentId: null,
        canManageTournament: false,
    });

    const isDesktop = useTourIsDesktop();

    // Reload progress when authenticated user changes
    useEffect(() => {
        setProgress(readTourProgress(userId));
        setSessionDismissed(false);
    }, [userId]);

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

    const finishTour = useCallback(
        (tour: TourDefinition) => {
            const tourId = tour.id;
            persistProgress((prev) => ({
                completed: prev.completed.includes(tourId)
                    ? prev.completed
                    : [...prev.completed, tourId],
                dismissedWelcome: true,
                version: 1,
            }));
        },
        [persistProgress]
    );

    const runner = useTourRunner<TourId, TourRuntimeContext>({
        runtimeContext,
        isDesktop,
        roles: runtimeContext.roles,
        onComplete: finishTour,
        onSkip: markWelcomeDismissed,
    });

    const {
        activeTour,
        currentStep,
        currentAnchorEl,
        isResolvingAnchor,
        stepIndex,
        totalSteps,
        reserveRun,
        isRunCurrent,
        launch: launchTour,
        stopTour,
        next,
        back,
        skip,
    } = runner;

    const startTour = useCallback(
        (id: TourId) => {
            if (!toursEnabled) return;
            const tour = getTourById(id);
            if (!tour) return;

            const startRunId = reserveRun();
            markWelcomeDismissed();

            const launch = (tournamentId: string | null, canManageTournament: boolean) => {
                if (!isRunCurrent(startRunId)) return;
                setResolvedTournament({ tournamentId, canManageTournament });
                launchTour(tour);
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

                if (!isRunCurrent(startRunId)) return;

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
        [toursEnabled, markWelcomeDismissed, reserveRun, isRunCurrent, launchTour]
    );

    const isTourActive = activeTour !== null;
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
            currentStep: currentStep as TourStep | null,
            currentAnchorEl,
            isDesktop,
            isResolvingAnchor,
            stepIndex,
            totalSteps,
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
            stepIndex,
            totalSteps,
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
