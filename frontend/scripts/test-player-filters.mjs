import test from 'node:test';
import assert from 'node:assert/strict';
import { buildPlayersCsvName, readPlayerFilters } from '../src/utils/playerFilters.ts';

const read = (query) => readPlayerFilters(new URLSearchParams(query), 2027);
const TEAM_ID = '0f8fad5b-d9cb-469f-a165-70867728950e';
const SAMPLE_DATE = new Date(2027, 0, 2, 12, 0, 0);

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

test('buildPlayersCsvName uses only players and local date when no filters are active', () => {
    assert.equal(buildPlayersCsvName({ date: SAMPLE_DATE }), 'players_2027-01-02.csv');
});

test('buildPlayersCsvName handles each filter on its own', () => {
    assert.equal(
        buildPlayersCsvName({ teamName: 'Universiti Malaya', date: SAMPLE_DATE }),
        'players_universiti-malaya_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ gender: 'FEMALE', date: SAMPLE_DATE }),
        'players_female_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ birthYear: 2008, date: SAMPLE_DATE }),
        'players_2008_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ status: 'ACTIVE', date: SAMPLE_DATE }),
        'players_active_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ status: 'Inactive', date: SAMPLE_DATE }),
        'players_inactive_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ status: 'banned', date: SAMPLE_DATE }),
        'players_banned_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ hasSearch: true, date: SAMPLE_DATE }),
        'players_search_2027-01-02.csv'
    );
});

test('buildPlayersCsvName joins all filters in fixed order', () => {
    assert.equal(
        buildPlayersCsvName({
            teamName: 'Universiti Malaya',
            gender: 'FEMALE',
            birthYear: 2008,
            status: 'ACTIVE',
            hasSearch: true,
            date: SAMPLE_DATE,
        }),
        'players_universiti-malaya_female_2008_active_search_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({
            gender: 'FEMALE',
            birthYear: 2008,
            date: SAMPLE_DATE,
        }),
        'players_female_2008_2027-01-02.csv'
    );
});

test('buildPlayersCsvName omits All, unknown, and unsafe status values', () => {
    assert.equal(
        buildPlayersCsvName({ status: 'ALL', date: SAMPLE_DATE }),
        'players_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ status: 'All', date: SAMPLE_DATE }),
        'players_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ status: 'PENDING', date: SAMPLE_DATE }),
        'players_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ status: '../etc', date: SAMPLE_DATE }),
        'players_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ status: 'active/../secret', date: SAMPLE_DATE }),
        'players_2027-01-02.csv'
    );
});

test('buildPlayersCsvName never includes search text', () => {
    const searchText = 'Alex Tan';
    const name = buildPlayersCsvName({
        hasSearch: Boolean(searchText.trim()),
        date: SAMPLE_DATE,
    });
    assert.equal(name, 'players_search_2027-01-02.csv');
    assert.equal(name.includes('alex'), false);
    assert.equal(name.includes('tan'), false);
});

test('buildPlayersCsvName cleans slashes, brackets, accents, and double spaces in team names', () => {
    assert.equal(
        buildPlayersCsvName({ teamName: 'Café / Club (U-19)  B', date: SAMPLE_DATE }),
        'players_cafe-club-u-19-b_2027-01-02.csv'
    );
    assert.equal(
        buildPlayersCsvName({ teamName: '  --North / South--  ', date: SAMPLE_DATE }),
        'players_north-south_2027-01-02.csv'
    );
});

test('buildPlayersCsvName falls back to team when a team name has no Latin letters', () => {
    assert.equal(
        buildPlayersCsvName({ teamName: 'ラグビー部', date: SAMPLE_DATE }),
        'players_team_2027-01-02.csv'
    );
});

test('buildPlayersCsvName caps long team names at 60 characters without a trailing hyphen', () => {
    const exactLong = 'a'.repeat(80);
    assert.equal(
        buildPlayersCsvName({ teamName: exactLong, date: SAMPLE_DATE }),
        `players_${'a'.repeat(60)}_2027-01-02.csv`
    );

    const hyphenAtBoundary = `${'a'.repeat(59)} club`;
    assert.equal(
        buildPlayersCsvName({ teamName: hyphenAtBoundary, date: SAMPLE_DATE }),
        `players_${'a'.repeat(59)}_2027-01-02.csv`
    );
});

test('buildPlayersCsvName uses the local date just after midnight in Malaysia', () => {
    const previousTz = process.env.TZ;
    try {
        process.env.TZ = 'Asia/Kuala_Lumpur';
        const justAfterMidnightMy = new Date('2027-01-02T00:30:00+08:00');
        assert.equal(justAfterMidnightMy.toISOString().slice(0, 10), '2027-01-01');
        assert.equal(
            buildPlayersCsvName({ date: justAfterMidnightMy }),
            'players_2027-01-02.csv'
        );
    } finally {
        if (previousTz === undefined) {
            delete process.env.TZ;
        } else {
            process.env.TZ = previousTz;
        }
    }
});
