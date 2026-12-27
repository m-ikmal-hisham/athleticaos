export interface TeamLogoSource {
    logoUrl?: string | null;
    ownLogoUrl?: string | null;
}

export interface InitialTeamLogoState {
    initialLogoUrl: string;
    hasOwnLogoField: boolean;
    initialFallbackOrgLogo: string;
}

export interface EditTeamFormValues {
    name: string;
    shortName: string;
    logoUrl: string;
    hasOwnLogoField: boolean;
    logoChanged: boolean;
    organisationId: string;
    teamType: string;
    countryCode: string;
    division: string;
    category: string;
    ageGroup: string;
    state: string;
    status: string;
}

export interface TeamUpdatePayload {
    name: string;
    shortName: string;
    logoUrl?: string;
    organisationId: string;
    teamType: string;
    countryCode?: string;
    division: string;
    category: string;
    ageGroup: string;
    state: string;
    status: string;
}

export function readInitialTeamLogoState(team?: TeamLogoSource | null): InitialTeamLogoState {
    const hasOwnLogoField =
        team != null &&
        Object.prototype.hasOwnProperty.call(team, 'ownLogoUrl') &&
        team.ownLogoUrl !== undefined;

    const initialLogoUrl =
        hasOwnLogoField && typeof team?.ownLogoUrl === 'string'
            ? team.ownLogoUrl
            : '';

    const initialFallbackOrgLogo =
        hasOwnLogoField &&
        initialLogoUrl.trim().length === 0 &&
        typeof team?.logoUrl === 'string' &&
        team.logoUrl.trim().length > 0
            ? team.logoUrl
            : '';

    return {
        initialLogoUrl,
        hasOwnLogoField,
        initialFallbackOrgLogo,
    };
}

export function buildTeamUpdatePayload(values: EditTeamFormValues): TeamUpdatePayload {
    const payload: TeamUpdatePayload = {
        name: values.name,
        shortName: values.shortName,
        organisationId: values.organisationId,
        teamType: values.teamType,
        countryCode: values.countryCode || undefined,
        division: values.division,
        category: values.category,
        ageGroup: values.ageGroup,
        state: values.state,
        status: values.status,
    };

    if (values.hasOwnLogoField || values.logoChanged) {
        payload.logoUrl = values.logoUrl;
    }

    return payload;
}

export function shouldShowOrganisationLogoHint(params: {
    logoUrl: string;
    hasOwnLogoField: boolean;
    logoChanged: boolean;
    organisationLogoUrl?: string | null;
    fallbackOrgLogoUrl?: string | null;
}): boolean {
    if (!params.hasOwnLogoField && !params.logoChanged) {
        return false;
    }
    if (params.logoUrl.trim().length > 0) {
        return false;
    }
    const effectiveOrgLogo = params.organisationLogoUrl ?? params.fallbackOrgLogoUrl ?? '';
    return effectiveOrgLogo.trim().length > 0;
}
