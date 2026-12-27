import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { getTeamTriesScored } from '../src/utils/teamTries.ts';

const __dirname = dirname(fileURLToPath(import.meta.url));
const publicTeamProfilePath = join(__dirname, '../src/pages/public/PublicTeamProfile.tsx');

test('getTeamTriesScored returns triesScored for normal stats with teamId', () => {
    assert.equal(
        getTeamTriesScored({
            teamId: 'team-123',
            matchesPlayed: 5,
            wins: 3,
            draws: 0,
            losses: 2,
            pointsFor: 110,
            pointsAgainst: 72,
            triesScored: 14,
            yellowCards: 2,
            redCards: 0,
        }),
        14,
    );
});

test('getTeamTriesScored returns 0 for a real zero with a teamId', () => {
    assert.equal(
        getTeamTriesScored({
            teamId: 'team-123',
            matchesPlayed: 2,
            wins: 0,
            draws: 0,
            losses: 2,
            pointsFor: 3,
            pointsAgainst: 40,
            triesScored: 0,
            yellowCards: 1,
            redCards: 0,
        }),
        0,
    );
});

test('getTeamTriesScored returns null for zeros without a teamId or blank teamId', () => {
    assert.equal(
        getTeamTriesScored({
            matchesPlayed: 0,
            wins: 0,
            draws: 0,
            losses: 0,
            pointsFor: 0,
            pointsAgainst: 0,
            triesScored: 0,
            yellowCards: 0,
            redCards: 0,
        }),
        null,
    );
    assert.equal(getTeamTriesScored({ teamId: '', triesScored: 0 }), null);
    assert.equal(getTeamTriesScored({ teamId: '   ', triesScored: 5 }), null);
    assert.equal(getTeamTriesScored({ teamId: null, triesScored: 5 }), null);
});

test('getTeamTriesScored returns null for null, undefined, and missing or invalid triesScored', () => {
    assert.equal(getTeamTriesScored(null), null);
    assert.equal(getTeamTriesScored(undefined), null);
    assert.equal(getTeamTriesScored({ teamId: 'team-123' }), null);
    assert.equal(getTeamTriesScored({ teamId: 'team-123', triesScored: undefined }), null);
    assert.equal(getTeamTriesScored({ teamId: 'team-123', triesScored: null }), null);
    assert.equal(getTeamTriesScored({ teamId: 'team-123', triesScored: Number.NaN }), null);
    assert.equal(getTeamTriesScored({ teamId: 'team-123', triesScored: Number.POSITIVE_INFINITY }), null);
});

test('PublicTeamProfile uses getTeamStats without totalTriesScored or Promise.all helpers', () => {
    const source = readFileSync(publicTeamProfilePath, 'utf8');

    assert.equal(source.includes('getTeamStats'), true);
    assert.equal(source.includes('getTeamTriesScored'), true);
    assert.equal(source.includes('totalTriesScored'), false);
    assert.equal(source.includes('Promise.allSettled'), false);
    assert.equal(source.includes('Promise.all'), false);
});
