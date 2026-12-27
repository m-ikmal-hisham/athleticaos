import test from 'node:test';
import assert from 'node:assert/strict';
import { formatActivitySummary } from '../src/utils/activitySummary.ts';

test('formatActivitySummary formats counts when no search is active', () => {
    assert.equal(
        formatActivitySummary({ shownCount: 0, loadedCount: 0, totalCount: 0, hasSearch: false }),
        'Showing 0 of 0 entries',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 1, loadedCount: 1, totalCount: 1, hasSearch: false }),
        'Showing 1 of 1 entry',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 20, loadedCount: 20, totalCount: 45, hasSearch: false }),
        'Showing 20 of 45 entries',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 5, loadedCount: 5, totalCount: 5, hasSearch: false }),
        'Showing 5 of 5 entries',
    );
});

test('formatActivitySummary formats counts when a search is active', () => {
    assert.equal(
        formatActivitySummary({ shownCount: 0, loadedCount: 0, totalCount: 0, hasSearch: true }),
        '0 of the latest 0 entries match',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 0, loadedCount: 1, totalCount: 1, hasSearch: true }),
        '0 of the latest 1 entry match',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 1, loadedCount: 1, totalCount: 1, hasSearch: true }),
        '1 of the latest 1 entry matches',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 0, loadedCount: 20, totalCount: 45, hasSearch: true }),
        '0 of the latest 20 entries match',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 1, loadedCount: 20, totalCount: 45, hasSearch: true }),
        '1 of the latest 20 entries matches',
    );
    assert.equal(
        formatActivitySummary({ shownCount: 4, loadedCount: 20, totalCount: 45, hasSearch: true }),
        '4 of the latest 20 entries match',
    );
});
