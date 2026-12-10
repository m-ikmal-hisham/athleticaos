import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import type { AppLanguage } from '@/i18n';
import { TourOverlayStep, TourOverlayView } from './TourOverlay';
import { useTourIsDesktop, useTourRunner } from './useTourRunner';
import { visitorBasicsTour } from './definitions/visitorBasics';
import { loadVisitorTourI18n, VISITOR_TOUR_NS } from './loadVisitorTourI18n';
import { VisitorTourId, VisitorTourRuntimeContext } from './tourTypes';

const NO_ROLES: string[] = [];

// Phone card clearance while the tour runs: the overlay hides the live pill (overlayCount > 0),
// so only the floating tab bar (64px + 16px air) and the safe area remain.
const PUBLIC_TOUR_BOTTOM_CHROME = 'calc(80px + max(12px, env(safe-area-inset-bottom, 0px)))';

const inlineLink =
    'font-semibold text-navy dark:text-navy-tint underline-offset-2 hover:underline rounded-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint';

interface VisitorTourSessionProps {
    /** Finish pressed on the last step */
    onFinish: () => void;
    /** Skip pressed or Escape */
    onSkip: () => void;
    /** Tour ended any other way (link on the last step, all anchors missing, text failed to load) */
    onClose: () => void;
}

/**
 * Lazily loaded visitor tour: definition, runner wiring and the 'visitorTour' namespace.
 * Mounted by VisitorTourProvider only after the visitor presses Start.
 */
export default function VisitorTourSession({ onFinish, onSkip, onClose }: VisitorTourSessionProps) {
    const { t, i18n } = useTranslation(VISITOR_TOUR_NS);
    const [isTextReady, setIsTextReady] = useState(false);
    const [, setResourceVersion] = useState(0);
    const startedRef = useRef(false);

    const onCloseRef = useRef(onClose);
    onCloseRef.current = onClose;

    // Load EN (fallback) plus the active language; listen to languageChanged so switching
    // EN/BM while the tour is open loads the new bundle and re-renders immediately.
    useEffect(() => {
        let cancelled = false;
        const loadForLang = (rawLang?: string) => {
            const activeLang: AppLanguage = rawLang && rawLang.startsWith('ms') ? 'ms' : 'en';
            const langs: AppLanguage[] = activeLang === 'ms' ? ['en', 'ms'] : ['en'];
            Promise.all(langs.map(loadVisitorTourI18n))
                .then(() => {
                    if (cancelled) return;
                    setResourceVersion((v) => v + 1);
                    setIsTextReady(true);
                })
                .catch(() => {
                    if (!cancelled) onCloseRef.current();
                });
        };

        loadForLang(i18n.language);
        i18n.on('languageChanged', loadForLang);
        return () => {
            cancelled = true;
            i18n.off('languageChanged', loadForLang);
        };
    }, [i18n]);

    // Portalled overlay reads the phone bottom clearance from body
    useEffect(() => {
        document.body.style.setProperty('--public-tour-bottom-chrome', PUBLIC_TOUR_BOTTOM_CHROME);
        return () => {
            document.body.style.removeProperty('--public-tour-bottom-chrome');
        };
    }, []);

    const isDesktop = useTourIsDesktop();
    const runtimeContext = useMemo<VisitorTourRuntimeContext>(() => ({ isDesktop }), [isDesktop]);

    const runner = useTourRunner<VisitorTourId, VisitorTourRuntimeContext>({
        runtimeContext,
        isDesktop,
        roles: NO_ROLES,
        onComplete: onFinish,
        onSkip,
    });
    const { activeTour, reserveRun, launch, stopTour } = runner;

    // Open the tour once its text is available
    useEffect(() => {
        if (!isTextReady || startedRef.current) return;
        startedRef.current = true;
        reserveRun();
        launch(visitorBasicsTour);
    }, [isTextReady, reserveRun, launch]);

    // Tour stopped without Finish/Skip (e.g. every anchor missing): let the provider unmount us
    useEffect(() => {
        if (startedRef.current && !activeTour) onCloseRef.current();
    }, [activeTour]);

    const leaveViaLink = useCallback(() => {
        stopTour();
        onCloseRef.current();
    }, [stopTour]);

    const renderStepExtra = useCallback(
        (step: TourOverlayStep) => {
            if (step.id !== 'finish') return null;
            return (
                <div className="mt-3 space-y-2 text-sm leading-relaxed">
                    <p>
                        <Link to="/how-it-works" onClick={leaveViaLink} className={inlineLink}>
                            {t('steps.finish.howItWorksLink')}
                        </Link>
                    </p>
                    <p className="text-content-secondary">
                        {t('steps.finish.organiserPrefix')}{' '}
                        <Link to="/login" onClick={leaveViaLink} className={inlineLink}>
                            {t('steps.finish.organiserLink')}
                        </Link>
                    </p>
                </div>
            );
        },
        [t, leaveViaLink]
    );

    if (!isTextReady) return null;

    return (
        <TourOverlayView
            isOpen={Boolean(runner.activeTour && runner.currentStep)}
            currentStep={runner.currentStep}
            currentAnchorEl={runner.currentAnchorEl}
            isDesktop={isDesktop}
            isResolvingAnchor={runner.isResolvingAnchor}
            stepIndex={runner.stepIndex}
            totalSteps={runner.totalSteps}
            next={runner.next}
            back={runner.back}
            skip={runner.skip}
            t={t}
            bottomChrome="public"
            renderStepExtra={renderStepExtra}
        />
    );
}
