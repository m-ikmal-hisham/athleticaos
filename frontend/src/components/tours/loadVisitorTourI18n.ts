import i18n, { AppLanguage } from '@/i18n';

/**
 * Loads the 'visitorTour' namespace on demand. Each language is its own dynamic import, so
 * neither JSON file is in the entry chunk and BM text is only fetched when BM is in use.
 */
const LOADERS: Record<AppLanguage, () => Promise<{ default: Record<string, unknown> }>> = {
    en: () => import('@/i18n/locales/en/visitorTour.json'),
    ms: () => import('@/i18n/locales/ms/visitorTour.json'),
};

export const VISITOR_TOUR_NS = 'visitorTour';

export async function loadVisitorTourI18n(lang: AppLanguage): Promise<void> {
    if (i18n.hasResourceBundle(lang, VISITOR_TOUR_NS)) return;
    const mod = await LOADERS[lang]();
    i18n.addResourceBundle(lang, VISITOR_TOUR_NS, mod.default, true, true);
}
