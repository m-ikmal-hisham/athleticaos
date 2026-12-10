import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';

import enCommon from './locales/en/common.json';
import enHome from './locales/en/home.json';
import enLegal from './locales/en/legal.json';
import enDataRequests from './locales/en/dataRequests.json';
import enAdmin from './locales/en/admin.json';
import enJourney from './locales/en/journey.json';
import enOrganisations from './locales/en/organisations.json';
import enProfile from './locales/en/profile.json';
import enCalendar from './locales/en/calendar.json';
import enAuth from './locales/en/auth.json';
import enTournament from './locales/en/tournament.json';
import enMatch from './locales/en/match.json';
import enTeams from './locales/en/teams.json';
import enPlayers from './locales/en/players.json';
import enContact from './locales/en/contact.json';
import enMedia from './locales/en/media.json';
import enCertificates from './locales/en/certificates.json';
import enTours from './locales/en/tours.json';

export type AppLanguage = 'en' | 'ms';

export const STORAGE_KEY = 'athos-lang';

export function getDetectedLanguage(): AppLanguage {
    try {
        const stored = localStorage.getItem(STORAGE_KEY);
        if (stored === 'ms' || stored === 'en') {
            return stored;
        }
    } catch {
        // localStorage unavailable
    }

    if (typeof navigator !== 'undefined') {
        const languages = navigator.languages ?? [navigator.language];
        for (const lang of languages) {
            if (lang && lang.toLowerCase().startsWith('ms')) {
                return 'ms';
            }
        }
    }

    return 'en';
}

let msResourcesLoaded = false;

type Namespaces = Record<
    | 'common'
    | 'home'
    | 'legal'
    | 'dataRequests'
    | 'admin'
    | 'journey'
    | 'organisations'
    | 'profile'
    | 'calendar'
    | 'auth'
    | 'tournament'
    | 'match'
    | 'teams'
    | 'players'
    | 'contact'
    | 'media'
    | 'certificates'
    | 'tours',
    Record<string, unknown>
>;

async function importMsResources(): Promise<Namespaces> {
    const [
        msCommon,
        msHome,
        msLegal,
        msDataRequests,
        msAdmin,
        msJourney,
        msOrganisations,
        msProfile,
        msCalendar,
        msAuth,
        msTournament,
        msMatch,
        msTeams,
        msPlayers,
        msContact,
        msMedia,
        msCertificates,
        msTours,
    ] = await Promise.all([
        import('./locales/ms/common.json'),
        import('./locales/ms/home.json'),
        import('./locales/ms/legal.json'),
        import('./locales/ms/dataRequests.json'),
        import('./locales/ms/admin.json'),
        import('./locales/ms/journey.json'),
        import('./locales/ms/organisations.json'),
        import('./locales/ms/profile.json'),
        import('./locales/ms/calendar.json'),
        import('./locales/ms/auth.json'),
        import('./locales/ms/tournament.json'),
        import('./locales/ms/match.json'),
        import('./locales/ms/teams.json'),
        import('./locales/ms/players.json'),
        import('./locales/ms/contact.json'),
        import('./locales/ms/media.json'),
        import('./locales/ms/certificates.json'),
        // Kept for when the admin shell is translated; admin tour UI currently pins to English.
        import('./locales/ms/tours.json'),
    ]);
    return {
        common: msCommon.default,
        home: msHome.default,
        legal: msLegal.default,
        dataRequests: msDataRequests.default,
        admin: msAdmin.default,
        journey: msJourney.default,
        organisations: msOrganisations.default,
        profile: msProfile.default,
        calendar: msCalendar.default,
        auth: msAuth.default,
        tournament: msTournament.default,
        match: msMatch.default,
        teams: msTeams.default,
        players: msPlayers.default,
        contact: msContact.default,
        media: msMedia.default,
        certificates: msCertificates.default,
        tours: msTours.default,
    };
}

/** Adds the BM bundle to an already-initialised i18n (runtime switch to BM). */
export async function loadMsResources(): Promise<void> {
    if (msResourcesLoaded) return;
    const ms = await importMsResources();
    (Object.keys(ms) as (keyof Namespaces)[]).forEach((ns) => {
        i18n.addResourceBundle('ms', ns, ms[ns], true, true);
    });
    msResourcesLoaded = true;
}

export async function changeLanguage(lang: AppLanguage): Promise<void> {
    if (lang === 'ms') {
        await loadMsResources();
    }
    await i18n.changeLanguage(lang);
}

export async function initI18n(): Promise<typeof i18n> {
    const initialLang = getDetectedLanguage();

    // addResourceBundle only works after init, so a BM first visit passes the BM bundle into init
    let msInitial: Namespaces | null = null;
    if (initialLang === 'ms') {
        try {
            msInitial = await importMsResources();
        } catch {
            // BM chunk failed to load: start in English rather than not rendering at all
            msInitial = null;
        }
    }

    await i18n.use(initReactI18next).init({
        lng: msInitial || initialLang === 'en' ? initialLang : 'en',
        fallbackLng: 'en',
        supportedLngs: ['en', 'ms'],
        load: 'languageOnly',
        defaultNS: 'common',
        ns: [
            'common',
            'home',
            'legal',
            'dataRequests',
            'admin',
            'journey',
            'organisations',
            'profile',
            'calendar',
            'auth',
            'tournament',
            'match',
            'teams',
            'players',
            'contact',
            'media',
            'certificates',
            'tours',
        ],
        resources: {
            en: {
                common: enCommon,
                home: enHome,
                legal: enLegal,
                dataRequests: enDataRequests,
                admin: enAdmin,
                journey: enJourney,
                organisations: enOrganisations,
                profile: enProfile,
                calendar: enCalendar,
                auth: enAuth,
                tournament: enTournament,
                match: enMatch,
                teams: enTeams,
                players: enPlayers,
                contact: enContact,
                media: enMedia,
                certificates: enCertificates,
                tours: enTours,
            },
            ...(msInitial ? { ms: msInitial } : {}),
        },
        interpolation: {
            escapeValue: false,
        },
        react: {
            useSuspense: false,
        },
    });

    if (msInitial) msResourcesLoaded = true;

    if (typeof document !== 'undefined') {
        document.documentElement.lang = i18n.language === 'ms' ? 'ms' : 'en';
    }

    i18n.on('languageChanged', (lng: string) => {
        const normalized: AppLanguage = lng.startsWith('ms') ? 'ms' : 'en';
        if (typeof document !== 'undefined') {
            document.documentElement.lang = normalized;
        }
        try {
            localStorage.setItem(STORAGE_KEY, normalized);
        } catch {
            // localStorage unavailable
        }
    });

    return i18n;
}

export default i18n;
