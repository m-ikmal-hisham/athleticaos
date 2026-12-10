import { TourProgress } from './tourTypes';

const STORAGE_PREFIX = 'athos-tours:';

function getKey(userId: string): string {
    return `${STORAGE_PREFIX}${userId}`;
}

export function createEmptyTourProgress(): TourProgress {
    return {
        completed: [],
        dismissedWelcome: false,
        version: 1,
    };
}

export function readTourProgress(userId: string | undefined): TourProgress {
    if (!userId || typeof window === 'undefined') {
        return createEmptyTourProgress();
    }
    try {
        const raw = window.localStorage.getItem(getKey(userId));
        if (!raw) return createEmptyTourProgress();
        const parsed = JSON.parse(raw) as Partial<TourProgress>;
        const completed = Array.isArray(parsed.completed)
            ? parsed.completed.filter((id): id is string => typeof id === 'string')
            : [];
        return {
            completed,
            dismissedWelcome: Boolean(parsed.dismissedWelcome),
            version: 1,
        };
    } catch {
        return createEmptyTourProgress();
    }
}

export function writeTourProgress(userId: string | undefined, progress: TourProgress): void {
    if (!userId || typeof window === 'undefined') return;
    try {
        window.localStorage.setItem(getKey(userId), JSON.stringify(progress));
    } catch {
        // Safari private mode or storage quota exceeded
    }
}
