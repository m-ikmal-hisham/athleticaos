import {
    forwardRef,
    useCallback,
    useEffect,
    useLayoutEffect,
    useRef,
    useState,
    KeyboardEvent as ReactKeyboardEvent,
} from 'react';
import { useTranslation } from 'react-i18next';
import type { Icon } from '@phosphor-icons/react';
import { clsx } from 'clsx';

export interface GlassTabStripItem {
    id: string;
    label: string;
    /** Shorter label shown below sm (< 640 px) */
    shortLabel?: string;
    icon?: Icon;
    count?: number | null;
    dataTour?: string;
}

export interface GlassTabStripProps {
    tabs: GlassTabStripItem[];
    activeTab: string;
    onTabChange: (tabId: string) => void;
    ariaLabel?: string;
    /** Prefix for tab / panel ids (`${idPrefix}-tab-${id}`, `${idPrefix}-panel-${id}`) */
    idPrefix?: string;
    /** Outer track classes: sticky offsets, z-index, rounding, joined borders */
    className?: string;
}

const prefersReducedMotion = () =>
    typeof window !== 'undefined' && Boolean(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches);

const EDGE_FADE_PX = 24;

/**
 * One tab strip for tournament tabs (public + admin, phone + desktop), STYLE_GUIDE §4.
 * Liquid Glass track (`lg-bar`) with a `lg-thin` selection pill that slides to the active tab.
 * Tabs are sized to their label; the row scrolls sideways when the tabs do not fit.
 */
export const GlassTabStrip = forwardRef<HTMLDivElement, GlassTabStripProps>(function GlassTabStrip(
    { tabs, activeTab, onTabChange, ariaLabel = 'Tabs', idPrefix = 'tournament', className },
    ref
) {
    const { i18n } = useTranslation();
    const scrollRef = useRef<HTMLDivElement>(null);
    const rowRef = useRef<HTMLDivElement>(null);
    const tabRefs = useRef<Map<string, HTMLButtonElement>>(new Map());
    const [pill, setPill] = useState<{ x: number; w: number } | null>(null);
    const [canAnimate, setCanAnimate] = useState(false);
    const [fades, setFades] = useState({ left: false, right: false });

    const labelsSignature = tabs.map((tab) => `${tab.id}:${tab.label}:${tab.shortLabel ?? ''}:${tab.count ?? ''}`).join('|');

    const measure = useCallback(() => {
        const el = tabRefs.current.get(activeTab);
        if (!el) {
            setPill(null);
            return;
        }
        const x = el.offsetLeft;
        const w = el.offsetWidth;
        setPill((prev) => (prev && prev.x === x && prev.w === w ? prev : { x, w }));
    }, [activeTab]);

    const updateFades = useCallback(() => {
        const el = scrollRef.current;
        if (!el) return;
        const left = el.scrollLeft > 4;
        const right = el.scrollLeft < el.scrollWidth - el.clientWidth - 4;
        setFades((prev) => (prev.left === left && prev.right === right ? prev : { left, right }));
    }, []);

    // Measure before paint; re-measure on resize, label / language change and webfont load
    useLayoutEffect(() => {
        let cancelled = false;
        const run = () => {
            if (cancelled) return;
            measure();
            updateFades();
        };
        void labelsSignature;
        void i18n.language;
        run();

        let ro: ResizeObserver | null = null;
        if (typeof ResizeObserver !== 'undefined') {
            ro = new ResizeObserver(run);
            if (scrollRef.current) ro.observe(scrollRef.current);
            if (rowRef.current) ro.observe(rowRef.current);
        }
        const fontSet = typeof document !== 'undefined' ? document.fonts : undefined;
        if (fontSet) {
            void fontSet.ready.then(run);
            fontSet.addEventListener('loadingdone', run);
        }
        return () => {
            cancelled = true;
            ro?.disconnect();
            fontSet?.removeEventListener('loadingdone', run);
        };
    }, [measure, updateFades, labelsSignature, i18n.language]);

    // Enable the slide transition only after the first position is set (no slide-in on load)
    useEffect(() => {
        if (!pill || canAnimate) return;
        const id = requestAnimationFrame(() => setCanAnimate(true));
        return () => cancelAnimationFrame(id);
    }, [pill, canAnimate]);

    // Keep the active tab in view when the row scrolls
    useEffect(() => {
        const container = scrollRef.current;
        const el = tabRefs.current.get(activeTab);
        if (!container || !el) return;
        if (container.scrollWidth <= container.clientWidth) return;
        container.scrollTo({
            left: el.offsetLeft - (container.clientWidth - el.offsetWidth) / 2,
            behavior: prefersReducedMotion() ? 'auto' : 'smooth',
        });
    }, [activeTab]);

    const handleKeyDown = (e: ReactKeyboardEvent<HTMLDivElement>) => {
        const buttons = tabs
            .map((tab) => tabRefs.current.get(tab.id))
            .filter((b): b is HTMLButtonElement => Boolean(b));
        if (buttons.length === 0) return;
        const current = buttons.indexOf(document.activeElement as HTMLButtonElement);
        let next = -1;
        if (e.key === 'ArrowRight') next = current < 0 ? 0 : (current + 1) % buttons.length;
        else if (e.key === 'ArrowLeft') next = current < 0 ? buttons.length - 1 : (current - 1 + buttons.length) % buttons.length;
        else if (e.key === 'Home') next = 0;
        else if (e.key === 'End') next = buttons.length - 1;
        if (next < 0) return;
        e.preventDefault();
        const target = buttons[next];
        target.focus({ preventScroll: true });
        target.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: prefersReducedMotion() ? 'auto' : 'smooth' });
    };

    const maskImage =
        fades.left || fades.right
            ? `linear-gradient(to right, ${fades.left ? 'transparent' : '#000'} 0, #000 ${EDGE_FADE_PX}px, #000 calc(100% - ${EDGE_FADE_PX}px), ${fades.right ? 'transparent' : '#000'} 100%)`
            : undefined;

    return (
        <div ref={ref} className={clsx('lg-bar p-1', className)}>
            <div
                ref={scrollRef}
                onScroll={updateFades}
                className="overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
                style={maskImage ? { maskImage, WebkitMaskImage: maskImage } : undefined}
            >
                <div
                    ref={rowRef}
                    role="tablist"
                    aria-label={ariaLabel}
                    aria-orientation="horizontal"
                    onKeyDown={handleKeyDown}
                    className="relative flex flex-nowrap items-center gap-1 w-max min-w-full"
                >
                    {/* Sliding selection pill */}
                    <span
                        aria-hidden="true"
                        className={clsx(
                            'lg-thin absolute left-0 top-0 h-full rounded-xl pointer-events-none',
                            canAnimate && 'motion-safe:transition-[transform,width] motion-safe:duration-200',
                            pill ? 'opacity-100' : 'opacity-0'
                        )}
                        style={{
                            width: pill ? `${pill.w}px` : 0,
                            transform: `translate3d(${pill ? pill.x : 0}px, 0, 0)`,
                            transitionTimingFunction: 'ease',
                        }}
                    />
                    {tabs.map((tab) => {
                        const isActive = tab.id === activeTab;
                        const TabIcon = tab.icon;
                        const hasCount = tab.count !== null && tab.count !== undefined;
                        return (
                            <button
                                key={tab.id}
                                ref={(el) => {
                                    if (el) tabRefs.current.set(tab.id, el);
                                    else tabRefs.current.delete(tab.id);
                                }}
                                type="button"
                                role="tab"
                                id={`${idPrefix}-tab-${tab.id}`}
                                aria-selected={isActive}
                                aria-controls={`${idPrefix}-panel-${tab.id}`}
                                tabIndex={isActive ? 0 : -1}
                                data-tour={tab.dataTour}
                                onClick={() => onTabChange(tab.id)}
                                className={clsx(
                                    'relative z-10 shrink-0 inline-flex items-center justify-center gap-2 h-11 lg:h-10 px-3 rounded-xl text-sm font-medium whitespace-nowrap',
                                    'motion-safe:transition-colors motion-safe:duration-200',
                                    'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                                    isActive
                                        ? 'text-navy dark:text-white'
                                        : 'text-content-secondary [@media(hover:hover)]:hover:text-content-primary [@media(hover:hover)]:hover:bg-black/4 dark:[@media(hover:hover)]:hover:bg-white/6'
                                )}
                            >
                                {TabIcon && (
                                    <TabIcon className="w-4 h-4 shrink-0" weight={isActive ? 'fill' : 'duotone'} aria-hidden="true" />
                                )}
                                {tab.shortLabel ? (
                                    <>
                                        <span className="sm:hidden">{tab.shortLabel}</span>
                                        <span className="hidden sm:inline">{tab.label}</span>
                                    </>
                                ) : (
                                    <span>{tab.label}</span>
                                )}
                                {hasCount && (
                                    <span
                                        className={clsx(
                                            'min-w-[1.25rem] px-1.5 rounded-full text-xs font-semibold leading-5 text-center tabular-nums',
                                            isActive
                                                ? 'bg-navy/12 dark:bg-white/20 text-navy dark:text-white'
                                                : 'bg-black/6 dark:bg-white/12 text-content-secondary'
                                        )}
                                    >
                                        {tab.count}
                                    </span>
                                )}
                            </button>
                        );
                    })}
                </div>
            </div>
        </div>
    );
});
