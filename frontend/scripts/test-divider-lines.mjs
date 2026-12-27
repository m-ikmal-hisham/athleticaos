import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, dirname, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import tailwindConfig from '../tailwind.config.js';

// #275 ST-84: prevent broken Tailwind opacity modifiers on plain var() border/divide
// colours and /8 opacity modifiers, and keep .glass-card-surface solid in theme.css.

const __dirname = dirname(fileURLToPath(import.meta.url));
const srcDir = join(__dirname, '../src');
const themeCssPath = join(srcDir, 'styles/theme.css');
const publicTournamentDetailPath = join(srcDir, 'pages/public/TournamentDetail.tsx');

const TOKEN_RE = /[A-Za-z0-9_:\[\]\/.#%-]+/g;
const PLAIN_VAR_COLOR_RE =
    /^(?:border|divide)-(?:[tlbrxy]-)?(?:line-subtle|line-strong|border|input|muted-foreground|muted|foreground|background|surface-[a-z0-9-]+|content-[a-z0-9-]+|card|accent)\/\d+$/;
const SLASH_8_RE = /^(?:border|divide)-[a-z0-9-]+\/8$/;

function getAllTsxFiles(dir) {
    let files = [];
    for (const entry of readdirSync(dir)) {
        const fullPath = join(dir, entry);
        if (statSync(fullPath).isDirectory()) {
            files = files.concat(getAllTsxFiles(fullPath));
        } else if (entry.endsWith('.tsx')) {
            files.push(fullPath);
        }
    }
    return files.sort();
}

function findBadDividerClasses(code) {
    const violations = [];
    const lines = code.split(/\r?\n/);

    for (let i = 0; i < lines.length; i++) {
        const tokens = lines[i].match(TOKEN_RE) || [];
        for (const token of tokens) {
            const base = token.split(':').pop();
            if (PLAIN_VAR_COLOR_RE.test(base) || SLASH_8_RE.test(base)) {
                violations.push({ line: i + 1, token });
            }
        }
    }

    return violations;
}

function extractSurfaceRuleBodies(css) {
    const stripped = css.replace(/\/\*[\s\S]*?\*\//g, '');
    const bodies = [];
    const stack = [];
    let selectorStart = 0;

    for (let i = 0; i < stripped.length; i++) {
        const ch = stripped[i];
        if (ch === '{') {
            const header = stripped.slice(selectorStart, i).trim();
            stack.push({ header, bodyStart: i + 1, hasChildBlock: false });
            if (stack.length > 1) {
                stack[stack.length - 2].hasChildBlock = true;
            }
            selectorStart = i + 1;
        } else if (ch === '}') {
            const block = stack.pop();
            if (block && !block.hasChildBlock && block.header.includes('.glass-card-surface')) {
                bodies.push({
                    selector: block.header,
                    body: stripped.slice(block.bodyStart, i),
                });
            }
            selectorStart = i + 1;
        } else if (ch === ';') {
            selectorStart = i + 1;
        }
    }

    return bodies;
}

function checkThemeCss(css) {
    const glassCardVars = css.match(/--glass-card-[a-z0-9-]*/gi) || [];
    const surfaceRules = extractSurfaceRuleBodies(css);
    const badSurfaceRules = [];

    for (const rule of surfaceRules) {
        if (/gradient/i.test(rule.body)) {
            badSurfaceRules.push(`${rule.selector}: contains gradient`);
        }
        if (/backdrop-filter/i.test(rule.body)) {
            badSurfaceRules.push(`${rule.selector}: contains backdrop-filter`);
        }
    }

    return {
        glassCardVars,
        surfaceRuleCount: surfaceRules.length,
        badSurfaceRules,
    };
}

test('self-check: catches bad divider classes and glass card CSS, allows good ones', () => {
    const badSample = [
        '<div className="border-t border-border/50" />',
        '<div className="border-b border-line-subtle/80" />',
        '<div className="divide-y divide-line-subtle/50" />',
        '<div className="border border-muted/30" />',
        '<div className="border border-surface-card/50" />',
        '<div className="border border-content-secondary/40" />',
        '<div className="border border-card/50" />',
        '<div className="border border-accent/50" />',
        '<div className="border-t dark:border-black/8" />',
        '<div className="divide-y divide-white/8" />',
    ].join('\n');

    const badHits = findBadDividerClasses(badSample);
    assert.equal(badHits.length, 10, `expected 10 bad hits, got ${badHits.length}`);
    assert.deepEqual(
        badHits.map((h) => `${h.line}:${h.token}`),
        [
            '1:border-border/50',
            '2:border-line-subtle/80',
            '3:divide-line-subtle/50',
            '4:border-muted/30',
            '5:border-surface-card/50',
            '6:border-content-secondary/40',
            '7:border-card/50',
            '8:border-accent/50',
            '9:dark:border-black/8',
            '10:divide-white/8',
        ],
    );

    const goodSample = [
        '<div className="border-t border-border" />',
        '<div className="border-b border-line-subtle" />',
        '<div className="border border-line-strong" />',
        '<div className="divide-y divide-line-subtle" />',
        '<div className="border-t border-black/10 dark:border-white/10" />',
        '<div className="border border-slate-200/80" />',
        '<div className="border border-navy/20 border-accent-text/20" />',
    ].join('\n');

    assert.deepEqual(findBadDividerClasses(goodSample), []);

    const badCss = `
        :root { --glass-card-bg: rgb(255 255 255 / 0.8); }
        @supports (backdrop-filter: blur(12px)) {
            [data-animated-bg="on"] .glass-card-surface {
                background: linear-gradient(135deg, #fff 0%, #eee 100%);
                backdrop-filter: blur(12px);
            }
        }
    `;
    const badCssResult = checkThemeCss(badCss);
    assert.ok(badCssResult.glassCardVars.length > 0);
    assert.equal(badCssResult.badSurfaceRules.length, 2);

    const goodCss = `
        .glass-card-surface {
            background-color: var(--surface-card);
            border: 1px solid var(--line-subtle);
        }
        a.glass-card-surface:hover {
            border-color: var(--line-strong);
        }
    `;
    const goodCssResult = checkThemeCss(goodCss);
    assert.deepEqual(goodCssResult.glassCardVars, []);
    assert.equal(goodCssResult.surfaceRuleCount, 2);
    assert.deepEqual(goodCssResult.badSurfaceRules, []);
});

test('src/**/*.tsx has no broken var() opacity or /8 border/divide classes', (t) => {
    const files = getAllTsxFiles(srcDir);
    let scannedFiles = 0;
    const violations = [];

    for (const filePath of files) {
        scannedFiles++;
        const relPath = relative(srcDir, filePath).replace(/\\/g, '/');
        const code = readFileSync(filePath, 'utf8');
        for (const hit of findBadDividerClasses(code)) {
            violations.push(`${relPath}:${hit.line} ${hit.token}`);
        }
    }

    t.diagnostic(`Scanned ${scannedFiles} .tsx files in src`);
    assert.ok(scannedFiles > 0, 'expected to scan .tsx files in src');
    assert.deepEqual(
        violations,
        [],
        `Broken border/divide opacity classes found:\n${violations.join('\n')}`,
    );
});

test('theme.css has no --glass-card- variables and .glass-card-surface stays solid', () => {
    const css = readFileSync(themeCssPath, 'utf8');
    const result = checkThemeCss(css);

    assert.deepEqual(
        result.glassCardVars,
        [],
        `Found --glass-card- variables in theme.css: ${result.glassCardVars.join(', ')}`,
    );
    assert.ok(result.surfaceRuleCount > 0, 'expected at least one .glass-card-surface rule in theme.css');
    assert.deepEqual(
        result.badSurfaceRules,
        [],
        `Found non-solid .glass-card-surface rules in theme.css:\n${result.badSurfaceRules.join('\n')}`,
    );
});

test('tailwind.config.js sets borderColor DEFAULT to var(--line-subtle)', () => {
    assert.equal(
        tailwindConfig?.theme?.extend?.borderColor?.DEFAULT,
        'var(--line-subtle)',
        'expected theme.extend.borderColor.DEFAULT to be var(--line-subtle)',
    );
});

test('pages/public/TournamentDetail.tsx has no dark:bg-slate-900/40 or dark:bg-slate-900/50', () => {
    const source = readFileSync(publicTournamentDetailPath, 'utf8');
    assert.equal(source.includes('dark:bg-slate-900/40'), false, 'found dark:bg-slate-900/40');
    assert.equal(source.includes('dark:bg-slate-900/50'), false, 'found dark:bg-slate-900/50');
});
