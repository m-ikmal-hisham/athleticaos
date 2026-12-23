import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

// #198 ST-36 phone tables: admin tables and RosterList switch to RecordCard on compact viewports,
// and RecordCard never enforces a fixed or minimum width above 320px.

const __dirname = dirname(fileURLToPath(import.meta.url));
const srcDir = join(__dirname, '../src');

const CARD_TABLE_FILES = [
    'pages/dashboard/PeopleDirectory.tsx',
    'pages/dashboard/Activity.tsx',
    'pages/dashboard/Officials.tsx',
    'components/roster/RosterManagement.tsx',
    'pages/dashboard/MatchDetail.tsx',
    'pages/dashboard/competitions/SeasonDetail.tsx',
    'pages/dashboard/organisations/OrganisationDetail.tsx',
    'components/RosterList.tsx',
];

function parseTsx(filePath) {
    const code = readFileSync(filePath, 'utf8');
    const sf = ts.createSourceFile(filePath, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
    return { code, sf };
}

test('each table view in #198 ST-36 and RosterList uses useIsCompactViewport and RecordCard', () => {
    const failures = [];

    for (const relPath of CARD_TABLE_FILES) {
        const { sf } = parseTsx(join(srcDir, relPath));
        let importsCompactHook = false;
        let callsCompactHook = false;
        let importsRecordCard = false;
        let rendersRecordCard = false;

        const visit = (node) => {
            if (ts.isImportDeclaration(node) && node.importClause?.namedBindings && ts.isNamedImports(node.importClause.namedBindings)) {
                for (const spec of node.importClause.namedBindings.elements) {
                    const name = (spec.propertyName ?? spec.name).text;
                    if (name === 'useIsCompactViewport') importsCompactHook = true;
                    if (name === 'RecordCard') importsRecordCard = true;
                }
            }
            if (ts.isCallExpression(node) && ts.isIdentifier(node.expression) && node.expression.text === 'useIsCompactViewport') {
                callsCompactHook = true;
            }
            if (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) {
                if (node.tagName.getText(sf) === 'RecordCard') {
                    rendersRecordCard = true;
                }
            }
            ts.forEachChild(node, visit);
        };
        visit(sf);

        const missing = [];
        if (!importsCompactHook || !callsCompactHook) missing.push('useIsCompactViewport');
        if (!importsRecordCard || !rendersRecordCard) missing.push('RecordCard');
        if (missing.length > 0) {
            failures.push(`${relPath}: missing ${missing.join(', ')}`);
        }
    }

    assert.deepEqual(failures, [], `Table files missing phone card wiring:\n${failures.join('\n')}`);
});

test('RecordCard has no fixed or minimum width above 320px and no font-mono or shadows', () => {
    const recordCardPath = join(srcDir, 'components/RecordCard.tsx');
    const { code } = parseTsx(recordCardPath);
    const violations = [];

    // Tailwind arbitrary width/min-width: w-[350px], min-w-[24rem], etc.
    for (const m of code.matchAll(/(?:^|[\s"'`:])((?:min-)?w-\[(\d+(?:\.\d+)?)(px|rem)\])/g)) {
        const [, token, numStr, unit] = m;
        const px = unit === 'px' ? parseFloat(numStr) : parseFloat(numStr) * 16;
        if (px > 320) violations.push(`width > 320px: ${token}`);
    }

    // Tailwind numeric spacing width/min-width: w-96 (384px), min-w-96, etc. (80 * 4px = 320px)
    for (const m of code.matchAll(/(?:^|[\s"'`:])((?:min-)?w-(\d+))(?=$|[\s"'`\}])/g)) {
        const [, token, numStr] = m;
        if (parseInt(numStr, 10) * 4 > 320) violations.push(`width > 320px: ${token}`);
    }

    // Tailwind keyword widths that can exceed 320px
    for (const m of code.matchAll(/(?:^|[\s"'`:])((?:min-)?w-screen|min-w-max)(?=$|[\s"'`\}])/g)) {
        violations.push(`unbounded width: ${m[1]}`);
    }

    // Inline style width / minWidth
    for (const m of code.matchAll(/\b(?:minWidth|width)\s*:\s*(?:(\d+(?:\.\d+)?)|['"](\d+(?:\.\d+)?)(px|rem)['"])/g)) {
        const px = m[1]
            ? parseFloat(m[1])
            : m[3] === 'px'
                ? parseFloat(m[2])
                : parseFloat(m[2]) * 16;
        if (px > 320) violations.push(`inline width > 320px: ${m[0]}`);
    }

    // Design guardrails for RecordCard
    if (/\bfont-mono\b/.test(code)) violations.push('uses font-mono');
    if (/(?:^|[\s"'`:])shadow-[a-z0-9[\]-]+/.test(code)) violations.push('uses shadow-*');

    assert.deepEqual(violations, [], `RecordCard layout violations:\n${violations.join('\n')}`);
});

test('RecordCard title/subtitle and Stats.tsx do not use overflow-wrap:anywhere', () => {
    const violations = [];

    const statsPath = join(srcDir, 'pages/dashboard/Stats.tsx');
    const { code: statsCode } = parseTsx(statsPath);
    if (statsCode.includes('overflow-wrap:anywhere')) {
        violations.push('pages/dashboard/Stats.tsx uses overflow-wrap:anywhere');
    }

    const recordCardPath = join(srcDir, 'components/RecordCard.tsx');
    const { sf: rcSf } = parseTsx(recordCardPath);

    // Check STRETCHED_TRIGGER_CLASS and any JSX element outside <dd>
    const visit = (node, insideDd) => {
        if (ts.isVariableDeclaration(node) && ts.isIdentifier(node.name) && node.name.text === 'STRETCHED_TRIGGER_CLASS') {
            if (node.initializer && node.initializer.getText(rcSf).includes('overflow-wrap:anywhere')) {
                violations.push('components/RecordCard.tsx title trigger uses overflow-wrap:anywhere');
            }
        }
        const isDd =
            (ts.isJsxOpeningElement(node) || ts.isJsxElement(node)) &&
            (ts.isJsxElement(node)
                ? node.openingElement.tagName.getText(rcSf) === 'dd'
                : node.tagName.getText(rcSf) === 'dd');

        if ((ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) && !insideDd && !isDd) {
            const classAttr = node.attributes.properties
                .filter(ts.isJsxAttribute)
                .find((a) => a.name.getText(rcSf) === 'className');
            if (classAttr?.initializer?.getText(rcSf).includes('overflow-wrap:anywhere')) {
                const { line } = rcSf.getLineAndCharacterOfPosition(node.getStart(rcSf));
                violations.push(`components/RecordCard.tsx:${line + 1} uses overflow-wrap:anywhere outside <dd>`);
            }
        }

        ts.forEachChild(node, (child) => visit(child, insideDd || isDd));
    };
    visit(rcSf, false);

    assert.deepEqual(violations, [], `overflow-wrap:anywhere violations:\n${violations.join('\n')}`);
});
