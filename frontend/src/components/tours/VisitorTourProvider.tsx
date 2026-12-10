import { lazy, ReactNode, Suspense, useCallback, useEffect, useMemo, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { isFeatureEnabled } from '@/config/features';
import { useAuthStore } from '@/store/auth.store';
import { useUIStore } from '@/store/ui.store';
import { VisitorTourProgress } from './tourTypes';
import { VisitorTourContext } from './visitorTourContext';
import {
    isVisitorChipExcludedPath,
    readVisitorTourProgress,
    writeVisitorTourProgress,
} from './visitorTourStorage';
import { VisitorTourChip } from './VisitorTourChip';

const LazyVisitorTourSession = lazy(() => import('./VisitorTourSession'));

interface VisitorTourProviderProps {
    children: ReactNode;
}

/**
 * Public visitor tour (story #233). Mounted only in PublicLayout, gated by 'publicTour',
 * active only when not signed in. Loads the tour runner, definition and i18n text lazily
 * only after the visitor presses Start.
 */
export function VisitorTourProvider({ children }: VisitorTourProviderProps) {
    const publicTourEnabled = isFeatureEnabled('publicTour');
    const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
    const isInitialized = useAuthStore((s) => s.isInitialized);
    const overlayCount = useUIStore((s) => s.overlayCount);
    const { pathname } = useLocation();

    const [progress, setProgress] = useState<VisitorTourProgress>(() =>
        publicTourEnabled ? readVisitorTourProgress() : { completed: false, dismissedChip: true, version: 1 }
    );
    const [isTourOpen, setIsTourOpen] = useState(false);

    // Close the visitor tour if the user signs in
    useEffect(() => {
        if (isAuthenticated && isTourOpen) {
            setIsTourOpen(false);
        }
    }, [isAuthenticated, isTourOpen]);

    const persistProgress = useCallback(
        (updater: (prev: VisitorTourProgress) => VisitorTourProgress) => {
            setProgress((prev) => {
                const updated = updater(prev);
                writeVisitorTourProgress(updated);
                return updated;
            });
        },
        []
    );

    const dismissChip = useCallback(() => {
        persistProgress((prev) => ({
            ...prev,
            dismissedChip: true,
            version: 1,
        }));
    }, [persistProgress]);

    const canTakeTour = publicTourEnabled && !isAuthenticated;

    const startVisitorTour = useCallback(() => {
        if (!canTakeTour) return;
        persistProgress((prev) => ({
            ...prev,
            dismissedChip: true,
            version: 1,
        }));
        setIsTourOpen(true);
    }, [canTakeTour, persistProgress]);

    const handleFinish = useCallback(() => {
        persistProgress(() => ({
            completed: true,
            dismissedChip: true,
            version: 1,
        }));
        setIsTourOpen(false);
    }, [persistProgress]);

    const handleSkip = useCallback(() => {
        persistProgress((prev) => ({
            ...prev,
            dismissedChip: true,
            version: 1,
        }));
        setIsTourOpen(false);
    }, [persistProgress]);

    const handleClose = useCallback(() => {
        setIsTourOpen(false);
    }, []);

    const shouldShowChip = Boolean(
        canTakeTour &&
            isInitialized &&
            !progress.completed &&
            !progress.dismissedChip &&
            !isTourOpen &&
            overlayCount === 0 &&
            !isVisitorChipExcludedPath(pathname)
    );

    const value = useMemo(
        () => ({
            canTakeTour,
            startVisitorTour,
        }),
        [canTakeTour, startVisitorTour]
    );

    return (
        <VisitorTourContext.Provider value={value}>
            {children}
            {shouldShowChip && (
                <VisitorTourChip onStart={startVisitorTour} onDismiss={dismissChip} />
            )}
            {canTakeTour && isTourOpen && (
                <Suspense fallback={null}>
                    <LazyVisitorTourSession
                        onFinish={handleFinish}
                        onSkip={handleSkip}
                        onClose={handleClose}
                    />
                </Suspense>
            )}
        </VisitorTourContext.Provider>
    );
}
