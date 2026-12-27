import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { isTeamStateRequired } from '../src/utils/teamState.ts';

const __dirname = dirname(fileURLToPath(import.meta.url));
const localesDir = join(__dirname, '../src/i18n/locales');

test('isTeamStateRequired for Malaysia across all five team types', () => {
    assert.equal(isTeamStateRequired('MY', 'CLUB'), true);
    assert.equal(isTeamStateRequired('MY', 'SCHOOL'), true);
    assert.equal(isTeamStateRequired('MY', 'STATE'), true);
    assert.equal(isTeamStateRequired('MY', 'INVITATIONAL'), true);
    assert.equal(isTeamStateRequired('MY', 'NATIONAL'), false);
});

test('isTeamStateRequired for non-Malaysia and empty country', () => {
    assert.equal(isTeamStateRequired('SG', 'NATIONAL'), false);
    assert.equal(isTeamStateRequired('SG', 'CLUB'), false);
    assert.equal(isTeamStateRequired('', 'CLUB'), false);
    assert.equal(isTeamStateRequired('', 'NATIONAL'), false);
});

test('form.noState exists in both EN and MS teams locales', () => {
    const en = JSON.parse(readFileSync(join(localesDir, 'en/teams.json'), 'utf8'));
    const ms = JSON.parse(readFileSync(join(localesDir, 'ms/teams.json'), 'utf8'));

    assert.equal(en.form?.noState, 'No state');
    assert.equal(ms.form?.noState, 'Tiada negeri');
});
