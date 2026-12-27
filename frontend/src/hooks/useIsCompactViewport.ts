import { useEffect, useState } from 'react';

// Phones: below the Tailwind sm breakpoint (640px).
const COMPACT_QUERY = '(max-width: 639px)';

const matchesCompact = () =>
    typeof window !== 'undefined' && typeof window.matchMedia === 'function'
        ? window.matchMedia(COMPACT_QUERY).matches
        : false;

/** True while the viewport is narrower than 640px; follows resizes and rotation. */
export function useIsCompactViewport(): boolean {
    const [isCompact, setIsCompact] = useState(matchesCompact);

    useEffect(() => {
        if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
        const mq = window.matchMedia(COMPACT_QUERY);
        const onChange = (e: MediaQueryListEvent) => setIsCompact(e.matches);
        setIsCompact(mq.matches);
        mq.addEventListener('change', onChange);
        return () => mq.removeEventListener('change', onChange);
    }, []);

    return isCompact;
}
