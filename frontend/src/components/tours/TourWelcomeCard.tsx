import { useTranslation } from 'react-i18next';
import { Compass } from '@phosphor-icons/react';
import { Button } from '@/components/Button';
import { useTour } from './tourContext';

export function TourWelcomeCard() {
    const { i18n } = useTranslation();
    const t = i18n.getFixedT('en', 'tours');
    const {
        shouldShowWelcome,
        startTour,
        dismissWelcomeSession,
        dismissWelcomeForever,
    } = useTour();

    if (!shouldShowWelcome) return null;

    return (
        <aside
            role="region"
            aria-label={t('welcome.regionLabel')}
            className="admin-sidebar-glass fixed z-30 left-4 right-4 max-w-[360px] mx-auto bottom-[var(--admin-bottom-chrome,92px)] lg:left-auto lg:right-6 lg:bottom-6 lg:mx-0 lg:w-[340px] rounded-[20px] p-4 text-content-primary"
        >
            <div className="flex items-start gap-3">
                <div
                    aria-hidden="true"
                    className="w-9 h-9 rounded-xl bg-navy/10 dark:bg-white/12 text-navy dark:text-navy-tint flex items-center justify-center shrink-0"
                >
                    <Compass className="w-5 h-5" />
                </div>
                <div className="min-w-0 flex-1">
                    <h2 className="text-sm font-semibold text-content-primary leading-snug">
                        {t('welcome.title')}
                    </h2>
                    <p className="mt-1 text-xs text-content-secondary leading-relaxed">
                        {t('welcome.body')}
                    </p>
                </div>
            </div>

            <div className="mt-4 flex flex-wrap items-center justify-between gap-2">
                <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={dismissWelcomeForever}
                    className="px-2 text-content-secondary"
                >
                    {t('welcome.dontShowAgain')}
                </Button>

                <div className="flex items-center gap-2 shrink-0">
                    <Button
                        type="button"
                        variant="secondary"
                        size="sm"
                        onClick={dismissWelcomeSession}
                    >
                        {t('welcome.later')}
                    </Button>
                    <Button
                        type="button"
                        variant="primary"
                        size="sm"
                        onClick={() => startTour('admin-basics')}
                    >
                        {t('welcome.start')}
                    </Button>
                </div>
            </div>
        </aside>
    );
}
