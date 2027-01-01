const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const OLDEST_BIRTH_YEAR = 1900;

export interface PlayerUrlFilters {
    teamId: string;
    gender: '' | 'MALE' | 'FEMALE';
    birthYear: number | undefined;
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
