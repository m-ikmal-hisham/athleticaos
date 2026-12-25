import { useEffect, useId, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { MagnifyingGlass, ArrowBendDownLeft, Compass } from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { Modal } from '@/components/Modal';
import { AdminNavSection } from '@/config/adminNav';
import { isFeatureEnabled } from '@/config/features';
import { useTour } from '@/components/tours/tourContext';
import { TourId } from '@/components/tours/tourTypes';

interface AdminQuickSearchProps {
    isOpen: boolean;
    onClose: () => void;
    sections: AdminNavSection[];
    returnFocusTo?: React.RefObject<HTMLElement>;
}

interface QuickSearchEntry {
    key: string;
    label: string;
    icon: React.ReactNode;
    iconFilled: React.ReactNode;
    path?: string;
    tourId?: TourId;
}

interface QuickSearchGroup {
    title: string;
    items: QuickSearchEntry[];
}

export function AdminQuickSearch({
    isOpen,
    onClose,
    sections,
    returnFocusTo,
}: AdminQuickSearchProps) {
    const { i18n } = useTranslation();
    const tTours = useMemo(() => i18n.getFixedT('en', 'tours'), [i18n]);
    const { startTour } = useTour();
    const navigate = useNavigate();
    const inputId = useId();
    const listboxId = useId();

    const [query, setQuery] = useState('');
    const [activeIndex, setActiveIndex] = useState(0);

    const inputRef = useRef<HTMLInputElement>(null);
    const previousFocusRef = useRef<HTMLElement | null>(null);
    const didNavigateRef = useRef(false);
    const optionRefs = useRef<Map<string, HTMLButtonElement>>(new Map());

    const allGroups = useMemo<QuickSearchGroup[]>(() => {
        const navGroups: QuickSearchGroup[] = sections.map((section) => ({
            title: section.title || 'Navigation',
            items: section.items.map((item) => ({
                key: item.key,
                label: item.label,
                icon: item.icon,
                iconFilled: item.iconFilled,
                path: item.path,
            })),
        }));

        if (!isFeatureEnabled('guidedTours')) {
            return navGroups;
        }

        const tourGroup: QuickSearchGroup = {
            title: tTours('menu.quickSearchGroup'),
            items: [
                {
                    key: 'tour-admin-basics',
                    label: tTours('menu.quickSearchAdminBasics'),
                    icon: <Compass className="w-5 h-5" />,
                    iconFilled: <Compass className="w-5 h-5" weight="fill" />,
                    tourId: 'admin-basics',
                },
                {
                    key: 'tour-run-tournament',
                    label: tTours('menu.quickSearchRunTournament'),
                    icon: <Compass className="w-5 h-5" />,
                    iconFilled: <Compass className="w-5 h-5" weight="fill" />,
                    tourId: 'run-tournament',
                },
            ],
        };

        return [...navGroups, tourGroup];
    }, [sections, tTours]);

    const filteredSections = useMemo(() => {
        const trimmed = query.trim().toLowerCase();
        if (!trimmed) return allGroups;

        return allGroups
            .map((section) => ({
                ...section,
                items: section.items.filter((item) =>
                    item.label.toLowerCase().includes(trimmed)
                ),
            }))
            .filter((section) => section.items.length > 0);
    }, [allGroups, query]);

    const flatItems = useMemo<QuickSearchEntry[]>(() => {
        const result: QuickSearchEntry[] = [];
        for (const section of filteredSections) {
            for (const item of section.items) {
                result.push(item);
            }
        }
        return result;
    }, [filteredSections]);

    // Reset state and focus input when opened; restore focus when closed without navigation
    useEffect(() => {
        if (isOpen) {
            previousFocusRef.current =
                document.activeElement instanceof HTMLElement
                    ? document.activeElement
                    : null;
            didNavigateRef.current = false;
            setQuery('');
            setActiveIndex(0);

            const frame = window.requestAnimationFrame(() => {
                inputRef.current?.focus();
            });
            return () => window.cancelAnimationFrame(frame);
        }

        if (!didNavigateRef.current) {
            const target = previousFocusRef.current ?? returnFocusTo?.current ?? null;
            if (target && document.contains(target)) {
                target.focus();
            }
        }
        previousFocusRef.current = null;
        return undefined;
    }, [isOpen, returnFocusTo]);

    // Keep activeIndex in bounds when the filtered list changes
    useEffect(() => {
        setActiveIndex(0);
    }, [query]);

    const clampedActiveIndex =
        flatItems.length === 0 ? -1 : Math.min(activeIndex, flatItems.length - 1);
    const activeEntry =
        clampedActiveIndex >= 0 ? flatItems[clampedActiveIndex] : null;
    const activeOptionId = activeEntry
        ? `${listboxId}-opt-${activeEntry.key}`
        : undefined;

    // Keep the highlighted option scrolled into view
    useEffect(() => {
        if (!isOpen || !activeEntry) return;
        const el = optionRefs.current.get(activeEntry.key);
        el?.scrollIntoView({ block: 'nearest' });
    }, [isOpen, activeEntry]);

    const handleSelect = (entry: QuickSearchEntry) => {
        didNavigateRef.current = true;
        onClose();
        if (entry.tourId) {
            startTour(entry.tourId);
        } else if (entry.path) {
            navigate(entry.path);
        }
    };

    const handleInputKeyDown = (event: React.KeyboardEvent<HTMLInputElement>) => {
        if (flatItems.length === 0) return;

        if (event.key === 'ArrowDown') {
            event.preventDefault();
            setActiveIndex((prev) => (prev + 1) % flatItems.length);
        } else if (event.key === 'ArrowUp') {
            event.preventDefault();
            setActiveIndex((prev) => (prev - 1 + flatItems.length) % flatItems.length);
        } else if (event.key === 'Enter' && activeEntry) {
            event.preventDefault();
            handleSelect(activeEntry);
        }
    };

    const indexByKey = useMemo(() => {
        const map = new Map<string, number>();
        flatItems.forEach((entry, idx) => map.set(entry.key, idx));
        return map;
    }, [flatItems]);

    return (
        <Modal
            isOpen={isOpen}
            onClose={onClose}
            size="sm"
            surface="float"
            ariaLabel="Quick search"
        >
            <div className="flex flex-col max-h-[70vh]">
                {/* Search Input */}
                <div className="flex items-center gap-3 px-4 py-3.5 border-b border-line-subtle rounded-t-[20px] focus-within:outline focus-within:outline-2 focus-within:outline-transparent focus-within:border-b-navy dark:focus-within:border-b-navy-tint focus-within:ring-2 focus-within:ring-inset focus-within:ring-navy dark:focus-within:ring-navy-tint">
                    <MagnifyingGlass
                        className="w-5 h-5 text-content-tertiary shrink-0"
                        aria-hidden="true"
                    />
                    <label htmlFor={inputId} className="sr-only">
                        Search navigation
                    </label>
                    <input
                        enterKeyHint="search"
                        id={inputId}
                        ref={inputRef}
                        type="text"
                        role="combobox"
                        aria-expanded={true}
                        aria-controls={listboxId}
                        aria-autocomplete="list"
                        aria-activedescendant={activeOptionId}
                        value={query}
                        onChange={(e) => setQuery(e.target.value)}
                        onKeyDown={handleInputKeyDown}
                        placeholder="Jump to a page…"
                        className="focus-plain flex-1 bg-transparent text-sm text-content-primary placeholder:text-content-tertiary"
                    />
                    <kbd className="hidden sm:inline-flex items-center px-1.5 py-0.5 text-xs font-medium text-content-tertiary bg-surface-sunken border border-line-subtle rounded-md">
                        Esc
                    </kbd>
                </div>

                {/* Results Listbox */}
                <div
                    id={listboxId}
                    role="listbox"
                    aria-label="Navigation items"
                    className="overflow-y-auto custom-scrollbar p-2 space-y-3"
                >
                    {filteredSections.length === 0 ? (
                        <div className="py-8 px-4 text-center text-sm text-content-secondary">
                            No matching menu items
                        </div>
                    ) : (
                        filteredSections.map((section, sectionIndex) => {
                            const sectionTitle = section.title || 'Navigation';
                            const groupLabelId = `${listboxId}-group-${sectionIndex}`;

                            return (
                                <div
                                    key={section.title || sectionIndex}
                                    role="group"
                                    aria-labelledby={groupLabelId}
                                    className="space-y-0.5"
                                >
                                    <div
                                        id={groupLabelId}
                                        role="presentation"
                                        className="px-3 pt-1 pb-1 text-xs font-semibold uppercase tracking-wider text-content-tertiary"
                                    >
                                        {sectionTitle}
                                    </div>
                                    {section.items.map((item) => {
                                        const itemIndex = indexByKey.get(item.key) ?? -1;
                                        const isHighlighted = itemIndex === clampedActiveIndex;
                                        const optionId = `${listboxId}-opt-${item.key}`;

                                        return (
                                            <button
                                                key={item.key}
                                                ref={(node) => {
                                                    if (node) {
                                                        optionRefs.current.set(item.key, node);
                                                    } else {
                                                        optionRefs.current.delete(item.key);
                                                    }
                                                }}
                                                id={optionId}
                                                type="button"
                                                role="option"
                                                tabIndex={-1}
                                                aria-selected={isHighlighted}
                                                onClick={() => handleSelect(item)}
                                                onMouseEnter={() => {
                                                    if (itemIndex >= 0) {
                                                        setActiveIndex(itemIndex);
                                                    }
                                                }}
                                                className={clsx(
                                                    'w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-xl text-left text-sm transition-colors',
                                                    isHighlighted
                                                        ? 'bg-navy/10 dark:bg-white/12 text-navy dark:text-white font-medium'
                                                        : 'text-content-primary [@media(hover:hover)]:hover:bg-black/4 dark:[@media(hover:hover)]:hover:bg-white/6'
                                                )}
                                            >
                                                <span className="flex items-center gap-3 min-w-0">
                                                    <span
                                                        className={clsx(
                                                            'shrink-0',
                                                            isHighlighted
                                                                ? 'text-navy dark:text-white'
                                                                : 'text-content-secondary'
                                                        )}
                                                        aria-hidden="true"
                                                    >
                                                        {isHighlighted ? item.iconFilled : item.icon}
                                                    </span>
                                                    <span className="truncate">{item.label}</span>
                                                </span>
                                                {isHighlighted && (
                                                    <ArrowBendDownLeft
                                                        className="w-4 h-4 shrink-0 text-content-tertiary"
                                                        aria-hidden="true"
                                                    />
                                                )}
                                            </button>
                                        );
                                    })}
                                </div>
                            );
                        })
                    )}
                </div>

                {/* Keyboard Hint Footer */}
                <div className="flex items-center justify-between gap-4 px-4 py-2.5 border-t border-line-subtle text-xs text-content-tertiary">
                    <span className="flex items-center gap-2">
                        <span>↑↓ Navigate</span>
                        <span aria-hidden="true">·</span>
                        <span>↵ Open</span>
                    </span>
                    <span>Esc Close</span>
                </div>
            </div>
        </Modal>
    );
}
