import test from 'node:test';
import assert from 'node:assert/strict';
import {
    buildTeamUpdatePayload,
    readInitialTeamLogoState,
    shouldShowOrganisationLogoHint,
} from '../src/utils/teamForm.ts';

const baseValues = {
    name: 'KL Tigers',
    shortName: 'KLT',
    logoUrl: '',
    hasOwnLogoField: true,
    logoChanged: false,
    organisationId: 'org-1',
    teamType: 'CLUB',
    countryCode: 'MY',
    division: 'Super League',
    category: 'MEN',
    ageGroup: 'SENIOR',
    state: 'Selangor',
    status: 'ACTIVE',
};

test('readInitialTeamLogoState loads from ownLogoUrl and ignores fallback logoUrl', () => {
    const followingOrg = readInitialTeamLogoState({
        logoUrl: '/api/v1/uploads/org.png',
        ownLogoUrl: null,
    });
    assert.deepEqual(followingOrg, {
        initialLogoUrl: '',
        hasOwnLogoField: true,
        initialFallbackOrgLogo: '/api/v1/uploads/org.png',
    });

    const withOwnLogo = readInitialTeamLogoState({
        logoUrl: '/api/v1/uploads/team.png',
        ownLogoUrl: '/api/v1/uploads/team.png',
    });
    assert.deepEqual(withOwnLogo, {
        initialLogoUrl: '/api/v1/uploads/team.png',
        hasOwnLogoField: true,
        initialFallbackOrgLogo: '',
    });

    const olderBackend = readInitialTeamLogoState({
        logoUrl: '/api/v1/uploads/org.png',
    });
    assert.deepEqual(olderBackend, {
        initialLogoUrl: '',
        hasOwnLogoField: false,
        initialFallbackOrgLogo: '',
    });
});

test('buildTeamUpdatePayload sends shortName and logoUrl as empty strings when cleared', () => {
    const payload = buildTeamUpdatePayload({
        ...baseValues,
        shortName: '',
        logoUrl: '',
        hasOwnLogoField: true,
        logoChanged: true,
    });

    assert.equal(payload.shortName, '');
    assert.equal(payload.logoUrl, '');
    assert.equal(Object.prototype.hasOwnProperty.call(payload, 'logoUrl'), true);
});

test('buildTeamUpdatePayload sends empty logoUrl when saving a team following its organisation', () => {
    const payload = buildTeamUpdatePayload({
        ...baseValues,
        shortName: 'KLT',
        logoUrl: '',
        hasOwnLogoField: true,
        logoChanged: false,
    });

    assert.equal(payload.shortName, 'KLT');
    assert.equal(payload.logoUrl, '');
});

test('buildTeamUpdatePayload preserves non-empty shortName and logoUrl', () => {
    const payload = buildTeamUpdatePayload({
        ...baseValues,
        shortName: 'KLT',
        logoUrl: '/api/v1/uploads/team.png',
        hasOwnLogoField: true,
        logoChanged: false,
    });

    assert.equal(payload.shortName, 'KLT');
    assert.equal(payload.logoUrl, '/api/v1/uploads/team.png');
});

test('buildTeamUpdatePayload omits logoUrl for an older backend unless the user changed it', () => {
    const untouched = buildTeamUpdatePayload({
        ...baseValues,
        shortName: '',
        logoUrl: '',
        hasOwnLogoField: false,
        logoChanged: false,
    });
    assert.equal(untouched.shortName, '');
    assert.equal(Object.prototype.hasOwnProperty.call(untouched, 'logoUrl'), false);
    assert.equal(untouched.logoUrl, undefined);

    const changed = buildTeamUpdatePayload({
        ...baseValues,
        shortName: 'KLT',
        logoUrl: '/api/v1/uploads/new.png',
        hasOwnLogoField: false,
        logoChanged: true,
    });
    assert.equal(changed.logoUrl, '/api/v1/uploads/new.png');
});

test('shouldShowOrganisationLogoHint shows only when team has no own logo and organisation has one', () => {
    assert.equal(
        shouldShowOrganisationLogoHint({
            logoUrl: '',
            hasOwnLogoField: true,
            logoChanged: false,
            organisationLogoUrl: '/api/v1/uploads/org.png',
        }),
        true,
    );

    assert.equal(
        shouldShowOrganisationLogoHint({
            logoUrl: '/api/v1/uploads/team.png',
            hasOwnLogoField: true,
            logoChanged: false,
            organisationLogoUrl: '/api/v1/uploads/org.png',
        }),
        false,
    );

    assert.equal(
        shouldShowOrganisationLogoHint({
            logoUrl: '',
            hasOwnLogoField: true,
            logoChanged: true,
            organisationLogoUrl: '',
            fallbackOrgLogoUrl: '',
        }),
        false,
    );

    assert.equal(
        shouldShowOrganisationLogoHint({
            logoUrl: '',
            hasOwnLogoField: false,
            logoChanged: false,
            organisationLogoUrl: '/api/v1/uploads/org.png',
        }),
        false,
    );

    assert.equal(
        shouldShowOrganisationLogoHint({
            logoUrl: '',
            hasOwnLogoField: true,
            logoChanged: false,
            organisationLogoUrl: null,
            fallbackOrgLogoUrl: '/api/v1/uploads/org.png',
        }),
        true,
    );
});
