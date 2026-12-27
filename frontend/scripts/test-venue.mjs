import test from 'node:test';
import assert from 'node:assert/strict';
import { formatFeederPlaceholder } from '../src/utils/venue.ts';

test('formatFeederPlaceholder uses feeder fixtureRef with no venue suffix even when cross-venue', () => {
    const matches = [
        { id: 'f1', matchNumber: 3, matchCode: 'CUP-SF1', fixtureRef: 'D1-B03', venueId: 'v-b', venue: 'Venue B' },
        { id: 'f2', matchNumber: 5, matchCode: 'CUP-SF2', fixtureRef: 'D2-EVA-05', venueId: 'v-eva', venue: 'Eva Field' },
    ];

    // Resolved by feederMatchId (cross-venue -> no brackets)
    assert.equal(
        formatFeederPlaceholder('Winner CUP-SF1', 'Venue A', matches, 'f1', 'v-a'),
        'Winner D1-B03',
    );
    // Preserves outcome word (Lose / Loser / Win)
    assert.equal(
        formatFeederPlaceholder('Lose CUP-SF2', 'Venue A', matches, 'f2', 'v-a'),
        'Lose D2-EVA-05',
    );
    assert.equal(
        formatFeederPlaceholder('Loser CUP-SF2', 'Venue A', matches, 'f2', 'v-a'),
        'Loser D2-EVA-05',
    );
    assert.equal(
        formatFeederPlaceholder('Win CUP-SF1', 'Venue A', matches, 'f1', 'v-a'),
        'Win D1-B03',
    );
    // Resolved by matchCode when feederMatchId is not supplied
    assert.equal(
        formatFeederPlaceholder('Winner CUP-SF1', 'Venue A', matches),
        'Winner D1-B03',
    );
    // Resolved by matchNumber when feederMatchId is not supplied
    assert.equal(
        formatFeederPlaceholder('Lose 5', 'Venue A', matches),
        'Lose D2-EVA-05',
    );
});

test('formatFeederPlaceholder falls back to number and cross-venue suffix when fixtureRef is absent', () => {
    const matches = [
        { id: 'f1', matchNumber: 77, matchCode: 'CUP-QF1', fixtureRef: null, venueId: 'v-b', venue: 'Venue B' },
        { id: 'f2', matchNumber: 78, matchCode: 'CUP-QF2', fixtureRef: '   ', venueId: 'v-a', venue: 'Venue A' },
    ];

    // Cross-venue without ref -> appends feeder venue in brackets
    assert.equal(
        formatFeederPlaceholder('Lose CUP-QF1', 'Venue A', matches, 'f1', 'v-a'),
        'Lose 77 (Venue B)',
    );
    assert.equal(
        formatFeederPlaceholder('Winner 77', 'Venue A', matches),
        'Winner 77 (Venue B)',
    );
    // Same-venue without ref -> no brackets
    assert.equal(
        formatFeederPlaceholder('Lose 78', 'Venue A', matches, 'f2', 'v-a'),
        'Lose 78',
    );
});

test('formatFeederPlaceholder leaves pool-position and non-feeder placeholders unchanged', () => {
    const matches = [
        { id: 'f1', matchNumber: 1, matchCode: 'M1', fixtureRef: 'D1-A01', venue: 'Venue A' },
    ];

    assert.equal(formatFeederPlaceholder('Winner Pool A', 'Venue A', matches), 'Winner Pool A');
    assert.equal(formatFeederPlaceholder('Runner-up Pool B', 'Venue A', matches), 'Runner-up Pool B');
    assert.equal(formatFeederPlaceholder('Group A1', 'Venue A', matches), 'Group A 1st');
});
