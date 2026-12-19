import test from 'node:test';
import assert from 'node:assert/strict';
import { groupByDate, parseFixturesView } from '../src/utils/fixtureGrouping.ts';

const publicAccessors = {
    getDate: (m) => m.matchDate,
    getTime: (m) => m.matchTime,
    getVenue: (m) => m.venue,
    getNumber: (m) => m.matchNumber,
};

const adminAccessors = {
    getDate: (m) => m.matchDate,
    getTime: (m) => m.kickOffTime,
    getVenue: (m) => m.venue,
    getNumber: (m) => m.matchNumber,
};

test('parseFixturesView returns order only for "order" and venue otherwise', () => {
    assert.equal(parseFixturesView('order'), 'order');
    assert.equal(parseFixturesView('venue'), 'venue');
    assert.equal(parseFixturesView(''), 'venue');
    assert.equal(parseFixturesView(null), 'venue');
    assert.equal(parseFixturesView(undefined), 'venue');
    assert.equal(parseFixturesView('unknown'), 'venue');
});

test('venue view splits multi-venue dates A-Z, trims without case folding, and sorts times ascending', () => {
    const matches = [
        { id: '1', matchDate: '2026-05-02', matchTime: '11:00', venue: 'Pitch B', matchNumber: 2 },
        { id: '2', matchDate: '2026-05-01', matchTime: '10:00', venue: ' Pitch A ', matchNumber: 2 },
        { id: '3', matchDate: '2026-05-01', matchTime: '09:00', venue: 'Pitch A', matchNumber: 1 },
        { id: '4', matchDate: '2026-05-01', matchTime: '09:30', venue: 'Pitch B', matchNumber: 1 },
        { id: '5', matchDate: '2026-05-01', matchTime: '08:30', venue: 'pitch a', matchNumber: 3 },
    ];

    const result = groupByDate(matches, { view: 'venue', ...publicAccessors });
    assert.deepEqual(
        result.map((d) => d.date),
        ['2026-05-01', '2026-05-02'],
    );

    const day1 = result[0];
    assert.equal(day1.hasMultipleVenues, true);
    // Exact case-sensitive grouping: 'Pitch A' and ' Pitch A ' merge; 'pitch a' stays separate
    const venueNames = day1.venueGroups.map((g) => g.venueName);
    assert.equal(venueNames.length, 3);
    assert.ok(venueNames.includes('Pitch A'));
    assert.ok(venueNames.includes('pitch a'));
    assert.ok(venueNames.includes('Pitch B'));
    const pitchAGroup = day1.venueGroups.find((g) => g.venueName === 'Pitch A');
    assert.deepEqual(
        pitchAGroup.matches.map((m) => m.id),
        ['3', '2'],
    );
    assert.ok(day1.venueGroups.every((g) => g.isTbc === false));
});

test('venue view puts TBC group last with custom tbcLabel', () => {
    const matches = [
        { id: 'tbc-null', matchDate: '2026-05-01', matchTime: '11:00', venue: null, matchNumber: 4 },
        { id: 'b', matchDate: '2026-05-01', matchTime: '09:00', venue: 'Pitch B', matchNumber: 1 },
        { id: 'tbc-blank', matchDate: '2026-05-01', matchTime: '08:00', venue: '   ', matchNumber: 3 },
        { id: 'a', matchDate: '2026-05-01', matchTime: '10:00', venue: 'Pitch A', matchNumber: 2 },
    ];

    const result = groupByDate(matches, {
        view: 'venue',
        tbcLabel: 'Venue akan ditentukan',
        ...publicAccessors,
    });

    assert.equal(result.length, 1);
    assert.equal(result[0].hasMultipleVenues, true);
    assert.deepEqual(
        result[0].venueGroups.map((g) => ({ name: g.venueName, isTbc: g.isTbc })),
        [
            { name: 'Pitch A', isTbc: false },
            { name: 'Pitch B', isTbc: false },
            { name: 'Venue akan ditentukan', isTbc: true },
        ],
    );
    assert.deepEqual(
        result[0].venueGroups[2].matches.map((m) => m.id),
        ['tbc-blank', 'tbc-null'],
    );
});

test('venue view keeps single-venue date unsplit with empty venueName', () => {
    const matches = [
        { id: '2', matchDate: '2026-05-01', matchTime: '10:30', venue: 'Pitch A', matchNumber: 2 },
        { id: '1', matchDate: '2026-05-01', matchTime: '09:00', venue: ' Pitch A ', matchNumber: 1 },
    ];

    const result = groupByDate(matches, { view: 'venue', ...publicAccessors });
    assert.equal(result.length, 1);
    assert.equal(result[0].hasMultipleVenues, false);
    assert.equal(result[0].venueGroups.length, 1);
    assert.equal(result[0].venueGroups[0].venueName, '');
    assert.equal(result[0].venueGroups[0].isTbc, false);
    assert.deepEqual(
        result[0].venueGroups[0].matches.map((m) => m.id),
        ['1', '2'],
    );
});

test('order view flattens venues into one group per date with stable time -> number -> venue tie-break', () => {
    const matches = [
        { id: 'late', matchDate: '2026-05-01', kickOffTime: '10:00', venue: 'Pitch A', matchNumber: 1 },
        { id: 'tie-tbc', matchDate: '2026-05-01', kickOffTime: '09:00', venue: '', matchNumber: 1 },
        { id: 'tie-b', matchDate: '2026-05-01', kickOffTime: '09:00', venue: 'Pitch B', matchNumber: 1 },
        { id: 'tie-a', matchDate: '2026-05-01', kickOffTime: '09:00', venue: 'Pitch A', matchNumber: 1 },
        { id: 'tie-num2', matchDate: '2026-05-01', kickOffTime: '09:00', venue: 'Pitch A', matchNumber: 2 },
        { id: 'tie-nonum', matchDate: '2026-05-01', kickOffTime: '09:00', venue: 'Pitch A', matchNumber: undefined },
    ];

    const result = groupByDate(matches, { view: 'order', ...adminAccessors });
    assert.equal(result.length, 1);
    assert.equal(result[0].hasMultipleVenues, false);
    assert.equal(result[0].venueGroups.length, 1);
    assert.equal(result[0].venueGroups[0].venueName, '');
    assert.equal(result[0].venueGroups[0].isTbc, false);
    assert.deepEqual(
        result[0].venueGroups[0].matches.map((m) => m.id),
        ['tie-a', 'tie-b', 'tie-tbc', 'tie-num2', 'tie-nonum', 'late'],
    );
});

test('newestFirst flips date and time order in both venue and order views', () => {
    const matches = [
        { id: 'd1-early', matchDate: '2026-05-01', matchTime: '09:00', venue: 'Pitch A', matchNumber: 1 },
        { id: 'd1-late', matchDate: '2026-05-01', matchTime: '14:00', venue: 'Pitch A', matchNumber: 2 },
        { id: 'd2-a', matchDate: '2026-05-02', matchTime: '10:00', venue: 'Pitch A', matchNumber: 3 },
        { id: 'd2-b', matchDate: '2026-05-02', matchTime: '15:00', venue: 'Pitch B', matchNumber: 4 },
    ];

    const byVenue = groupByDate(matches, { view: 'venue', newestFirst: true, ...publicAccessors });
    assert.deepEqual(byVenue.map((d) => d.date), ['2026-05-02', '2026-05-01']);
    assert.deepEqual(
        byVenue[0].venueGroups.map((g) => g.venueName),
        ['Pitch A', 'Pitch B'],
    );
    assert.deepEqual(
        byVenue[1].venueGroups[0].matches.map((m) => m.id),
        ['d1-late', 'd1-early'],
    );

    const byOrder = groupByDate(matches, { view: 'order', newestFirst: true, ...publicAccessors });
    assert.deepEqual(byOrder.map((d) => d.date), ['2026-05-02', '2026-05-01']);
    assert.deepEqual(
        byOrder[0].venueGroups[0].matches.map((m) => m.id),
        ['d2-b', 'd2-a'],
    );
    assert.deepEqual(
        byOrder[1].venueGroups[0].matches.map((m) => m.id),
        ['d1-late', 'd1-early'],
    );
});

test('missing time sorts last in both directions and both views', () => {
    const matches = [
        { id: 'no-time', matchDate: '2026-05-01', matchTime: '', venue: 'Pitch A', matchNumber: 1 },
        { id: 'early', matchDate: '2026-05-01', matchTime: '09:00', venue: 'Pitch A', matchNumber: 2 },
        { id: 'late', matchDate: '2026-05-01', matchTime: '14:00', venue: 'Pitch A', matchNumber: 3 },
        { id: 'null-time', matchDate: '2026-05-01', matchTime: null, venue: 'Pitch A', matchNumber: 4 },
    ];

    const ascVenue = groupByDate(matches, { view: 'venue', newestFirst: false, ...publicAccessors });
    assert.deepEqual(
        ascVenue[0].venueGroups[0].matches.map((m) => m.id),
        ['early', 'late', 'no-time', 'null-time'],
    );

    const descVenue = groupByDate(matches, { view: 'venue', newestFirst: true, ...publicAccessors });
    assert.deepEqual(
        descVenue[0].venueGroups[0].matches.map((m) => m.id),
        ['late', 'early', 'no-time', 'null-time'],
    );

    const ascOrder = groupByDate(matches, { view: 'order', newestFirst: false, ...publicAccessors });
    assert.deepEqual(
        ascOrder[0].venueGroups[0].matches.map((m) => m.id),
        ['early', 'late', 'no-time', 'null-time'],
    );

    const descOrder = groupByDate(matches, { view: 'order', newestFirst: true, ...publicAccessors });
    assert.deepEqual(
        descOrder[0].venueGroups[0].matches.map((m) => m.id),
        ['late', 'early', 'no-time', 'null-time'],
    );
});

test('venue view breaks same-time ties by matchNumber ascending even with newestFirst', () => {
    const matches = [
        { id: 'num-10', matchDate: '2026-05-01', matchTime: '09:00', venue: 'Pitch A', matchNumber: 10 },
        { id: 'num-4', matchDate: '2026-05-01', matchTime: '09:00', venue: 'Pitch A', matchNumber: 4 },
        { id: 'later', matchDate: '2026-05-01', matchTime: '11:00', venue: 'Pitch A', matchNumber: 12 },
        { id: 'other-venue', matchDate: '2026-05-01', matchTime: '09:00', venue: 'Pitch B', matchNumber: 1 },
    ];

    const asc = groupByDate(matches, { view: 'venue', newestFirst: false, ...publicAccessors });
    const ascPitchA = asc[0].venueGroups.find((g) => g.venueName === 'Pitch A');
    assert.deepEqual(
        ascPitchA.matches.map((m) => m.id),
        ['num-4', 'num-10', 'later'],
    );

    const desc = groupByDate(matches, { view: 'venue', newestFirst: true, ...publicAccessors });
    const descPitchA = desc[0].venueGroups.find((g) => g.venueName === 'Pitch A');
    assert.deepEqual(
        descPitchA.matches.map((m) => m.id),
        ['later', 'num-4', 'num-10'],
    );
});
