import test from 'node:test';
import assert from 'node:assert/strict';
import { formatShortTieBreak, getMatchOutcome } from '../src/utils/matchOutcome.ts';

const enT = (key, opts = {}) => {
    if (key === 'match:tieBreak.jointWinners') return 'Joint winners';
    if (key === 'match:tieBreak.shortFirstTry') return 'First try';
    if (key === 'match:tieBreak.shortExtraTime') return 'Extra time';
    if (key === 'match:tieBreak.shortDropKicks') return `Drop kicks ${opts.home}-${opts.away}`;
    if (key === 'match:tieBreak.shortCoinToss') return 'Coin toss';
    return opts.defaultValue ?? key;
};

test('getMatchOutcome identifies winner and loser for completed scored matches', () => {
    const outcome = getMatchOutcome({
        status: 'COMPLETED',
        homeTeamId: 'home-1',
        awayTeamId: 'away-1',
        homeScore: 28,
        awayScore: 0,
    });
    assert.equal(outcome.hasScores, true);
    assert.equal(outcome.isCompleted, true);
    assert.equal(outcome.isHomeWinner, true);
    assert.equal(outcome.isAwayWinner, false);
    assert.equal(outcome.isTie, false);
    assert.equal(outcome.isJointWinner, false);
});

test('getMatchOutcome marks leading side during LIVE match without requiring completed status', () => {
    const outcome = getMatchOutcome({
        status: 'ONGOING',
        homeTeamId: 'home-1',
        awayTeamId: 'away-1',
        homeScore: 14,
        awayScore: 7,
    });
    assert.equal(outcome.hasScores, true);
    assert.equal(outcome.isLive, true);
    assert.equal(outcome.isCompleted, false);
    assert.equal(outcome.isHomeWinner, true);
    assert.equal(outcome.isAwayWinner, false);
    assert.equal(outcome.isTie, false);
});

test('getMatchOutcome resolves walkover without scores using winnerTeamId', () => {
    const outcome = getMatchOutcome({
        status: 'COMPLETED',
        resultType: 'WALKOVER',
        homeTeamId: 'home-1',
        awayTeamId: 'away-1',
        winnerTeamId: 'away-1',
    });
    assert.equal(outcome.hasScores, false);
    assert.equal(outcome.isCompleted, true);
    assert.equal(outcome.isHomeWinner, false);
    assert.equal(outcome.isAwayWinner, true);
    assert.equal(outcome.isTie, false);
});

test('getMatchOutcome resolves level draw, tie-breaker winnerTeamId, and joint winners', () => {
    const draw = getMatchOutcome({
        status: 'COMPLETED',
        homeTeamId: 'home-1',
        awayTeamId: 'away-1',
        homeScore: 12,
        awayScore: 12,
    });
    assert.equal(draw.isTie, true);
    assert.equal(draw.isHomeWinner, false);
    assert.equal(draw.isAwayWinner, false);

    const tieBreak = getMatchOutcome({
        status: 'COMPLETED',
        homeTeamId: 'home-1',
        awayTeamId: 'away-1',
        homeScore: 12,
        awayScore: 12,
        decidedBy: 'DROP_KICKS',
        winnerTeamId: 'home-1',
        dropKicksHome: 2,
        dropKicksAway: 1,
    });
    assert.equal(tieBreak.isTie, false);
    assert.equal(tieBreak.isHomeWinner, true);
    assert.equal(tieBreak.isAwayWinner, false);

    const joint = getMatchOutcome({
        status: 'COMPLETED',
        homeTeamId: 'home-1',
        awayTeamId: 'away-1',
        homeScore: 7,
        awayScore: 7,
        decidedBy: 'JOINT_WINNERS',
    });
    assert.equal(joint.isJointWinner, true);
    assert.equal(joint.isHomeWinner, true);
    assert.equal(joint.isAwayWinner, true);
});

test('formatShortTieBreak formats all decidedBy variants', () => {
    assert.equal(formatShortTieBreak({}, enT), null);
    assert.equal(formatShortTieBreak({ decidedBy: 'JOINT_WINNERS' }, enT), 'Joint winners');
    assert.equal(formatShortTieBreak({ decidedBy: 'FIRST_TRY' }, enT), 'First try');
    assert.equal(formatShortTieBreak({ decidedBy: 'EXTRA_TIME' }, enT), 'Extra time');
    assert.equal(
        formatShortTieBreak({ decidedBy: 'DROP_KICKS', dropKicksHome: 3, dropKicksAway: 2 }, enT),
        'Drop kicks 3-2'
    );
    assert.equal(formatShortTieBreak({ decidedBy: 'COIN_TOSS' }, enT), 'Coin toss');
});
