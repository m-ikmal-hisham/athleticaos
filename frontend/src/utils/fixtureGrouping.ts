export type FixturesView = 'venue' | 'order';

export interface VenueScheduleGroup<T> {
    venueName: string;
    isTbc: boolean;
    matches: T[];
}

export interface DateScheduleGroup<T> {
    date: string;
    hasMultipleVenues: boolean;
    venueGroups: VenueScheduleGroup<T>[];
}

export interface GroupByDateOptions<T> {
    view: FixturesView;
    newestFirst?: boolean;
    tbcLabel?: string;
    getDate: (match: T) => string | null | undefined;
    getTime: (match: T) => string | null | undefined;
    getVenue: (match: T) => string | null | undefined;
    getNumber: (match: T) => number | null | undefined;
}

export function parseFixturesView(raw?: string | null): FixturesView {
    return raw === 'order' ? 'order' : 'venue';
}

function trimValue(value?: string | null): string {
    if (!value) return '';
    return value.trim();
}

function compareTime(a: string, b: string, newestFirst: boolean): number {
    if (a === b) return 0;
    if (!a) return 1;
    if (!b) return -1;
    return newestFirst ? b.localeCompare(a) : a.localeCompare(b);
}

function compareMatchNumber(a: number | null | undefined, b: number | null | undefined): number {
    const hasA = typeof a === 'number' && !Number.isNaN(a);
    const hasB = typeof b === 'number' && !Number.isNaN(b);
    if (hasA && hasB) return a - b;
    if (hasA) return -1;
    if (hasB) return 1;
    return 0;
}

function compareVenueName(a: string, b: string): number {
    if (a === b) return 0;
    if (!a) return 1;
    if (!b) return -1;
    return a.localeCompare(b);
}

export function groupByDate<T>(
    matches: readonly T[],
    options: GroupByDateOptions<T>,
): DateScheduleGroup<T>[] {
    const {
        view,
        newestFirst = false,
        tbcLabel = 'Venue TBC',
        getDate,
        getTime,
        getVenue,
        getNumber,
    } = options;

    const grouped = new Map<string, T[]>();

    for (const match of matches) {
        const date = getDate(match) || '';
        const bucket = grouped.get(date);
        if (bucket) {
            bucket.push(match);
        } else {
            grouped.set(date, [match]);
        }
    }

    const sortedEntries = Array.from(grouped.entries()).sort((a, b) =>
        newestFirst ? b[0].localeCompare(a[0]) : a[0].localeCompare(b[0]),
    );

    const sortByTimeOnly = (items: T[]): T[] =>
        [...items].sort((a, b) =>
            compareTime(trimValue(getTime(a)), trimValue(getTime(b)), newestFirst),
        );

    const sortByMatchOrder = (items: T[]): T[] =>
        [...items].sort((a, b) => {
            const timeCmp = compareTime(trimValue(getTime(a)), trimValue(getTime(b)), newestFirst);
            if (timeCmp !== 0) return timeCmp;

            const numCmp = compareMatchNumber(getNumber(a), getNumber(b));
            if (numCmp !== 0) return numCmp;

            return compareVenueName(trimValue(getVenue(a)), trimValue(getVenue(b)));
        });

    return sortedEntries.map(([date, dateMatches]) => {
        if (view === 'order') {
            return {
                date,
                hasMultipleVenues: false,
                venueGroups: [
                    {
                        venueName: '',
                        isTbc: false,
                        matches: sortByMatchOrder(dateMatches),
                    },
                ],
            };
        }

        const venues = new Set<string>();
        let hasTbc = false;

        for (const match of dateMatches) {
            const trimmedVenue = trimValue(getVenue(match));
            if (trimmedVenue) {
                venues.add(trimmedVenue);
            } else {
                hasTbc = true;
            }
        }

        const totalVenues = venues.size + (hasTbc ? 1 : 0);

        if (totalVenues < 2) {
            return {
                date,
                hasMultipleVenues: false,
                venueGroups: [
                    {
                        venueName: '',
                        isTbc: false,
                        matches: sortByTimeOnly(dateMatches),
                    },
                ],
            };
        }

        const sortedVenueNames = Array.from(venues).sort((a, b) => a.localeCompare(b));
        const venueGroups: VenueScheduleGroup<T>[] = sortedVenueNames.map((vName) => ({
            venueName: vName,
            isTbc: false,
            matches: sortByTimeOnly(
                dateMatches.filter((m) => trimValue(getVenue(m)) === vName),
            ),
        }));

        if (hasTbc) {
            venueGroups.push({
                venueName: tbcLabel,
                isTbc: true,
                matches: sortByTimeOnly(dateMatches.filter((m) => !trimValue(getVenue(m)))),
            });
        }

        return {
            date,
            hasMultipleVenues: true,
            venueGroups,
        };
    });
}
