import test from 'node:test';
import assert from 'node:assert/strict';
import { isSecondYellowRedCard, resolveSubstitutionInName } from '../src/utils/matchMoments.ts';

test('resolveSubstitutionInName prefers playerInName, falls back to notes, and returns empty when missing', () => {
    assert.equal(
        resolveSubstitutionInName({
            eventType: 'SUBSTITUTION',
            playerInName: 'Chong Wei',
            notes: 'OUT: Ali | IN: Legacy Name',
        }),
        'Chong Wei',
    );
    assert.equal(
        resolveSubstitutionInName({
            eventType: 'SUBSTITUTION',
            playerInName: 'Chong Wei',
        }),
        'Chong Wei',
    );
    assert.equal(
        resolveSubstitutionInName({
            eventType: 'SUBSTITUTION',
            notes: 'OUT: Ali Ahmad | IN: Bala Subra',
        }),
        'Bala Subra',
    );
    assert.equal(
        resolveSubstitutionInName({
            eventType: 'SUBSTITUTION',
            playerInName: null,
        }),
        '',
    );
    assert.equal(
        resolveSubstitutionInName({
            eventType: 'TRY',
            playerInName: 'Chong Wei',
            notes: 'OUT: Ali | IN: Bala',
        }),
        '',
    );
});

test('isSecondYellowRedCard prefers secondYellow boolean, falls back to notes, and stays false for non-red cards', () => {
    assert.equal(
        isSecondYellowRedCard({
            eventType: 'RED_CARD',
            secondYellow: true,
        }),
        true,
    );
    assert.equal(
        isSecondYellowRedCard({
            eventType: 'RED_CARD',
            secondYellow: false,
            notes: 'Automatic red card: second yellow card in match',
        }),
        false,
    );
    assert.equal(
        isSecondYellowRedCard({
            eventType: 'RED_CARD',
            notes: 'Automatic red card: second yellow card in match',
        }),
        true,
    );
    assert.equal(
        isSecondYellowRedCard({
            eventType: 'RED_CARD',
            notes: 'High tackle',
        }),
        false,
    );
    assert.equal(
        isSecondYellowRedCard({
            eventType: 'YELLOW_CARD',
            secondYellow: true,
            notes: 'Automatic red card',
        }),
        false,
    );
});
