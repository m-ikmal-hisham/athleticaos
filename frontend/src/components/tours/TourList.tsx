import { CaretRight, CheckCircle, Compass } from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { useTranslation } from 'react-i18next';
import { GUIDED_TOURS } from './definitions';
import { useTour } from './tourContext';
import { TourId } from './tourTypes';

interface TourListProps {
    variant?: 'popup' | 'page';
    onSelect?: () => void;
}

function TourTipsSwitch({
    checked,
    onChange,
    label,
}: {
    checked: boolean;
    onChange: (next: boolean) => void;
    label: string;
}) {
    return (
        <button
            type="button"
            role="switch"
            aria-checked={checked}
            aria-label={label}
            onClick={() => onChange(!checked)}
            className="inline-flex min-h-[44px] min-w-[44px] shrink-0 items-center justify-end rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
        >
            <span
                aria-hidden="true"
                className={clsx(
                    'relative inline-flex h-6 w-11 items-center rounded-full border border-transparent transition-colors',
                    checked ? 'bg-navy' : 'bg-black/24 dark:bg-white/28'
                )}
            >
                <span
                    className={clsx(
                        'pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow-sm motion-safe:transition-transform motion-safe:duration-150 motion-reduce:transition-none',
                        checked ? 'translate-x-5' : 'translate-x-1'
                    )}
                />
            </span>
        </button>
    );
}

export function TourList({ variant = 'page', onSelect }: TourListProps) {
    const { i18n } = useTranslation();
    const t = i18n.getFixedT('en', 'tours');
    const { startTour, completedTourIds, showTourTips, setShowTourTips } = useTour();

    const handleSelect = (tourId: TourId) => {
        onSelect?.();
        startTour(tourId);
    };

    const tipsLabel = t('menu.showTips');

    if (variant === 'popup') {
        return (
            <div className="divide-y divide-black/10 dark:divide-white/10 bg-black/4 dark:bg-white/4">
                {GUIDED_TOURS.map((tour) => {
                    const isCompleted = completedTourIds.includes(tour.id);
                    return (
                        <button
                            key={tour.id}
                            type="button"
                            onClick={() => handleSelect(tour.id)}
                            className="w-full flex items-center justify-between pl-11 pr-3.5 py-3 hover:bg-black/5 dark:hover:bg-white/5 transition-colors text-left text-black dark:text-white"
                        >
                            <span className="text-sm font-medium">
                                {t(tour.titleKey)}
                            </span>
                            {isCompleted && (
                                <span className="inline-flex items-center gap-1 text-xs font-medium text-navy dark:text-navy-tint shrink-0">
                                    <CheckCircle
                                        className="w-4 h-4"
                                        weight="fill"
                                        aria-hidden="true"
                                    />
                                    <span className="sr-only">
                                        {t('menu.completed')}
                                    </span>
                                </span>
                            )}
                        </button>
                    );
                })}
                <div className="flex items-center justify-between gap-3 pl-11 pr-3.5 py-2.5 text-black dark:text-white">
                    <span className="text-xs font-medium text-black/72 dark:text-white/72">
                        {tipsLabel}
                    </span>
                    <TourTipsSwitch
                        checked={showTourTips}
                        onChange={setShowTourTips}
                        label={tipsLabel}
                    />
                </div>
            </div>
        );
    }

    return (
        <div className="bg-surface-card border border-line-subtle rounded-2xl overflow-hidden divide-y divide-line-subtle shadow-sm">
            {GUIDED_TOURS.map((tour) => {
                const isCompleted = completedTourIds.includes(tour.id);
                return (
                    <button
                        key={tour.id}
                        type="button"
                        onClick={() => handleSelect(tour.id)}
                        className="w-full flex items-center justify-between min-h-[48px] px-4 py-3 text-left text-content-primary hover:bg-surface-sunken transition-colors group focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
                    >
                        <div className="flex items-center gap-3 min-w-0">
                            <Compass
                                size={20}
                                className="shrink-0 text-content-secondary group-hover:text-navy dark:group-hover:text-navy-tint transition-colors"
                                aria-hidden="true"
                            />
                            <span className="text-sm font-medium truncate">
                                {t(tour.titleKey)}
                            </span>
                        </div>
                        <div className="flex items-center gap-2 shrink-0">
                            {isCompleted && (
                                <span className="inline-flex items-center text-navy dark:text-navy-tint">
                                    <CheckCircle
                                        size={18}
                                        weight="fill"
                                        aria-hidden="true"
                                    />
                                    <span className="sr-only">
                                        {t('menu.completed')}
                                    </span>
                                </span>
                            )}
                            <CaretRight
                                size={16}
                                weight="bold"
                                className="text-content-tertiary group-hover:text-content-secondary transition-colors"
                                aria-hidden="true"
                            />
                        </div>
                    </button>
                );
            })}
            <div className="flex items-center justify-between gap-3 min-h-[48px] px-4 py-2.5">
                <span className="text-sm font-medium text-content-primary">
                    {tipsLabel}
                </span>
                <TourTipsSwitch
                    checked={showTourTips}
                    onChange={setShowTourTips}
                    label={tipsLabel}
                />
            </div>
        </div>
    );
}
