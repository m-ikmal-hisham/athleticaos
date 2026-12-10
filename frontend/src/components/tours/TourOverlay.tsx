import { ReactNode, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { clsx } from 'clsx';
import { Button } from '@/components/Button';
import { useTour } from './tourContext';
import { TourPlacement } from './tourTypes';

/** The step fields the overlay reads; satisfied by admin and visitor steps alike. */
export interface TourOverlayStep {
    id: string;
    titleKey: string;
    bodyKey: string;
    bodyKeyMobile?: string;
    placement?: TourPlacement;
}

/**
 * Which shell's bottom chrome the phone card clears. Literal class names so Tailwind sees them:
 * admin reads --admin-bottom-chrome (AppLayout), public reads --public-tour-bottom-chrome
 * (set on body by the visitor tour session while it runs).
 */
const BOTTOM_CHROME = {
    admin: {
        probeHeight: 'var(--admin-bottom-chrome, 92px)',
        centredPadding: 'pb-[var(--admin-bottom-chrome,92px)]',
    },
    public: {
        probeHeight: 'var(--public-tour-bottom-chrome, 92px)',
        centredPadding: 'pb-[var(--public-tour-bottom-chrome,92px)]',
    },
} as const;

export interface TourOverlayViewProps {
    isOpen: boolean;
    currentStep: TourOverlayStep | null;
    currentAnchorEl: HTMLElement | null;
    isDesktop: boolean;
    isResolvingAnchor: boolean;
    stepIndex: number;
    totalSteps: number;
    next: () => void;
    back: () => void;
    skip: () => void;
    /** Translation function scoped to the audience's tour namespace */
    t: TFunction;
    bottomChrome?: keyof typeof BOTTOM_CHROME;
    /** Optional extra content under the body (e.g. links on a finish step) */
    renderStepExtra?: (step: TourOverlayStep) => ReactNode;
}

interface RectBox {
    top: number;
    left: number;
    width: number;
    height: number;
}

const SPOTLIGHT_PADDING = 6;
const SPOTLIGHT_RADIUS = 14;
const VIEWPORT_MARGIN = 16;
const CARD_GAP = 16;
const DEFAULT_CARD_WIDTH = 360;
const DEFAULT_CARD_HEIGHT = 220;

function isEditableElement(target: EventTarget | null): boolean {
    if (!(target instanceof HTMLElement)) return false;
    const tag = target.tagName;
    if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return true;
    if (target.isContentEditable) return true;
    return Boolean(target.closest('[contenteditable="true"]'));
}

function getFocusableElements(container: HTMLElement): HTMLElement[] {
    const selector =
        'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';
    return Array.from(container.querySelectorAll<HTMLElement>(selector)).filter(
        (el) => el.getClientRects().length > 0
    );
}

function computeDesktopCardPosition(
    anchorRect: RectBox,
    cardW: number,
    cardH: number,
    vw: number,
    vh: number,
    preferred: TourPlacement
): { top: number; left: number } {
    const spot: RectBox = {
        top: anchorRect.top - SPOTLIGHT_PADDING,
        left: anchorRect.left - SPOTLIGHT_PADDING,
        width: anchorRect.width + SPOTLIGHT_PADDING * 2,
        height: anchorRect.height + SPOTLIGHT_PADDING * 2,
    };
    const spotRight = spot.left + spot.width;
    const spotBottom = spot.top + spot.height;

    const orderMap: Record<TourPlacement, Array<'right' | 'bottom' | 'top' | 'left'>> = {
        auto: ['right', 'bottom', 'top', 'left'],
        right: ['right', 'left', 'bottom', 'top'],
        left: ['left', 'right', 'bottom', 'top'],
        bottom: ['bottom', 'top', 'right', 'left'],
        top: ['top', 'bottom', 'right', 'left'],
    };

    const clampX = (x: number) =>
        Math.max(VIEWPORT_MARGIN, Math.min(x, vw - cardW - VIEWPORT_MARGIN));
    const clampY = (y: number) =>
        Math.max(VIEWPORT_MARGIN, Math.min(y, vh - cardH - VIEWPORT_MARGIN));

    const candidates: Record<
        'right' | 'bottom' | 'top' | 'left',
        { fits: boolean; top: number; left: number; space: number }
    > = {
        right: {
            fits: spotRight + CARD_GAP + cardW <= vw - VIEWPORT_MARGIN,
            left: spotRight + CARD_GAP,
            top: clampY(spot.top + spot.height / 2 - cardH / 2),
            space: vw - VIEWPORT_MARGIN - (spotRight + CARD_GAP),
        },
        left: {
            fits: spot.left - CARD_GAP - cardW >= VIEWPORT_MARGIN,
            left: spot.left - CARD_GAP - cardW,
            top: clampY(spot.top + spot.height / 2 - cardH / 2),
            space: spot.left - CARD_GAP - VIEWPORT_MARGIN,
        },
        bottom: {
            fits: spotBottom + CARD_GAP + cardH <= vh - VIEWPORT_MARGIN,
            left: clampX(spot.left + spot.width / 2 - cardW / 2),
            top: spotBottom + CARD_GAP,
            space: vh - VIEWPORT_MARGIN - (spotBottom + CARD_GAP),
        },
        top: {
            fits: spot.top - CARD_GAP - cardH >= VIEWPORT_MARGIN,
            left: clampX(spot.left + spot.width / 2 - cardW / 2),
            top: spot.top - CARD_GAP - cardH,
            space: spot.top - CARD_GAP - VIEWPORT_MARGIN,
        },
    };

    const order = orderMap[preferred];
    for (const side of order) {
        if (candidates[side].fits) {
            return {
                top: clampY(candidates[side].top),
                left: clampX(candidates[side].left),
            };
        }
    }

    // Fallback: pick the side with the most available room and clamp inside viewport
    let bestSide = order[0];
    let bestSpace = candidates[bestSide].space;
    for (const side of order) {
        if (candidates[side].space > bestSpace) {
            bestSide = side;
            bestSpace = candidates[side].space;
        }
    }
    return {
        top: clampY(candidates[bestSide].top),
        left: clampX(candidates[bestSide].left),
    };
}

function computeMobileCardPosition(
    anchorRect: RectBox,
    cardW: number,
    cardH: number,
    vw: number,
    vh: number,
    bottomChromePx: number
): { top: number; left: number } {
    const left = Math.max(VIEWPORT_MARGIN, Math.round((vw - cardW) / 2));
    const maxBottom = vh - bottomChromePx - 8;
    const spotTop = anchorRect.top - SPOTLIGHT_PADDING;
    const spotBottom = anchorRect.top + anchorRect.height + SPOTLIGHT_PADDING;

    // If anchor is in the lower half (e.g. bottom tab bar), dock card above the tab bar
    if (anchorRect.top > vh * 0.55) {
        const top = Math.max(VIEWPORT_MARGIN, Math.min(spotTop - CARD_GAP - cardH, maxBottom - cardH));
        return { top, left };
    }

    // Otherwise prefer below the anchor if it stays above the tab bar
    if (spotBottom + CARD_GAP + cardH <= maxBottom) {
        return { top: spotBottom + CARD_GAP, left };
    }

    // Try above the anchor
    if (spotTop - CARD_GAP - cardH >= VIEWPORT_MARGIN) {
        return { top: spotTop - CARD_GAP - cardH, left };
    }

    // Clamp cleanly above the tab bar
    return {
        top: Math.max(VIEWPORT_MARGIN, maxBottom - cardH),
        left,
    };
}

/** Admin tour overlay (public API unchanged): reads the admin TourProvider. */
export function TourOverlay() {
    const { i18n } = useTranslation();
    // Admin shell is English-only; ms/tours.json is kept for when the admin is translated.
    const t = i18n.getFixedT('en', 'tours');
    const {
        activeTour,
        currentStep,
        currentAnchorEl,
        isDesktop,
        isResolvingAnchor,
        stepIndex,
        totalSteps,
        next,
        back,
        skip,
    } = useTour();

    return (
        <TourOverlayView
            isOpen={Boolean(activeTour && currentStep)}
            currentStep={currentStep}
            currentAnchorEl={currentAnchorEl}
            isDesktop={isDesktop}
            isResolvingAnchor={isResolvingAnchor}
            stepIndex={stepIndex}
            totalSteps={totalSteps}
            next={next}
            back={back}
            skip={skip}
            t={t}
            bottomChrome="admin"
        />
    );
}

/** Shared spotlight, card, keyboard and focus handling for every tour audience. */
export function TourOverlayView({
    isOpen: isOpenProp,
    currentStep,
    currentAnchorEl,
    isDesktop,
    isResolvingAnchor,
    stepIndex,
    totalSteps,
    next,
    back,
    skip,
    t,
    bottomChrome = 'admin',
    renderStepExtra,
}: TourOverlayViewProps) {
    const chrome = BOTTOM_CHROME[bottomChrome];

    const maskId = useId();
    const titleId = useId();
    const bodyId = useId();

    const cardRef = useRef<HTMLDivElement>(null);
    const chromeProbeRef = useRef<HTMLDivElement>(null);
    const previousFocusRef = useRef<HTMLElement | null>(null);

    const [anchorRect, setAnchorRect] = useState<RectBox | null>(null);
    const [cardSize, setCardSize] = useState<{ width: number; height: number }>({
        width: DEFAULT_CARD_WIDTH,
        height: DEFAULT_CARD_HEIGHT,
    });
    const [viewport, setViewport] = useState<{ width: number; height: number }>(() => ({
        width: typeof window !== 'undefined' ? window.innerWidth : 1280,
        height: typeof window !== 'undefined' ? window.innerHeight : 800,
    }));
    const [bottomChromePx, setBottomChromePx] = useState<number>(96);

    const isOpen = Boolean(isOpenProp && currentStep);

    // Save previously focused element on tour open and restore on close
    useEffect(() => {
        if (!isOpen) return;
        previousFocusRef.current =
            document.activeElement instanceof HTMLElement ? document.activeElement : null;

        return () => {
            const prev = previousFocusRef.current;
            previousFocusRef.current = null;
            if (prev && document.contains(prev)) {
                prev.focus({ preventScroll: true });
            }
        };
    }, [isOpen]);

    // Move focus to the tour card whenever the step changes
    useEffect(() => {
        if (!isOpen || isResolvingAnchor || !currentStep) return;
        const frame = window.requestAnimationFrame(() => {
            cardRef.current?.focus({ preventScroll: true });
        });
        return () => window.cancelAnimationFrame(frame);
    }, [isOpen, isResolvingAnchor, currentStep]);

    // Set aria-describedby on the active anchor element and restore/remove on cleanup
    useEffect(() => {
        if (!isOpen || !currentAnchorEl) return;
        const previousDescribedBy = currentAnchorEl.getAttribute('aria-describedby');
        const nextDescribedBy = previousDescribedBy
            ? `${previousDescribedBy} ${bodyId}`
            : bodyId;
        currentAnchorEl.setAttribute('aria-describedby', nextDescribedBy);

        return () => {
            if (previousDescribedBy === null) {
                currentAnchorEl.removeAttribute('aria-describedby');
            } else {
                currentAnchorEl.setAttribute('aria-describedby', previousDescribedBy);
            }
        };
    }, [isOpen, currentAnchorEl, bodyId]);

    // Keyboard shortcuts: Esc = skip, ArrowLeft = back, ArrowRight = next, Tab = focus trap
    // Guard rail 3: only active while tour is open, never intercept inside editable fields
    useEffect(() => {
        if (!isOpen) return;

        const handleKeyDown = (event: KeyboardEvent) => {
            if (event.defaultPrevented) return;
            if (isEditableElement(event.target)) return;

            if (event.key === 'Escape') {
                event.preventDefault();
                event.stopPropagation();
                skip();
                return;
            }

            if (event.key === 'ArrowRight') {
                event.preventDefault();
                next();
                return;
            }

            if (event.key === 'ArrowLeft') {
                event.preventDefault();
                back();
                return;
            }

            if (event.key === 'Tab' && cardRef.current) {
                const focusables = getFocusableElements(cardRef.current);
                if (focusables.length === 0) {
                    event.preventDefault();
                    cardRef.current.focus();
                    return;
                }
                const first = focusables[0];
                const last = focusables[focusables.length - 1];
                if (event.shiftKey) {
                    if (
                        document.activeElement === first ||
                        document.activeElement === cardRef.current
                    ) {
                        event.preventDefault();
                        last.focus();
                    }
                } else if (document.activeElement === last) {
                    event.preventDefault();
                    first.focus();
                }
            }
        };

        window.addEventListener('keydown', handleKeyDown, true);
        return () => window.removeEventListener('keydown', handleKeyDown, true);
    }, [isOpen, skip, next, back]);

    // Scroll active anchor into view and track its live bounding rect across scroll & resize
    useEffect(() => {
        if (!isOpen) {
            setAnchorRect(null);
            return;
        }

        const updateMeasurements = () => {
            setViewport({
                width: window.innerWidth,
                height: window.innerHeight,
            });
            if (chromeProbeRef.current) {
                const measured = chromeProbeRef.current.getBoundingClientRect().height;
                if (measured > 0) setBottomChromePx(measured);
            }
            if (currentAnchorEl && document.contains(currentAnchorEl)) {
                const rect = currentAnchorEl.getBoundingClientRect();
                if (rect.width > 0 && rect.height > 0) {
                    setAnchorRect({
                        top: rect.top,
                        left: rect.left,
                        width: rect.width,
                        height: rect.height,
                    });
                } else {
                    setAnchorRect(null);
                }
            } else {
                setAnchorRect(null);
            }
        };

        if (currentAnchorEl && document.contains(currentAnchorEl)) {
            const prefersReducedMotion = window.matchMedia(
                '(prefers-reduced-motion: reduce)'
            ).matches;
            currentAnchorEl.scrollIntoView({
                block: 'center',
                inline: 'center',
                behavior: prefersReducedMotion ? 'auto' : 'smooth',
            });
        }

        updateMeasurements();

        // Track smooth-scroll settle frames briefly after step switch
        let rafId: number | null = null;
        let settleFrames = 0;
        const settleTick = () => {
            updateMeasurements();
            settleFrames += 1;
            if (settleFrames < 20) {
                rafId = window.requestAnimationFrame(settleTick);
            } else {
                rafId = null;
            }
        };
        rafId = window.requestAnimationFrame(settleTick);

        const onScrollOrResize = () => {
            updateMeasurements();
        };

        window.addEventListener('scroll', onScrollOrResize, true);
        window.addEventListener('resize', onScrollOrResize);

        const resizeObserver = new ResizeObserver(updateMeasurements);
        if (currentAnchorEl) {
            resizeObserver.observe(currentAnchorEl);
        }

        return () => {
            if (rafId !== null) window.cancelAnimationFrame(rafId);
            window.removeEventListener('scroll', onScrollOrResize, true);
            window.removeEventListener('resize', onScrollOrResize);
            resizeObserver.disconnect();
        };
    }, [isOpen, currentAnchorEl, currentStep?.id]);

    // Measure card size for collision calculations
    useLayoutEffect(() => {
        if (!isOpen || !cardRef.current) return;
        const measure = () => {
            if (!cardRef.current) return;
            const rect = cardRef.current.getBoundingClientRect();
            if (rect.width > 0 && rect.height > 0) {
                setCardSize({ width: rect.width, height: rect.height });
            }
        };
        measure();
        const ro = new ResizeObserver(measure);
        ro.observe(cardRef.current);
        return () => ro.disconnect();
    }, [isOpen, currentStep?.id, isResolvingAnchor]);

    if (!isOpen || !currentStep) return null;

    const isLastStep = stepIndex >= totalSteps - 1;
    const bodyKey =
        !isDesktop && currentStep.bodyKeyMobile ? currentStep.bodyKeyMobile : currentStep.bodyKey;
    const stepExtra = renderStepExtra ? renderStepExtra(currentStep) : null;
    const hasSpotlight = Boolean(anchorRect && !isResolvingAnchor);

    const cardWidth = Math.min(DEFAULT_CARD_WIDTH, Math.max(240, viewport.width - VIEWPORT_MARGIN * 2));
    const measuredCardW = cardSize.width > 0 ? Math.min(cardSize.width, cardWidth) : cardWidth;
    const measuredCardH = cardSize.height > 0 ? cardSize.height : DEFAULT_CARD_HEIGHT;

    let positionedStyle: React.CSSProperties | undefined;
    if (hasSpotlight && anchorRect) {
        const pos = isDesktop
            ? computeDesktopCardPosition(
                  anchorRect,
                  measuredCardW,
                  measuredCardH,
                  viewport.width,
                  viewport.height,
                  currentStep.placement ?? 'auto'
              )
            : computeMobileCardPosition(
                  anchorRect,
                  measuredCardW,
                  measuredCardH,
                  viewport.width,
                  viewport.height,
                  bottomChromePx
              );
        positionedStyle = {
            position: 'fixed',
            top: `${pos.top}px`,
            left: `${pos.left}px`,
            width: `${cardWidth}px`,
        };
    }

    const spotX = anchorRect ? Math.max(0, anchorRect.left - SPOTLIGHT_PADDING) : 0;
    const spotY = anchorRect ? Math.max(0, anchorRect.top - SPOTLIGHT_PADDING) : 0;
    const spotW = anchorRect ? anchorRect.width + SPOTLIGHT_PADDING * 2 : 0;
    const spotH = anchorRect ? anchorRect.height + SPOTLIGHT_PADDING * 2 : 0;

    return createPortal(
        <div className="fixed inset-0 z-50 pointer-events-auto" data-no-kick="">
            {/* Hidden probe to resolve the shell's bottom chrome (including safe-area-inset-bottom) into px */}
            <div
                ref={chromeProbeRef}
                aria-hidden="true"
                className="fixed bottom-0 left-0 w-0 pointer-events-none invisible"
                style={{ height: chrome.probeHeight }}
            />

            {/* Backdrop & SVG Spotlight Cutout */}
            {hasSpotlight && anchorRect ? (
                <>
                    <svg
                        aria-hidden="true"
                        className="fixed inset-0 w-full h-full pointer-events-auto"
                    >
                        <defs>
                            <mask id={maskId}>
                                <rect width="100%" height="100%" fill="white" />
                                <rect
                                    x={spotX}
                                    y={spotY}
                                    width={spotW}
                                    height={spotH}
                                    rx={SPOTLIGHT_RADIUS}
                                    ry={SPOTLIGHT_RADIUS}
                                    fill="black"
                                    className="motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none"
                                />
                            </mask>
                        </defs>
                        <rect
                            width="100%"
                            height="100%"
                            fill="rgba(0, 0, 0, 0.58)"
                            mask={`url(#${maskId})`}
                        />
                    </svg>

                    {/* Highlight ring around spotlight cutout */}
                    <div
                        aria-hidden="true"
                        className="fixed pointer-events-none rounded-[14px] border-2 border-navy dark:border-navy-tint motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none"
                        style={{
                            top: `${spotY}px`,
                            left: `${spotX}px`,
                            width: `${spotW}px`,
                            height: `${spotH}px`,
                        }}
                    />
                </>
            ) : (
                <div
                    aria-hidden="true"
                    className="fixed inset-0 bg-black/58 pointer-events-auto"
                />
            )}

            {/* Tour Dialog Card */}
            {!isResolvingAnchor && (
                <div
                    className={clsx(
                        !hasSpotlight &&
                            clsx(
                                'fixed inset-0 flex items-center justify-center px-4 pt-4 lg:pb-4 pointer-events-none',
                                chrome.centredPadding
                            )
                    )}
                >
                    <div
                        ref={cardRef}
                        role="dialog"
                        aria-modal="true"
                        aria-labelledby={titleId}
                        aria-describedby={bodyId}
                        tabIndex={-1}
                        style={
                            hasSpotlight
                                ? positionedStyle
                                : { width: `${cardWidth}px` }
                        }
                        className={clsx(
                            'admin-sidebar-glass relative z-10 pointer-events-auto rounded-[20px] p-5 text-content-primary focus:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                            'motion-safe:transition-[top,left,opacity] motion-safe:duration-200 motion-reduce:transition-none'
                        )}
                    >
                        {/* Progress row */}
                        <div className="flex items-center justify-between gap-3 mb-3">
                            <span className="text-xs font-semibold text-content-secondary tabular-nums">
                                {t('controls.progress', {
                                    current: stepIndex + 1,
                                    total: totalSteps,
                                })}
                            </span>

                            <div
                                aria-hidden="true"
                                className="flex items-center gap-1.5"
                            >
                                {Array.from({ length: totalSteps }).map((_, idx) => (
                                    <span
                                        key={idx}
                                        className={clsx(
                                            'h-1.5 rounded-full motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none',
                                            idx === stepIndex
                                                ? 'w-4 bg-navy dark:bg-navy-tint'
                                                : idx < stepIndex
                                                  ? 'w-1.5 bg-navy/50 dark:bg-navy-tint/60'
                                                  : 'w-1.5 bg-black/24 dark:bg-white/28'
                                        )}
                                    />
                                ))}
                            </div>
                        </div>

                        {/* Title & Body */}
                        <h2
                            id={titleId}
                            className="text-base font-semibold text-content-primary leading-snug mb-1.5"
                        >
                            {t(currentStep.titleKey)}
                        </h2>
                        <p
                            id={bodyId}
                            className="text-sm text-content-secondary leading-relaxed"
                        >
                            {t(bodyKey)}
                        </p>
                        {stepExtra}

                        {/* Actions Footer */}
                        <div className="mt-5 pt-3.5 border-t border-line-subtle flex items-center justify-between gap-2">
                            <Button
                                type="button"
                                variant="ghost"
                                size="sm"
                                onClick={skip}
                                className="px-2 text-content-secondary"
                            >
                                {t('controls.skip')}
                            </Button>

                            <div className="flex items-center gap-2 shrink-0">
                                {stepIndex > 0 && (
                                    <Button
                                        type="button"
                                        variant="secondary"
                                        size="sm"
                                        onClick={back}
                                    >
                                        {t('controls.back')}
                                    </Button>
                                )}
                                <Button
                                    type="button"
                                    variant="primary"
                                    size="sm"
                                    onClick={next}
                                >
                                    {isLastStep ? t('controls.finish') : t('controls.next')}
                                </Button>
                            </div>
                        </div>
                    </div>
                </div>
            )}
        </div>,
        document.body
    );
}
