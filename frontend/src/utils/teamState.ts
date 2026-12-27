/**
 * Returns whether a team's state is required.
 * State is required for Malaysia (MY) teams unless the team type is NATIONAL.
 */
export function isTeamStateRequired(
    countryCode: string | null | undefined,
    teamType: string | null | undefined,
): boolean {
    const normalizedCountry = (countryCode ?? '').trim().toUpperCase();
    const normalizedType = (teamType ?? '').trim().toUpperCase();
    return normalizedCountry === 'MY' && normalizedType !== 'NATIONAL';
}
