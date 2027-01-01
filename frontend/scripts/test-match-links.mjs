import test from 'node:test';
import assert from 'node:assert/strict';
import { getPlayerProfileHref, getTeamProfileHref } from '../src/utils/matchLinks.ts';

const PLAYER_ID = '0f8fad5b-d9cb-469f-a165-70867728950e';
const TEAM_ID = '7c9e6679-7425-40de-944b-e07fc1f90ae7';

test('getPlayerProfileHref prefers slug when both slug and id are present', () => {
    assert.equal(
        getPlayerProfileHref({
            playerId: PLAYER_ID,
            playerSlug: 'faris-ahmad',
            playerRemoved: false,
        }),
        '/players/faris-ahmad',
    );
});

test('getPlayerProfileHref falls back to id when slug is missing or blank', () => {
    assert.equal(
        getPlayerProfileHref({
            playerId: PLAYER_ID,
            playerSlug: null,
            playerRemoved: false,
        }),
        `/players/${PLAYER_ID}`,
    );
    assert.equal(
        getPlayerProfileHref({
            playerId: PLAYER_ID,
            playerSlug: '   ',
            playerRemoved: false,
        }),
        `/players/${PLAYER_ID}`,
    );
    assert.equal(
        getPlayerProfileHref({
            playerId: PLAYER_ID,
        }),
        `/players/${PLAYER_ID}`,
    );
});

test('getPlayerProfileHref returns null for removed players even when id or slug is present', () => {
    assert.equal(
        getPlayerProfileHref({
            playerId: PLAYER_ID,
            playerSlug: 'faris-ahmad',
            playerRemoved: true,
        }),
        null,
    );
    assert.equal(
        getPlayerProfileHref({
            playerId: null,
            playerSlug: null,
            playerRemoved: true,
        }),
        null,
    );
});

test('getPlayerProfileHref returns null when player id is missing or blank', () => {
    assert.equal(getPlayerProfileHref(null), null);
    assert.equal(getPlayerProfileHref(undefined), null);
    assert.equal(getPlayerProfileHref({}), null);
    assert.equal(
        getPlayerProfileHref({
            playerId: null,
            playerSlug: 'faris-ahmad',
            playerRemoved: false,
        }),
        null,
    );
    assert.equal(
        getPlayerProfileHref({
            playerId: '   ',
            playerSlug: 'faris-ahmad',
            playerRemoved: false,
        }),
        null,
    );
});

test('getTeamProfileHref returns team path when id is present and null when missing or blank', () => {
    assert.equal(getTeamProfileHref(TEAM_ID), `/teams/${TEAM_ID}`);
    assert.equal(getTeamProfileHref(`  ${TEAM_ID}  `), `/teams/${TEAM_ID}`);
    assert.equal(getTeamProfileHref(null), null);
    assert.equal(getTeamProfileHref(undefined), null);
    assert.equal(getTeamProfileHref(''), null);
    assert.equal(getTeamProfileHref('   '), null);
});
