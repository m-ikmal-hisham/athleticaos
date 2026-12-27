export interface ActivitySummaryParams {
    shownCount: number;
    loadedCount: number;
    totalCount: number;
    hasSearch: boolean;
}

export function formatActivitySummary({
    shownCount,
    loadedCount,
    totalCount,
    hasSearch,
}: ActivitySummaryParams): string {
    if (hasSearch) {
        const loadedLabel = loadedCount === 1 ? 'entry' : 'entries';
        const matchVerb = shownCount === 1 ? 'matches' : 'match';
        return `${shownCount} of the latest ${loadedCount} ${loadedLabel} ${matchVerb}`;
    }

    const totalLabel = totalCount === 1 ? 'entry' : 'entries';
    return `Showing ${shownCount} of ${totalCount} ${totalLabel}`;
}
