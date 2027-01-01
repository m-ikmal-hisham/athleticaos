const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const OLDEST_BIRTH_YEAR = 1900;
const MAX_TEAM_NAME_LENGTH = 60;
const ALLOWED_GENDERS = new Set(['male', 'female']);
const ALLOWED_STATUSES = new Set(['active', 'inactive', 'banned']);

export interface PlayerUrlFilters {
    teamId: string;
    gender: '' | 'MALE' | 'FEMALE';
    birthYear: number | undefined;
}

export interface PlayersCsvNameOptions {
    teamName?: string;
    gender?: string;
    birthYear?: number;
    status?: string;
    hasSearch?: boolean;
    date?: Date;
}

/**
 * Reads the player filters from the page address. Values the server would refuse are ignored,
 * so an old or mistyped link still shows the list.
 */
export function readPlayerFilters(params: URLSearchParams, currentYear = new Date().getFullYear()): PlayerUrlFilters {
    const teamId = params.get('teamId') ?? '';
    const gender = (params.get('gender') ?? '').toUpperCase();
    const birthYearText = params.get('birthYear') ?? '';
    const birthYear = /^\d{4}$/.test(birthYearText) ? Number(birthYearText) : undefined;

    return {
        teamId: UUID_PATTERN.test(teamId) ? teamId : '',
        gender: gender === 'MALE' || gender === 'FEMALE' ? gender : '',
        birthYear:
            birthYear !== undefined && birthYear >= OLDEST_BIRTH_YEAR && birthYear <= currentYear
                ? birthYear
                : undefined,
    };
}

function slugifyTeamName(name: string): string {
    const slug = name
        .normalize('NFD')
        .replace(/\p{Mn}/gu, '')
        .toLowerCase()
        .replace(/[^a-z0-9]+/g, '-')
        .replace(/^-+|-+$/g, '')
        .slice(0, MAX_TEAM_NAME_LENGTH)
        .replace(/-+$/g, '');
    return slug || 'team';
}

function formatLocalDate(date: Date): string {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
}

/**
 * Builds the downloaded CSV file name from the active player filters and local date.
 */
export function buildPlayersCsvName(options: PlayersCsvNameOptions = {}): string {
    const parts = ['players'];

    if (options.teamName && options.teamName.trim()) {
        parts.push(slugifyTeamName(options.teamName));
    }

    const gender = options.gender?.trim().toLowerCase();
    if (gender && ALLOWED_GENDERS.has(gender)) {
        parts.push(gender);
    }

    if (options.birthYear !== undefined && Number.isInteger(options.birthYear) && options.birthYear > 0) {
        parts.push(String(options.birthYear));
    }

    const status = options.status?.trim().toLowerCase();
    if (status && ALLOWED_STATUSES.has(status)) {
        parts.push(status);
    }

    if (options.hasSearch) {
        parts.push('search');
    }

    parts.push(formatLocalDate(options.date ?? new Date()));

    return `${parts.join('_')}.csv`;
}
