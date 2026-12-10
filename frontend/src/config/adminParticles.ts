import { useEffect, useState } from 'react';
import { isFeatureEnabled } from '@/config/features';

interface NavigatorWithHints extends Navigator {
    connection?: {
        saveData?: boolean;
    };
    deviceMemory?: number;
}

const GATING_MEDIA_QUERIES = [
    '(prefers-reduced-motion: reduce)',
    '(prefers-contrast: more)',
    '(forced-colors: active)',
    'print',
] as const;

/**
 * Match detail, edit, and create routes pause particle animation to keep
 * scoring and form screens calm. The /dashboard/matches list keeps running.
 */
export function isAdminParticlesBusyRoute(pathname: string): boolean {
    return /^\/dashboard\/matches\/[^/]+/.test(pathname);
}

/**
 * Checks whether the Canvas 2D admin particle layer is allowed to load.
 * Does not probe WebGL.
 */
export function isAdminParticlesAllowed(search?: string): boolean {
    if (typeof window === 'undefined') {
        return false;
    }

    if (!isFeatureEnabled('adminParticles')) {
        return false;
    }

    try {
        const params = new URLSearchParams(search ?? window.location.search);
        if (params.get('bg') === 'off') {
            return false;
        }
    } catch {
        // Ignore URL parsing errors
    }

    for (const query of GATING_MEDIA_QUERIES) {
        if (window.matchMedia(query).matches) {
            return false;
        }
    }

    const nav = navigator as NavigatorWithHints;
    if (nav.connection?.saveData === true) {
        return false;
    }

    if (typeof nav.hardwareConcurrency === 'number' && nav.hardwareConcurrency <= 2) {
        return false;
    }

    if (typeof nav.deviceMemory === 'number' && nav.deviceMemory <= 2) {
        return false;
    }

    return true;
}

/**
 * Reactive gate for admin particles. Attaches no listeners when the feature flag is off.
 */
export function useAdminParticlesEnabled(search: string): boolean {
    const flagEnabled = isFeatureEnabled('adminParticles');
    const [allowed, setAllowed] = useState(() =>
        flagEnabled ? isAdminParticlesAllowed(search) : false
    );

    useEffect(() => {
        if (!flagEnabled || typeof window === 'undefined') {
            setAllowed(false);
            return;
        }

        const update = () => setAllowed(isAdminParticlesAllowed(search));
        update();

        const queries = GATING_MEDIA_QUERIES.map((q) => window.matchMedia(q));
        for (const mq of queries) {
            mq.addEventListener('change', update);
        }

        return () => {
            for (const mq of queries) {
                mq.removeEventListener('change', update);
            }
        };
    }, [flagEnabled, search]);

    return allowed;
}
