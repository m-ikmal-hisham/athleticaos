import { VisitorTourProgress } from './tourTypes';

/** Visitor tour progress: one localStorage record, no user id, no cookies, no network. */
const STORAGE_KEY = 'athos-visitor-tour';

export function createEmptyVisitorTourProgress(): VisitorTourProgress {
    return { completed: false, dismissedChip: false, version: 1 };
}

export function readVisitorTourProgress(): VisitorTourProgress {
    if (typeof window === 'undefined') return createEmptyVisitorTourProgress();
    try {
        const raw = window.localStorage.getItem(STORAGE_KEY);
        if (!raw) return createEmptyVisitorTourProgress();
        const parsed = JSON.parse(raw) as Partial<VisitorTourProgress>;
        return {
            completed: Boolean(parsed.completed),
            dismissedChip: Boolean(parsed.dismissedChip),
            version: 1,
        };
    } catch {
        return createEmptyVisitorTourProgress();
    }
}

export function writeVisitorTourProgress(progress: VisitorTourProgress): void {
    if (typeof window === 'undefined') return;
    try {
        window.localStorage.setItem(STORAGE_KEY, JSON.stringify(progress));
    } catch {
        // Safari private mode or storage quota exceeded
    }
}

/** Pages where the first-visit chip never appears (sign-in flows, legal, certificates, journey). */
const CHIP_EXCLUDED_PATHS = [
    '/login',
    '/signup',
    '/forgot-password',
    '/reset-password',
    '/accept-invite',
    '/privacy',
    '/terms',
    '/data-requests',
    '/certificates',
    '/journey',
];

export function isVisitorChipExcludedPath(pathname: string): boolean {
    return CHIP_EXCLUDED_PATHS.some((p) => pathname === p || pathname.startsWith(`${p}/`));
}
