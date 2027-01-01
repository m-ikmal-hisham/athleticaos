import test from 'node:test';
import assert from 'node:assert/strict';
import { readPlayerFilters } from '../src/utils/playerFilters.ts';

const read = (query) => readPlayerFilters(new URLSearchParams(query), 2027);
const TEAM_ID = '0f8fad5b-d9cb-469f-a165-70867728950e';

test('readPlayerFilters keeps valid filters', () => {
    assert.deepEqual(read(`teamId=${TEAM_ID}&gender=female&birthYear=2010`), {
        teamId: TEAM_ID,
        gender: 'FEMALE',
        birthYear: 2010,
    });
});

test('readPlayerFilters ignores values the server would refuse', () => {
    const none = { teamId: '', gender: '', birthYear: undefined };
    assert.deepEqual(read(''), none);
    assert.deepEqual(read('teamId=abc&gender=OTHER&birthYear=1800'), none);
    assert.deepEqual(read('birthYear=2028'), none);
    assert.deepEqual(read('birthYear=20x0'), none);
});

test('readPlayerFilters accepts the first and last allowed birth years', () => {
    assert.equal(read('birthYear=1900').birthYear, 1900);
    assert.equal(read('birthYear=2027').birthYear, 2027);
});
