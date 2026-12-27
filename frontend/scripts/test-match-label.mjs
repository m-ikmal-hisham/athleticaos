import test from 'node:test';
import assert from 'node:assert/strict';
import { formatMatchLabel, formatStageShortName, getMatchLabelParts } from '../src/utils/matchLabel.ts';

const enT = (key, opts = {}) => {
    if (key === 'match:hero.match') return `Match ${opts.number}`;
    if (key === 'match:card.match') return 'Match';
    return opts.defaultValue ?? key;
};

const msT = (key, opts = {}) => {
    if (key === 'match:hero.match') return `Perlawanan ${opts.number}`;
    if (key === 'match:card.match') return 'Perlawanan';
    return opts.defaultValue ?? key;
};

test('formatStageShortName maps common stages and stageTypes', () => {
    assert.equal(formatStageShortName({ stage: 'Cup Semi Final' }), 'CUP SF');
    assert.equal(formatStageShortName({ stage: 'Cup Quarter Finals', stageType: 'QUARTER_FINAL' }), 'CUP QF');
    assert.equal(formatStageShortName({ stage: 'Cup Final', stageType: 'FINAL' }), 'CUP F');
    assert.equal(formatStageShortName({ stage: 'Cup Round of 16', stageType: 'ROUND_OF_16' }), 'CUP R16');
    assert.equal(formatStageShortName({ stage: 'Plate Final (5th Place)', stageType: 'PLATE' }), 'PLATE F');
    assert.equal(formatStageShortName({ stage: 'Plate Semi Finals', stageType: 'PLATE' }), 'PLATE SF');
    assert.equal(formatStageShortName({ stage: 'Bowl Quarter Finals', stageType: 'BOWL' }), 'BOWL QF');
    assert.equal(formatStageShortName({ stage: 'Shield Final', stageType: 'SHIELD' }), 'SHIELD F');
    assert.equal(formatStageShortName({ stage: 'Wooden Spoon Final', stageType: 'WOODEN_SPOON' }), 'W. SPOON F');
    assert.equal(formatStageShortName({ stage: 'Wooden Fork Semi Finals', stageType: 'WOODEN_FORK' }), 'W. FORK SF');
    assert.equal(formatStageShortName({ stage: 'Pool A', stageType: 'POOL' }), 'POOL A');
    assert.equal(formatStageShortName({ stage: 'Group B' }), 'GROUP B');
    assert.equal(formatStageShortName({ phase: 'POOL' }), 'POOL');
    assert.equal(formatStageShortName({ stage: '3rd Place Playoff', stageType: 'THIRD_PLACE' }), '3RD PO');
    assert.equal(formatStageShortName({ stage: '7th Place Playoff', stageType: 'PLATE' }), '7TH PO');
    assert.equal(formatStageShortName({ stage: 'Semi Final', stageType: 'SEMI_FINAL' }), 'SF');
    assert.equal(formatStageShortName({ stage: 'Round Robin' }), 'RR');
    assert.equal(formatStageShortName({ stage: { name: 'Cup Semi Finals', stageType: 'SEMI_FINAL' } }), 'CUP SF');
});

test('formatMatchLabel formats stage + matchNumber', () => {
    assert.equal(
        formatMatchLabel({ stage: 'Cup Semi Final', matchNumber: 1 }, { t: enT }),
        'CUP SF · M1'
    );
    assert.equal(
        formatMatchLabel({ stage: { name: 'Pool A', stageType: 'POOL' }, matchNumber: 3 }, { t: msT }),
        'POOL A · M3'
    );
    assert.equal(
        formatMatchLabel({ stage: 'Plate Final', matchNumber: 12 }),
        'PLATE F · M12'
    );
});

test('formatMatchLabel formats number only (with and without t)', () => {
    assert.equal(formatMatchLabel({ matchNumber: 5 }, { t: enT }), 'Match 5');
    assert.equal(formatMatchLabel({ matchNumber: 5 }, { t: msT }), 'Perlawanan 5');
    assert.equal(formatMatchLabel({ matchNumber: 5 }), 'M5');
    assert.equal(
        formatMatchLabel({ stage: 'Cup Final', matchNumber: 5 }, { t: enT, includeStage: false }),
        'Match 5'
    );
});

test('formatMatchLabel falls back to trailing -M(\\d+) in code/matchCode and never returns raw code', () => {
    assert.equal(
        formatMatchLabel({ stage: 'Cup Quarter Finals', code: 'KSR26-U16-CUPQF-M4' }, { t: enT }),
        'CUP QF · M4'
    );
    assert.equal(
        formatMatchLabel({ code: 'KSR26-U16-POOL-M17' }, { t: enT }),
        'Match 17'
    );
    assert.equal(
        formatMatchLabel({ matchCode: 'TOURN-2026-M9' }, { t: msT }),
        'Perlawanan 9'
    );
    // Long or short non-matching codes must NEVER be returned raw
    assert.equal(formatMatchLabel({ code: 'ABC-123' }, { t: enT }), 'Match');
    assert.equal(formatMatchLabel({ code: 'VERY-LONG-MATCH-CODE-WITHOUT-NUMBER' }, { t: msT }), 'Perlawanan');
    assert.equal(formatMatchLabel({ stage: 'Pool A', code: 'LEGACY-XYZ' }, { t: enT }), 'POOL A');
});

test('formatMatchLabel falls back to translated Match when nothing is provided', () => {
    assert.equal(formatMatchLabel({}, { t: enT }), 'Match');
    assert.equal(formatMatchLabel({}, { t: msT }), 'Perlawanan');
    assert.equal(formatMatchLabel({}), 'Match');
});

test('formatMatchLabel uses fixtureRef in place of matchNumber when present', () => {
    assert.equal(
        formatMatchLabel({ stage: 'Cup Semi Final', matchNumber: 5, fixtureRef: 'D2-A05' }, { t: enT }),
        'CUP SF · D2-A05'
    );
    assert.equal(
        formatMatchLabel({ stage: { name: 'Pool A', stageType: 'POOL' }, matchNumber: 3, fixtureRef: 'D1-EVA-03' }, { t: msT }),
        'POOL A · D1-EVA-03'
    );
    assert.equal(
        formatMatchLabel({ matchNumber: 5, fixtureRef: 'D2-A05' }, { t: enT }),
        'D2-A05'
    );
    assert.equal(
        formatMatchLabel({ matchNumber: 5, fixtureRef: 'D2-A05' }, { t: msT }),
        'D2-A05'
    );
    assert.equal(
        formatMatchLabel({ fixtureRef: 'D1-P1-01' }),
        'D1-P1-01'
    );
    assert.equal(
        formatMatchLabel({ stage: 'Cup Final', matchNumber: 5, fixtureRef: 'D2-A05' }, { t: enT, includeStage: false }),
        'D2-A05'
    );
});

test('formatMatchLabel falls back to existing behaviour when fixtureRef is empty or null', () => {
    assert.equal(
        formatMatchLabel({ stage: 'Cup Semi Final', matchNumber: 5, fixtureRef: '' }, { t: enT }),
        'CUP SF · M5'
    );
    assert.equal(
        formatMatchLabel({ stage: 'Cup Semi Final', matchNumber: 5, fixtureRef: '   ' }, { t: enT }),
        'CUP SF · M5'
    );
    assert.equal(
        formatMatchLabel({ matchNumber: 5, fixtureRef: null }, { t: enT }),
        'Match 5'
    );
    assert.equal(
        formatMatchLabel({ code: 'KSR26-U16-POOL-M17', fixtureRef: '' }, { t: enT }),
        'Match 17'
    );
});

test('getMatchLabelParts separates fixtureRef or match number from stage without dot separator', () => {
    assert.deepEqual(
        getMatchLabelParts({ stage: 'Cup Semi Final', matchNumber: 5, fixtureRef: 'D1-A22' }, { t: enT }),
        { ref: 'D1-A22', stage: 'CUP SF' }
    );
    assert.deepEqual(
        getMatchLabelParts({ stage: { name: 'Pool A', stageType: 'POOL' }, matchNumber: 3 }, { t: enT }),
        { ref: 'M3', stage: 'POOL A' }
    );
    assert.deepEqual(
        getMatchLabelParts({ matchNumber: 7 }, { t: enT }),
        { ref: 'Match 7', stage: null }
    );
    assert.deepEqual(
        getMatchLabelParts({ stage: 'Plate Final', code: 'LEGACY-XYZ' }, { t: enT }),
        { ref: null, stage: 'PLATE F' }
    );
    assert.deepEqual(
        getMatchLabelParts({}, { t: enT }),
        { ref: null, stage: null }
    );
});
