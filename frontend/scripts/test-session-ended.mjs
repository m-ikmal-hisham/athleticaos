import test from 'node:test';
import assert from 'node:assert/strict';
import {
    SESSION_STARTED_AT_KEY,
    SESSION_TAB_KEY,
    clearSessionMarker,
    createForbiddenSessionCoordinator,
    decideSessionCheckOutcome,
    isSessionCheckUrl,
    markSessionStarted,
    readSessionCheckParams,
} from '../src/utils/sessionLifecycle.ts';

function memoryStorage() {
    const map = new Map();
    return {
        getItem(key) {
            return map.has(key) ? map.get(key) : null;
        },
        setItem(key, value) {
            map.set(key, String(value));
        },
        removeItem(key) {
            map.delete(key);
        },
        snapshot() {
            return Object.fromEntries(map.entries());
        },
    };
}

function throwingStorage() {
    return {
        getItem() {
            throw new Error('storage blocked');
        },
        setItem() {
            throw new Error('storage blocked');
        },
        removeItem() {
            throw new Error('storage blocked');
        },
    };
}

test('session marker stores only timestamp and tab flag, keeps first sign-in time, and clears cleanly', () => {
    const local = memoryStorage();
    const session = memoryStorage();
    const firstSignIn = 1_700_000_000_000;

    markSessionStarted({ preserveExisting: false, now: firstSignIn, local, session });
    assert.deepEqual(local.snapshot(), { [SESSION_STARTED_AT_KEY]: String(firstSignIn) });
    assert.deepEqual(session.snapshot(), { [SESSION_TAB_KEY]: '1' });

    // A later session check preserves the first sign-in time
    markSessionStarted({ preserveExisting: true, now: firstSignIn + 600_000, local, session });
    assert.equal(local.getItem(SESSION_STARTED_AT_KEY), String(firstSignIn));

    const params = readSessionCheckParams({ now: firstSignIn + 15 * 60_000, local, session });
    assert.deepEqual(params, { signedInMinutes: 15, sameTab: true });

    // Fresh tab (empty sessionStorage) reports sameTab: false
    const freshTab = memoryStorage();
    assert.deepEqual(
        readSessionCheckParams({ now: firstSignIn + 20 * 60_000, local, session: freshTab }),
        { signedInMinutes: 20, sameTab: false },
    );

    // Clamps elapsed minutes to 0..100000
    assert.deepEqual(
        readSessionCheckParams({ now: firstSignIn - 120_000, local, session }),
        { signedInMinutes: 0, sameTab: true },
    );
    assert.deepEqual(
        readSessionCheckParams({ now: firstSignIn + 200_000 * 60_000, local, session }),
        { signedInMinutes: 100000, sameTab: true },
    );

    clearSessionMarker({ local, session });
    assert.equal(readSessionCheckParams({ now: firstSignIn + 60_000, local, session }), null);
});

test('session marker carries on without error when storage is unavailable or throws', () => {
    const blocked = throwingStorage();
    assert.doesNotThrow(() => markSessionStarted({ local: blocked, session: blocked }));
    assert.doesNotThrow(() => clearSessionMarker({ local: blocked, session: blocked }));
    assert.equal(readSessionCheckParams({ local: blocked, session: blocked }), null);
    assert.equal(readSessionCheckParams({ local: null, session: null }), null);
});

test('decideSessionCheckOutcome distinguishes ended, guest, still signed in, and network errors', () => {
    // Boot check: 204 with sign-in time -> ended-redirect
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'unauthenticated' },
            { wasAuthenticated: false, wasSessionEnded: false, hadSignInTime: true, stayOnPage: false },
        ),
        'ended-redirect',
    );

    // Boot check: 204 with no sign-in time (first-time visitor or normal sign-out) -> guest
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'unauthenticated' },
            { wasAuthenticated: false, wasSessionEnded: false, hadSignInTime: false, stayOnPage: false },
        ),
        'guest',
    );

    // Boot check: 200 -> update-authenticated
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'ok' },
            { wasAuthenticated: false, wasSessionEnded: false, hadSignInTime: true, stayOnPage: false },
        ),
        'update-authenticated',
    );

    // After a 403 while signed in: 200 leaves store untouched (do not replace user)
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'ok' },
            { wasAuthenticated: true, wasSessionEnded: false, hadSignInTime: true, stayOnPage: true },
        ),
        'keep-authenticated',
    );

    // After a 403 while signed in: 204 -> ended-stay (show dialog, keep page)
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'unauthenticated' },
            { wasAuthenticated: true, wasSessionEnded: false, hadSignInTime: true, stayOnPage: true },
        ),
        'ended-stay',
    );

    // After a new sign-in in another tab: 200 clears sessionEnded without replacing user
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'ok' },
            { wasAuthenticated: true, wasSessionEnded: true, hadSignInTime: false, stayOnPage: true },
        ),
        'clear-session-ended',
    );

    // Network or server error while signed in must not sign out
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'error' },
            { wasAuthenticated: true, wasSessionEnded: false, hadSignInTime: true, stayOnPage: false },
        ),
        'keep-authenticated',
    );
    assert.equal(
        decideSessionCheckOutcome(
            { kind: 'error' },
            { wasAuthenticated: true, wasSessionEnded: false, hadSignInTime: true, stayOnPage: true },
        ),
        'keep-authenticated',
    );
});

test('many 403s at once run only one session check', async () => {
    let checks = 0;
    let release;
    const gate = new Promise((resolve) => {
        release = resolve;
    });

    const coordinator = createForbiddenSessionCoordinator({
        isAuthenticated: () => true,
        isSessionEnded: () => false,
        isLoggingOut: () => false,
        checkSession: async () => {
            checks += 1;
            await gate;
        },
    });

    const p1 = coordinator.handleForbidden('GET');
    const p2 = coordinator.handleForbidden('GET');
    const p3 = coordinator.handleForbidden('POST');
    assert.equal(checks, 1);

    release();
    await Promise.all([p1, p2, p3]);
    assert.equal(checks, 1);
});

test('a 200 after a 403 leaves the store state untouched', async () => {
    const initialUser = { id: 'u1', email: 'admin@example.com' };
    const state = {
        user: initialUser,
        isAuthenticated: true,
        sessionEnded: false,
        sessionEndedDialogOpen: false,
        isLoggingOut: false,
    };
    let storeWrites = 0;

    const coordinator = createForbiddenSessionCoordinator({
        isAuthenticated: () => state.isAuthenticated,
        isSessionEnded: () => state.sessionEnded,
        isLoggingOut: () => state.isLoggingOut,
        checkSession: async () => {
            const outcome = decideSessionCheckOutcome(
                { kind: 'ok' },
                {
                    wasAuthenticated: state.isAuthenticated,
                    wasSessionEnded: state.sessionEnded,
                    hadSignInTime: true,
                    stayOnPage: true,
                },
            );
            if (outcome !== 'keep-authenticated') {
                storeWrites += 1;
            }
        },
    });

    await coordinator.handleForbidden('POST');
    assert.equal(storeWrites, 0);
    assert.strictEqual(state.user, initialUser);
    assert.equal(state.isAuthenticated, true);
    assert.equal(state.sessionEnded, false);
    assert.equal(state.sessionEndedDialogOpen, false);
});

test('after staying on page: GET 403 is ignored, failed save checks again, and sign-in in another tab clears ended state', async () => {
    const initialUser = { id: 'u1', email: 'admin@example.com' };
    const state = {
        user: initialUser,
        isAuthenticated: true,
        sessionEnded: true,
        sessionEndedDialogOpen: false,
        isLoggingOut: false,
    };
    let checks = 0;
    let nextResult = { kind: 'unauthenticated' };

    const coordinator = createForbiddenSessionCoordinator({
        isAuthenticated: () => state.isAuthenticated,
        isSessionEnded: () => state.sessionEnded,
        isLoggingOut: () => state.isLoggingOut,
        checkSession: async () => {
            checks += 1;
            const outcome = decideSessionCheckOutcome(nextResult, {
                wasAuthenticated: state.isAuthenticated,
                wasSessionEnded: state.sessionEnded,
                hadSignInTime: false,
                stayOnPage: true,
            });
            if (outcome === 'ended-stay') {
                state.sessionEnded = true;
                state.sessionEndedDialogOpen = true;
            } else if (outcome === 'clear-session-ended') {
                state.sessionEnded = false;
                state.sessionEndedDialogOpen = false;
            }
        },
    });

    // Background GET 403 is ignored and does not reopen the dialog
    await coordinator.handleForbidden('GET');
    await coordinator.handleForbidden('get');
    assert.equal(checks, 0);
    assert.equal(state.sessionEndedDialogOpen, false);

    // Failed write (POST/PUT/PATCH/DELETE) checks again and reopens dialog if still ended
    await coordinator.handleForbidden('POST');
    assert.equal(checks, 1);
    assert.equal(state.sessionEnded, true);
    assert.equal(state.sessionEndedDialogOpen, true);

    // User clicks "Stay on this page" again, then signs in in another tab and retries a PATCH
    state.sessionEndedDialogOpen = false;
    nextResult = { kind: 'ok' };
    await coordinator.handleForbidden('patch');
    assert.equal(checks, 2);
    assert.equal(state.sessionEnded, false);
    assert.equal(state.sessionEndedDialogOpen, false);
    assert.strictEqual(state.user, initialUser);
});

test('a 403 during sign-out is ignored', async () => {
    let checks = 0;
    const coordinator = createForbiddenSessionCoordinator({
        isAuthenticated: () => true,
        isSessionEnded: () => false,
        isLoggingOut: () => true,
        checkSession: async () => {
            checks += 1;
        },
    });

    await coordinator.handleForbidden('GET');
    await coordinator.handleForbidden('POST');
    assert.equal(checks, 0);
});

test('isSessionCheckUrl matches /auth/me with or without query string and ignores other endpoints', () => {
    assert.equal(isSessionCheckUrl('/auth/me'), true);
    assert.equal(isSessionCheckUrl('/auth/me?signedInMinutes=5&sameTab=true'), true);
    assert.equal(isSessionCheckUrl('/api/v1/auth/me'), true);
    assert.equal(isSessionCheckUrl('/auth/me/roles'), false);
    assert.equal(isSessionCheckUrl('/players'), false);
    assert.equal(isSessionCheckUrl(undefined), false);
});
