import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, dirname, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

// #268 plain cards: prevent decorative coloured borders, edge strips, thin gradients,
// vertical accent bars beside headings, see-through cards, and hanging badges from creeping back.

const __dirname = dirname(fileURLToPath(import.meta.url));
const srcDir = join(__dirname, '../src');

const SOLID_CARD_PREFIXES = [
    'components/content/',
    'pages/public/components/',
];

const ALLOW_LIST = [
    {
        file: 'pages/dashboard/MatchDetail.tsx',
        rule: 'thick-border',
        match: 'border-l-2',
        reason: 'Vertical timeline line in the MatchDetail momentum feed (#268 leave-alone)',
    },
    {
        file: 'pages/public/match/MatchStatsSection.tsx',
        rule: 'heading-bar',
        match: 'left-1/2',
        reason: 'Centre divider line on the comparison stat bar (#268 leave-alone)',
    },
];

const TOKEN_RE = /[A-Za-z0-9_:\[\]\/.#%-]+/g;
const stripVariant = (tok) => tok.split(':').pop();

const NON_COLOR_BORDER = new Set([
    'border', 'border-0', 'border-2', 'border-4', 'border-8',
    'border-t', 'border-b', 'border-l', 'border-r', 'border-x', 'border-y',
    'border-t-0', 'border-t-2', 'border-t-4', 'border-t-8',
    'border-b-0', 'border-b-2', 'border-b-4', 'border-b-8',
    'border-l-0', 'border-l-2', 'border-l-4', 'border-l-8',
    'border-r-0', 'border-r-2', 'border-r-4', 'border-r-8',
    'border-x-0', 'border-x-2', 'border-x-4', 'border-x-8',
    'border-y-0', 'border-y-2', 'border-y-4', 'border-y-8',
    'border-solid', 'border-dashed', 'border-dotted', 'border-double', 'border-hidden', 'border-none',
    'border-collapse', 'border-separate', 'border-transparent', 'border-current', 'border-inherit',
]);

const NON_COLOR_BG = new Set([
    'bg-transparent', 'bg-none', 'bg-cover', 'bg-contain', 'bg-auto',
    'bg-center', 'bg-top', 'bg-bottom', 'bg-left', 'bg-right',
    'bg-repeat', 'bg-no-repeat', 'bg-repeat-x', 'bg-repeat-y', 'bg-repeat-round', 'bg-repeat-space',
    'bg-fixed', 'bg-local', 'bg-scroll',
]);

const isThickSingleBorder = (b) => /^border-(t|l)-(2|4|8)$/.test(b);
const isBorderColor = (b) =>
    b.startsWith('border-')
    && !NON_COLOR_BORDER.has(b)
    && !b.startsWith('border-spacing')
    && !b.startsWith('border-opacity');

function parsePx(match) {
    return match ? parseFloat(match[1]) : NaN;
}

const isThinHeight = (b) =>
    /^h-(px|0\.5|1|1\.5)$/.test(b)
    || parsePx(b.match(/^h-\[(\d+(?:\.\d+)?)px\]$/)) <= 6;

const isThinWidth = (b) =>
    /^w-(px|0\.5|1|1\.5)$/.test(b)
    || parsePx(b.match(/^w-\[(\d+(?:\.\d+)?)px\]$/)) <= 6;

const isHeadingBarWidth = (b) =>
    /^w-(0\.5|1|1\.5)$/.test(b)
    || parsePx(b.match(/^w-\[(\d+(?:\.\d+)?)px\]$/)) <= 6;

function isTallEnoughForHeadingBar(b) {
    if (b === 'h-full' || b === 'h-screen' || b === 'h-dvh' || b === 'h-svh' || b === 'h-lvh') return true;
    const scaleMatch = b.match(/^h-(\d+(?:\.\d+)?)$/);
    if (scaleMatch) return parseFloat(scaleMatch[1]) >= 4;
    const pxMatch = b.match(/^h-\[(\d+(?:\.\d+)?)px\]$/);
    if (pxMatch) return parseFloat(pxMatch[1]) >= 16;
    const remMatch = b.match(/^h-\[(\d+(?:\.\d+)?)rem\]$/);
    if (remMatch) return parseFloat(remMatch[1]) >= 1;
    return false;
}

const isBgClass = (b) =>
    b.startsWith('bg-')
    && !NON_COLOR_BG.has(b)
    && !b.startsWith('bg-clip-')
    && !b.startsWith('bg-origin-')
    && !b.startsWith('bg-opacity-')
    && !b.startsWith('bg-blend-');

const LARGE_RADIUS = new Set(['rounded-xl', 'rounded-2xl', 'rounded-3xl', 'rounded-full']);
const isLargeRadius = (b) =>
    LARGE_RADIUS.has(b)
    || parsePx(b.match(/^rounded-\[(\d+(?:\.\d+)?)px\]$/)) >= 12;

const isSeeThroughCardFill = (b) => /^bg-(?:white|slate-900)\/\d+$/.test(b);
const isVisibleBorder = (b) =>
    b === 'border'
    || (/^border-(?:[tlbrxy]-)?[a-z0-9\[\]\/-]+$/.test(b) && b !== 'border-0' && b !== 'border-none');

function hasDynamicClassExpression(classAttr) {
    if (!classAttr || !classAttr.initializer || !ts.isJsxExpression(classAttr.initializer)) return false;
    const expr = classAttr.initializer.expression;
    if (!expr) return false;
    if (ts.isStringLiteral(expr) || ts.isNoSubstitutionTemplateLiteral(expr)) return false;
    return true;
}

function isEmptyJsxElement(openingOrSelfClosing) {
    if (ts.isJsxSelfClosingElement(openingOrSelfClosing)) return true;
    const parent = openingOrSelfClosing.parent;
    if (!parent || !ts.isJsxElement(parent)) return false;
    return parent.children.every((child) => {
        if (ts.isJsxText(child)) return child.text.trim() === '';
        if (ts.isJsxExpression(child)) return !child.expression;
        return false;
    });
}

function getAllFiles(dir) {
    let files = [];
    for (const entry of readdirSync(dir)) {
        const fullPath = join(dir, entry);
        if (statSync(fullPath).isDirectory()) files = files.concat(getAllFiles(fullPath));
        else if (entry.endsWith('.tsx')) files.push(fullPath);
    }
    return files;
}

test('TSX components do not use decorative coloured borders, edge strips, thin gradients, or heading bars', () => {
    const violations = [];
    const allowHitCounts = ALLOW_LIST.map(() => 0);
    let scannedFiles = 0;

    for (const filePath of getAllFiles(srcDir)) {
        scannedFiles++;
        const relPath = relative(srcDir, filePath).replace(/\\/g, '/');
        const code = readFileSync(filePath, 'utf8');
        const sf = ts.createSourceFile(filePath, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);

        const visit = (node) => {
            if (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) {
                const attrs = node.attributes.properties.filter(ts.isJsxAttribute);
                const classAttr = attrs.find((a) => a.name.getText(sf) === 'className');
                const styleAttr = attrs.find((a) => a.name.getText(sf) === 'style');
                const classText = classAttr?.initializer ? classAttr.initializer.getText(sf) : '';
                const styleText = styleAttr?.initializer ? styleAttr.initializer.getText(sf) : '';
                const rawTokens = classText.match(TOKEN_RE) || [];
                const baseTokens = rawTokens.map(stripVariant);
                const baseSet = new Set(baseTokens);

                const triggeredRules = [];

                // Rule 1: thick single-side border with a colour
                const thick = baseTokens.filter(isThickSingleBorder);
                const borderColors = baseTokens.filter(isBorderColor);
                if (thick.length > 0 && (borderColors.length > 0 || /border(?:Top|Left)?Color/.test(styleText))) {
                    triggeredRules.push({
                        rule: 'thick-border',
                        detail: `thick-border(${[...new Set(thick)].join(',')} + ${[...new Set(borderColors)].join(',') || 'style'})`,
                    });
                }

                // Rule 2: absolute strip along top or left edge of a card
                const hasAbs = baseSet.has('absolute');
                const isTopEdge = (baseSet.has('inset-x-0') && baseSet.has('top-0'))
                    || (baseSet.has('top-0') && baseSet.has('left-0') && baseSet.has('right-0'));
                const isLeftEdge = (baseSet.has('left-0') && baseSet.has('top-0') && baseSet.has('bottom-0'))
                    || (baseSet.has('left-0') && baseSet.has('inset-y-0'));
                const hasThinEdge = baseTokens.some(isThinHeight) || baseTokens.some(isThinWidth);
                const hasBg = baseTokens.some(isBgClass) || /\bbackground(?:Color|Image)?\s*:/.test(styleText);
                if (hasAbs && (isTopEdge || isLeftEdge) && hasThinEdge && hasBg) {
                    triggeredRules.push({
                        rule: 'absolute-edge-strip',
                        detail: 'absolute-edge-strip',
                    });
                }

                // Rule 3: gradient on an element 1.5 or less high
                const hasGradient = baseTokens.some((b) => b.startsWith('bg-gradient-')) || /gradient\(/.test(styleText);
                if (hasGradient && baseTokens.some(isThinHeight)) {
                    triggeredRules.push({
                        rule: 'thin-gradient',
                        detail: 'thin-gradient',
                    });
                }

                // Rule 4: empty thin vertical accent bar beside headings
                const isHeadingBar = isEmptyJsxElement(node)
                    && baseTokens.some(isHeadingBarWidth)
                    && baseTokens.some(isTallEnoughForHeadingBar)
                    && (hasBg || hasDynamicClassExpression(classAttr));
                if (isHeadingBar) {
                    triggeredRules.push({
                        rule: 'heading-bar',
                        detail: 'heading-bar',
                    });
                }

                // Rules 5 & 6: scoped to components/content/ and pages/public/components/
                const inSolidCardScope = SOLID_CARD_PREFIXES.some((prefix) => relPath.startsWith(prefix));
                if (inSolidCardScope) {
                    // Rule 5: see-through card fill (white/opacity or slate-900/opacity) + border + rounded-xl+
                    const seeThroughFills = baseTokens.filter(isSeeThroughCardFill);
                    if (
                        seeThroughFills.length > 0
                        && baseTokens.some(isVisibleBorder)
                        && baseTokens.some(isLargeRadius)
                    ) {
                        triggeredRules.push({
                            rule: 'see-through-card',
                            detail: `see-through-card(${[...new Set(seeThroughFills)].join(',')})`,
                        });
                    }

                    // Rule 6: hanging badge (absolute + negative top + negative left/right + background colour)
                    const hasNegTop = baseTokens.some((b) => /^-top-/.test(b));
                    const hasNegSide = baseTokens.some((b) => /^-(?:left|right)-/.test(b));
                    if (hasAbs && hasNegTop && hasNegSide && hasBg) {
                        triggeredRules.push({
                            rule: 'hanging-badge',
                            detail: 'hanging-badge',
                        });
                    }
                }

                if (triggeredRules.length > 0) {
                    const { line } = sf.getLineAndCharacterOfPosition(node.getStart(sf));
                    const tag = node.tagName.getText(sf);
                    const combinedSource = `${classText} ${styleText}`;

                    for (const { rule, detail } of triggeredRules) {
                        const allowIdx = ALLOW_LIST.findIndex(
                            (entry) => entry.file === relPath
                                && entry.rule === rule
                                && combinedSource.includes(entry.match),
                        );
                        if (allowIdx !== -1) {
                            allowHitCounts[allowIdx]++;
                        } else {
                            violations.push(`${relPath}:${line + 1} <${tag}> ${detail}`);
                        }
                    }
                }
            }
            ts.forEachChild(node, visit);
        };

        visit(sf);
    }

    assert.ok(scannedFiles > 0, 'expected to scan .tsx files in src');

    const staleAllowEntries = ALLOW_LIST
        .filter((_, idx) => allowHitCounts[idx] === 0)
        .map((entry) => `${entry.file} (${entry.rule}, match: "${entry.match}"): ${entry.reason}`);

    assert.deepEqual(
        staleAllowEntries,
        [],
        `Stale allow-list entries that matched nothing:\n${staleAllowEntries.join('\n')}`,
    );

    assert.deepEqual(
        violations,
        [],
        `Decorative card borders, edge strips, thin gradients, or heading bars found:\n${violations.join('\n')}`,
    );
});
