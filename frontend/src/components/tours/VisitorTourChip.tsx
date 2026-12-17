import { useEffect, useRef } from 'react';
import { Compass, X } from '@phosphor-icons/react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/Button';

interface VisitorTourChipProps {
    onStart: () => void;
    onDismiss: () => void;
}

/**
 * First-visit floating prompt for signed-out visitors.
 * Fixed position (zero CLS): bottom-left on desktop, above the phone tab bar + live pill on phones.
 */
export function VisitorTourChip({ onStart, onDismiss }: VisitorTourChipProps) {
    const { t } = useTranslation('common');
    const asideRef = useRef<HTMLElement>(null);

    // Publish the chip's height (+ its 24px bottom offset at lg+) so PublicLayout's footer stays clear above it
    useEffect(() => {
        const el = asideRef.current;
        if (!el) return;
        const root = document.documentElement;
        const desktopMq = window.matchMedia?.('(min-width: 1024px)');

        const update = () => {
            const h = Math.ceil(el.getBoundingClientRect().height);
            const extra = desktopMq?.matches ? 24 : 0;
            root.style.setProperty('--public-tour-chip-h', h > 0 ? `${h + extra}px` : '0px');
        };

        update();
        const ro = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(update) : null;
        ro?.observe(el);
        desktopMq?.addEventListener('change', update);
        return () => {
            ro?.disconnect();
            desktopMq?.removeEventListener('change', update);
            root.style.removeProperty('--public-tour-chip-h');
        };
    }, []);

    return (
        <aside
            ref={asideRef}
            role="region"
            aria-label={t('visitorTour.chipRegion')}
            data-no-kick=""
            className="print:hidden lg-float lg-fixed fixed z-30 left-4 right-4 max-w-[360px] mx-auto bottom-[var(--journey-bottom-chrome,92px)] lg:left-[max(1.5rem,env(safe-area-inset-left,0px))] lg:right-auto lg:bottom-[max(1.5rem,env(safe-area-inset-bottom,0px))] lg:mx-0 lg:max-w-none rounded-[14px] pl-3 pr-1.5 py-2 text-content-primary motion-safe:animate-fade-in"
        >
            <div className="flex items-center justify-between gap-2.5">
                <div className="flex items-center gap-2 min-w-0">
                    <span
                        aria-hidden="true"
                        className="w-8 h-8 rounded-[10px] bg-navy/10 dark:bg-white/12 text-navy dark:text-navy-tint inline-flex items-center justify-center shrink-0"
                    >
                        <Compass size={18} aria-hidden="true" />
                    </span>
                    <p className="text-xs sm:text-sm font-medium text-content-primary leading-snug">
                        {t('visitorTour.chipPrompt')}
                    </p>
                </div>

                <div className="flex items-center gap-1 shrink-0">
                    <Button
                        type="button"
                        variant="primary"
                        size="sm"
                        onClick={onStart}
                        className="min-h-[44px] lg:min-h-0"
                    >
                        {t('visitorTour.chipStart')}
                    </Button>
                    <button
                        type="button"
                        onClick={onDismiss}
                        aria-label={t('visitorTour.chipDismiss')}
                        className="inline-flex items-center justify-center min-w-[44px] min-h-[44px] rounded-[10px] text-content-secondary hover:text-content-primary hover:bg-surface-sunken motion-safe:transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
                    >
                        <X size={18} aria-hidden="true" />
                    </button>
                </div>
            </div>
        </aside>
    );
}
