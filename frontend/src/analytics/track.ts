import { matchPath } from 'react-router-dom';
import { isFeatureEnabled } from '@/config/features';
import i18n from '@/i18n';

type DeviceKind = 'phone' | 'tablet' | 'desktop';
type LangCode = 'en' | 'ms';
type EntityType = 'tournament' | 'team' | 'player' | 'organisation' | 'match';

interface RouteMatchSpec {
    pattern: string;
    pageType: string;
    entityType?: EntityType;
    entityParam?: string;
}

interface PageViewPayload {
    pageType: string;
    entityType: EntityType | null;
    entityRef: string | null;
    routeTemplate: string;
    lang: LangCode;
    device: DeviceKind;
    referrerHost: string | null;
}

const PUBLIC_ROUTE_SPECS: readonly RouteMatchSpec[] = [
    { pattern: '/', pageType: 'home' },
    { pattern: '/tournaments', pageType: 'tournaments' },
    { pattern: '/tournaments/:id', pageType: 'tournament_detail', entityType: 'tournament', entityParam: 'id' },
    { pattern: '/matches/:matchId', pageType: 'match_center', entityType: 'match', entityParam: 'matchId' },
    { pattern: '/media/matches/:matchId', pageType: 'media_match', entityType: 'match', entityParam: 'matchId' },
    { pattern: '/teams', pageType: 'teams' },
    { pattern: '/teams/:id', pageType: 'team_detail', entityType: 'team', entityParam: 'id' },
    { pattern: '/players', pageType: 'players' },
    { pattern: '/players/:id', pageType: 'player_detail', entityType: 'player', entityParam: 'id' },
    { pattern: '/organisations', pageType: 'organisations' },
    { pattern: '/organisations/:slug', pageType: 'organisation_detail', entityType: 'organisation', entityParam: 'slug' },
    // Certificate verification codes identify individuals and are never sent as entityRef.
    { pattern: '/certificates/:code', pageType: 'certificate_verify' },
    { pattern: '/how-it-works', pageType: 'how_it_works' },
    { pattern: '/journey', pageType: 'journey' },
    { pattern: '/partners', pageType: 'partners' },
    { pattern: '/contact', pageType: 'contact' },
    { pattern: '/privacy', pageType: 'privacy' },
    { pattern: '/terms', pageType: 'terms' },
    { pattern: '/data-requests', pageType: 'data_requests' },
];

const DEDUP_WINDOW_MS = 2_000;
const ENTITY_REF_REGEX = /^[A-Za-z0-9._-]{1,160}$/;

let initialReferrerConsumed = false;
let lastTrackedPath: string | null = null;
let lastTrackedAtMs = 0;

function isPrivacySignalActive(): boolean {
    if (typeof navigator === 'undefined') {
        return false;
    }
    const nav = navigator as Navigator & {
        globalPrivacyControl?: boolean;
        msDoNotTrack?: string;
    };
    if (nav.globalPrivacyControl === true) {
        return true;
    }
    if (nav.doNotTrack === '1' || nav.msDoNotTrack === '1') {
        return true;
    }
    if (typeof window !== 'undefined') {
        const win = window as Window & { doNotTrack?: string };
        if (win.doNotTrack === '1') {
            return true;
        }
    }
    return false;
}

function getDeviceKind(): DeviceKind {
    if (typeof window === 'undefined') {
        return 'desktop';
    }
    const width = window.innerWidth;
    if (width < 640) {
        return 'phone';
    }
    if (width < 1024) {
        return 'tablet';
    }
    return 'desktop';
}

function getCurrentLang(): LangCode {
    const lng = i18n.language;
    return lng && lng.toLowerCase().startsWith('ms') ? 'ms' : 'en';
}

function isOwnDomain(hostname: string): boolean {
    if (typeof window !== 'undefined') {
        const currentHost = window.location.hostname.toLowerCase();
        if (hostname === currentHost) {
            return true;
        }
    }
    return (
        hostname === 'athleticaos.com' ||
        hostname.endsWith('.athleticaos.com') ||
        hostname === 'localhost' ||
        hostname === '127.0.0.1'
    );
}

function consumeInitialExternalReferrerHost(): string | null {
    if (initialReferrerConsumed) {
        return null;
    }
    initialReferrerConsumed = true;

    if (typeof document === 'undefined' || !document.referrer) {
        return null;
    }
    try {
        const url = new URL(document.referrer);
        if (url.protocol !== 'http:' && url.protocol !== 'https:') {
            return null;
        }
        const host = url.hostname.toLowerCase();
        if (!host || isOwnDomain(host)) {
            return null;
        }
        return host;
    } catch {
        return null;
    }
}

function normalizePathname(pathname: string): string {
    if (!pathname) {
        return '/';
    }
    if (pathname.length > 1 && pathname.endsWith('/')) {
        return pathname.slice(0, -1);
    }
    return pathname;
}

function matchPublicRoute(pathname: string): {
    pageType: string;
    routeTemplate: string;
    entityType: EntityType | null;
    entityRef: string | null;
} | null {
    for (const spec of PUBLIC_ROUTE_SPECS) {
        const match = matchPath({ path: spec.pattern, end: true }, pathname);
        if (!match) {
            continue;
        }
        let entityType: EntityType | null = null;
        let entityRef: string | null = null;
        if (spec.entityType && spec.entityParam) {
            const rawParam = match.params[spec.entityParam];
            if (rawParam && ENTITY_REF_REGEX.test(rawParam)) {
                entityType = spec.entityType;
                entityRef = rawParam;
            }
        }
        return {
            pageType: spec.pageType,
            routeTemplate: spec.pattern,
            entityType,
            entityRef,
        };
    }
    return null;
}

function sendBeaconPayload(payload: PageViewPayload): void {
    const apiBase = import.meta.env.VITE_API_URL || '';
    const url = `${apiBase}/api/public/analytics/pv`;
    const body = JSON.stringify(payload);

    try {
        if (typeof navigator !== 'undefined' && typeof navigator.sendBeacon === 'function') {
            const blob = new Blob([body], { type: 'text/plain;charset=UTF-8' });
            if (navigator.sendBeacon(url, blob)) {
                return;
            }
        }
    } catch {
        // Fall through to fetch keepalive
    }

    if (typeof fetch === 'function') {
        void fetch(url, {
            method: 'POST',
            body,
            headers: { 'Content-Type': 'text/plain;charset=UTF-8' },
            keepalive: true,
            credentials: 'omit',
        }).catch(() => {
            // Best-effort analytics; never surface network errors to visitors
        });
    }
}

/**
 * Records a single cookie-less public page view when the `visitorAnalytics` feature flag is enabled
 * and the browser has not opted out via GPC or DNT.
 */
export function trackPublicPageView(pathname: string): void {
    if (!isFeatureEnabled('visitorAnalytics')) {
        return;
    }
    if (isPrivacySignalActive()) {
        return;
    }

    const normalized = normalizePathname(pathname);
    const matched = matchPublicRoute(normalized);
    if (!matched) {
        return;
    }

    const now = Date.now();
    if (lastTrackedPath === normalized && now - lastTrackedAtMs < DEDUP_WINDOW_MS) {
        return;
    }
    lastTrackedPath = normalized;
    lastTrackedAtMs = now;

    const payload: PageViewPayload = {
        pageType: matched.pageType,
        entityType: matched.entityType,
        entityRef: matched.entityRef,
        routeTemplate: matched.routeTemplate,
        lang: getCurrentLang(),
        device: getDeviceKind(),
        referrerHost: consumeInitialExternalReferrerHost(),
    };

    sendBeaconPayload(payload);
}
