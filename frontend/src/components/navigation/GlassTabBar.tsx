import { ReactNode, useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import type { Icon } from '@phosphor-icons/react';
import { clsx } from 'clsx';

export interface GlassTabBarItem {
    key: string;
    label: string;
    to?: string;
    icon?: Icon;
    renderIcon?: (active: boolean) => ReactNode;
    onClick?: () => void;
    ariaCurrent?: 'page' | 'step' | 'location' | 'date' | 'time' | boolean;
    ariaHasPopup?: 'dialog' | 'menu' | boolean;
    ariaExpanded?: boolean;
    dataTour?: string;
}

export interface GlassTabBarProps {
    items: GlassTabBarItem[];
    activeKey: string | null;
    accessorySlot?: ReactNode;
    hasAccessory?: boolean;
    ariaLabel?: string;
    className?: string;
}

const itemBase =
    'relative z-10 flex flex-col items-center justify-center gap-0.5 min-h-[44px] h-full px-0 text-xs font-semibold focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-navy dark:focus-visible:ring-navy-tint active:scale-[0.96] motion-safe:transition-transform motion-safe:duration-150 select-none';

const MAX_LABEL_FONT_PX = 12;
const MIN_LABEL_FONT_PX = 10;
const LABEL_FONT_STEP_PX = 0.5;
// Selection lozenge sits 4px inside each slot edge; reserve 2px inner padding per side.
const LOZENGE_INSET_PX = 4;
const LABEL_INNER_PADDING_PX = 2;
const SLOT_HORIZONTAL_RESERVE_PX = (LOZENGE_INSET_PX + LABEL_INNER_PADDING_PX) * 2;

const activeCls = 'text-navy dark:text-navy-tint';
const inactiveCls = 'text-black/80 dark:text-white/85 hover:text-navy dark:hover:text-navy-tint';

/**
 * Generic floating glass tab bar.
 * Reusable for admin or public shells (STYLE_GUIDE principle 4).
 * Morphing capsule with scroll minimise when accessory is present.
 */
export function GlassTabBar({
    items,
    activeKey,
    accessorySlot,
    hasAccessory = false,
    ariaLabel,
    className,
}: GlassTabBarProps) {
    const { t, i18n } = useTranslation();
    const resolvedAriaLabel = ariaLabel ?? t('nav.primaryNav');
    const [isMinimised, setIsMinimised] = useState(false);
    const [truncatedKeys, setTruncatedKeys] = useState<Set<string>>(() => new Set());
    const listRef = useRef<HTMLUListElement | null>(null);
    const labelRefs = useRef<Map<string, HTMLSpanElement>>(new Map());
    const lastScrollY = useRef(0);
    const scrollAnchorY = useRef(0);
    const direction = useRef<'up' | 'down'>('up');

    // Scroll listener for minimise / expand
    useEffect(() => {
        if (!hasAccessory) {
            setIsMinimised(false);
            return;
        }

        let ticking = false;

        const onScroll = () => {
            if (!ticking) {
                window.requestAnimationFrame(() => {
                    const currentY = Math.max(0, window.scrollY);

                    // Near top of page: always expanded
                    if (currentY <= 24) {
                        setIsMinimised(false);
                        scrollAnchorY.current = currentY;
                        lastScrollY.current = currentY;
                        ticking = false;
                        return;
                    }

                    // Near bottom of page: always expanded (footer visibility)
                    const maxScroll = Math.max(
                        0,
                        document.documentElement.scrollHeight - window.innerHeight
                    );
                    if (currentY >= maxScroll - 24) {
                        setIsMinimised(false);
                        scrollAnchorY.current = currentY;
                        lastScrollY.current = currentY;
                        ticking = false;
                        return;
                    }

                    // Track direction and delta
                    if (currentY > lastScrollY.current) {
                        if (direction.current !== 'down') {
                            direction.current = 'down';
                            scrollAnchorY.current = currentY;
                        } else if (currentY - scrollAnchorY.current > 24) {
                            setIsMinimised(true);
                        }
                    } else if (currentY < lastScrollY.current) {
                        if (direction.current !== 'up') {
                            direction.current = 'up';
                            scrollAnchorY.current = currentY;
                        } else if (scrollAnchorY.current - currentY > 24) {
                            setIsMinimised(false);
                        }
                    }

                    lastScrollY.current = currentY;
                    ticking = false;
                });
                ticking = true;
            }
        };

        window.addEventListener('scroll', onScroll, { passive: true });
        return () => window.removeEventListener('scroll', onScroll);
    }, [hasAccessory]);

    // Active item index for selection lozenge
    const activeIndex = items.findIndex((item) => item.key === activeKey);
    const numItems = items.length;
    const activeItem = items.find((item) => item.key === activeKey) || items[0];
    const labelsSignature = items.map((item) => item.label).join('\0');

    // Measure labels against the lozenge width and pick one shared font size (12px -> 10px in 0.5px steps)
    const measure = useCallback(() => {
        const listEl = listRef.current;
        if (!listEl || numItems === 0) return;

        const listWidth = listEl.clientWidth;
        if (listWidth <= 0) return;

        const slotWidth = listWidth / numItems;
        const availableWidth = Math.max(0, slotWidth - SLOT_HORIZONTAL_RESERVE_PX);

        const spans = Array.from(labelRefs.current.entries());
        if (spans.length === 0) return;

        let chosenSize = MIN_LABEL_FONT_PX;
        let nextTruncated = new Set<string>();

        for (
            let size = MAX_LABEL_FONT_PX;
            size >= MIN_LABEL_FONT_PX - 0.001;
            size = Math.round((size - LABEL_FONT_STEP_PX) * 10) / 10
        ) {
            listEl.style.setProperty('--tab-label-size', `${size}px`);

            const overflowing = new Set<string>();
            for (const [key, span] of spans) {
                if (span.scrollWidth > span.clientWidth || span.scrollWidth > availableWidth) {
                    overflowing.add(key);
                }
            }

            if (overflowing.size === 0) {
                chosenSize = size;
                nextTruncated = overflowing;
                break;
            }

            if (size <= MIN_LABEL_FONT_PX + 0.001) {
                chosenSize = MIN_LABEL_FONT_PX;
                nextTruncated = overflowing;
            }
        }

        listEl.style.setProperty('--tab-label-size', `${chosenSize}px`);

        setTruncatedKeys((prev) => {
            if (prev.size === nextTruncated.size) {
                let identical = true;
                for (const key of prev) {
                    if (!nextTruncated.has(key)) {
                        identical = false;
                        break;
                    }
                }
                if (identical) return prev;
            }
            return nextTruncated;
        });
    }, [numItems]);

    // Compute before paint and re-measure on list resize, language/label changes, and webfont load
    useLayoutEffect(() => {
        let cancelled = false;
        const runMeasure = () => {
            if (!cancelled) {
                measure();
            }
        };

        void labelsSignature;
        void i18n.language;
        runMeasure();

        const listEl = listRef.current;
        let resizeObserver: ResizeObserver | null = null;
        if (listEl && typeof ResizeObserver !== 'undefined') {
            resizeObserver = new ResizeObserver(runMeasure);
            resizeObserver.observe(listEl);
        }

        const fontSet = typeof document !== 'undefined' ? document.fonts : undefined;
        if (fontSet) {
            void fontSet.ready.then(runMeasure);
            fontSet.addEventListener('loadingdone', runMeasure);
        }

        return () => {
            cancelled = true;
            resizeObserver?.disconnect();
            fontSet?.removeEventListener('loadingdone', runMeasure);
        };
    }, [measure, labelsSignature, i18n.language]);

    // CSS scale transforms do not fire ResizeObserver; re-measure when expanding from minimised state
    useLayoutEffect(() => {
        if (!isMinimised) {
            measure();
        }
    }, [isMinimised, measure]);

    // Handle tapping active button while minimised
    const handleMinimisedTap = (e: React.MouseEvent) => {
        if (isMinimised) {
            e.preventDefault();
            e.stopPropagation();
            setIsMinimised(false);
        }
    };

    return (
        <div
            className={clsx(
                'print:hidden lg:hidden fixed z-30 inset-x-0 bottom-0 pointer-events-none flex flex-col items-center justify-end px-3',
                'pb-[max(12px,env(safe-area-inset-bottom,0px))]',
                className
            )}
            onFocusCapture={() => {
                // Expanding immediately on keyboard focus avoids trapped focus
                if (isMinimised) setIsMinimised(false);
            }}
        >
            <div
                className={clsx(
                    'relative w-full max-w-[480px] pointer-events-none',
                    hasAccessory ? 'h-[124px]' : 'h-[64px]'
                )}
            >
                {/* Accessory Slot (z-index pill 35) */}
                {hasAccessory && accessorySlot && (
                    <div
                        className={clsx(
                            'absolute z-[35] bottom-[72px] left-0 w-[calc(100%-60px)] h-[52px] pointer-events-auto',
                            'motion-safe:transition-[transform,opacity] motion-safe:duration-300 motion-reduce:transition-none',
                            'motion-safe:animate-fade-in'
                        )}
                        style={{
                            // Same width in both states (bar minus the 60px minimised button), so only
                            // transform moves it: centred above the bar, or beside the minimised button.
                            transform: isMinimised ? 'translate3d(60px, 72px, 0)' : 'translate3d(30px, 0, 0)',
                            transitionTimingFunction: 'cubic-bezier(0.2, 0, 0, 1)',
                        }}
                    >
                        {accessorySlot}
                    </div>
                )}

                {/* Expanded Tab Bar Capsule (z-index nav 30) */}
                <nav
                    aria-label={resolvedAriaLabel}
                    aria-hidden={isMinimised ? true : undefined}
                    {...(isMinimised ? { inert: '' } : {})}
                    className={clsx(
                        'glass bg-white/88 dark:bg-deep-navy/90 shadow-[0_8px_32px_rgba(0,0,0,0.18)] dark:shadow-[0_8px_32px_rgba(0,0,0,0.45)]',
                        'absolute z-30 bottom-0 left-0 w-full h-[64px] rounded-full overflow-hidden pointer-events-auto',
                        'motion-safe:transition-[transform,opacity] motion-safe:duration-300 motion-reduce:transition-none',
                        isMinimised
                            ? 'opacity-0 scale-95 pointer-events-none'
                            : 'opacity-100 scale-100 pointer-events-auto'
                    )}
                    style={{
                        transitionTimingFunction: 'cubic-bezier(0.2, 0, 0, 1)',
                    }}
                >
                    {/* Selection Lozenge */}
                    <div
                        aria-hidden="true"
                        className={clsx(
                            'absolute rounded-full pointer-events-none bg-navy/12 dark:bg-white/16',
                            'motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none',
                            activeIndex >= 0 ? 'opacity-100' : 'opacity-0'
                        )}
                        style={{
                            transitionTimingFunction: 'cubic-bezier(0.2, 0, 0, 1)',
                            top: '6px',
                            bottom: '6px',
                            width: `calc(${100 / numItems}% - 8px)`,
                            left: `calc(${activeIndex * (100 / numItems)}% + 4px)`,
                        }}
                    />

                    {/* Nav Items List */}
                    <ul
                        ref={listRef}
                        className="flex items-stretch h-full w-full m-0 p-0 list-none"
                    >
                        {items.map((item) => {
                            const isActive = item.key === activeKey;
                            const isTruncated = truncatedKeys.has(item.key);

                            const itemContent = (
                                <>
                                    {item.renderIcon ? (
                                        item.renderIcon(isActive)
                                    ) : item.icon ? (
                                        <item.icon
                                            size={24}
                                            weight={isActive ? 'fill' : 'duotone'}
                                            aria-hidden="true"
                                        />
                                    ) : null}
                                    <span
                                        ref={(el) => {
                                            if (el) {
                                                labelRefs.current.set(item.key, el);
                                            } else {
                                                labelRefs.current.delete(item.key);
                                            }
                                        }}
                                        className="block truncate leading-tight tracking-tight"
                                        style={{
                                            maxWidth: `calc(100% - ${SLOT_HORIZONTAL_RESERVE_PX}px)`,
                                            fontSize: 'var(--tab-label-size, 12px)',
                                        }}
                                    >
                                        {item.label}
                                    </span>
                                </>
                            );

                            return (
                                <li
                                    key={item.key}
                                    className="flex flex-1 min-w-0 h-full"
                                    style={{ width: `${100 / numItems}%` }}
                                >
                                    {item.to ? (
                                        <Link
                                            to={item.to}
                                            data-tour={item.dataTour}
                                            aria-current={isActive ? 'page' : undefined}
                                            aria-label={isTruncated ? item.label : undefined}
                                            title={isTruncated ? item.label : undefined}
                                            onClick={item.onClick}
                                            tabIndex={isMinimised ? -1 : 0}
                                            className={clsx(
                                                itemBase,
                                                'w-full',
                                                isActive ? activeCls : inactiveCls
                                            )}
                                        >
                                            {itemContent}
                                        </Link>
                                    ) : (
                                        <button
                                            type="button"
                                            data-tour={item.dataTour}
                                            onClick={item.onClick}
                                            aria-haspopup={item.ariaHasPopup}
                                            aria-expanded={item.ariaExpanded}
                                            aria-label={isTruncated ? item.label : undefined}
                                            title={isTruncated ? item.label : undefined}
                                            tabIndex={isMinimised ? -1 : 0}
                                            className={clsx(
                                                itemBase,
                                                'w-full',
                                                isActive ? activeCls : inactiveCls
                                            )}
                                        >
                                            {itemContent}
                                        </button>
                                    )}
                                </li>
                            );
                        })}
                    </ul>
                </nav>

                {/* Minimised Tab Bar Active Icon Capsule (z-index nav 30) */}
                <div
                    aria-hidden={!isMinimised ? true : undefined}
                    {...(!isMinimised ? { inert: '' } : {})}
                    className={clsx(
                        'glass bg-white/88 dark:bg-deep-navy/90 shadow-[0_8px_32px_rgba(0,0,0,0.18)] dark:shadow-[0_8px_32px_rgba(0,0,0,0.45)]',
                        'absolute z-30 bottom-0 left-0 w-[52px] h-[52px] rounded-full overflow-hidden flex items-center justify-center pointer-events-auto',
                        'motion-safe:transition-[transform,opacity] motion-safe:duration-300 motion-reduce:transition-none',
                        isMinimised
                            ? 'opacity-100 scale-100 pointer-events-auto cursor-pointer'
                            : 'opacity-0 scale-75 pointer-events-none'
                    )}
                    style={{
                        transitionTimingFunction: 'cubic-bezier(0.2, 0, 0, 1)',
                    }}
                    onClick={isMinimised ? handleMinimisedTap : undefined}
                >
                    <div
                        aria-hidden="true"
                        className="absolute inset-1 rounded-full pointer-events-none bg-navy/10 dark:bg-white/12"
                    />
                    {activeItem && (
                        <button
                            type="button"
                            onClick={handleMinimisedTap}
                            tabIndex={isMinimised ? 0 : -1}
                            aria-label={t('nav.expandTabBar', { label: activeItem.label })}
                            className={clsx(
                                itemBase,
                                'w-full h-full p-0 flex items-center justify-center',
                                activeCls
                            )}
                        >
                            {activeItem.renderIcon ? (
                                activeItem.renderIcon(true)
                            ) : activeItem.icon ? (
                                <activeItem.icon
                                    size={24}
                                    weight="fill"
                                    aria-hidden="true"
                                />
                            ) : null}
                        </button>
                    )}
                </div>
            </div>
        </div>
    );
}

