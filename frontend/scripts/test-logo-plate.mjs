import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, dirname, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

// #276 ST-85: keep team, organisation, and tournament logos on a light plate with an
// outlined image, enforce round plate sizing, and prevent regressions in callers,
// ProfileHero, and TournamentMatches.

const __dirname = dirname(fileURLToPath(import.meta.url));
const srcDir = join(__dirname, '../src');
const themeCssPath = join(srcDir, 'styles/theme.css');
const logoImagePath = join(srcDir, 'components/public/LogoImage.tsx');
const tournamentLogoPath = join(srcDir, 'components/common/TournamentLogo.tsx');
const profileHeroPath = join(srcDir, 'components/profile/ProfileHero.tsx');
const tournamentMatchesPath = join(srcDir, 'pages/dashboard/tournament-tabs/TournamentMatches.tsx');

const ROUND_TOURNAMENT_LOGO_CALLERS = [
    'components/admin/AdminTournamentAccessory.tsx',
    'components/public/PublicTabBar.tsx',
    'components/public/PublicNowAccessory.tsx',
];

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

function parseCssRules(css) {
    const stripped = css.replace(/\/\*[\s\S]*?\*\//g, '');
    const rules = [];
    const stack = [];
    let selectorStart = 0;

    for (let i = 0; i < stripped.length; i++) {
        const ch = stripped[i];
        if (ch === '{') {
            const selector = stripped.slice(selectorStart, i).trim();
            stack.push({ selector, bodyStart: i + 1, hasChildBlock: false });
            if (stack.length > 1) {
                stack[stack.length - 2].hasChildBlock = true;
            }
            selectorStart = i + 1;
        } else if (ch === '}') {
            const block = stack.pop();
            if (block && !block.hasChildBlock) {
                rules.push({
                    selector: block.selector,
                    body: stripped.slice(block.bodyStart, i),
                });
            }
            selectorStart = i + 1;
        } else if (ch === ';') {
            selectorStart = i + 1;
        }
    }

    return rules;
}

function checkThemeCss(css) {
    const rules = parseCssRules(css);
    const errors = [];

    const hasLightToken = rules.some(
        (r) =>
            (r.selector.includes(':root') || r.selector.includes('[data-theme="light"]')) &&
            /--logo-plate\s*:\s*[^;]+/.test(r.body)
    );
    if (!hasLightToken) {
        errors.push('missing --logo-plate in light theme block');
    }

    const hasDarkToken = rules.some(
        (r) =>
            (r.selector.includes('[data-theme="dark"]') || /(^|[\s,])\.dark($|[\s,])/.test(r.selector)) &&
            /--logo-plate\s*:\s*[^;]+/.test(r.body)
    );
    if (!hasDarkToken) {
        errors.push('missing --logo-plate in dark theme block');
    }

    const plateRule = rules.find((r) =>
        r.selector.split(',').some((s) => s.trim() === '.logo-plate')
    );
    if (!plateRule) {
        errors.push('missing .logo-plate rule');
    } else {
        if (!/background(?:-color)?\s*:\s*var\(--logo-plate\)/.test(plateRule.body)) {
            errors.push('.logo-plate must use var(--logo-plate)');
        }
        if (/drop-shadow\s*\(/i.test(plateRule.body)) {
            errors.push('.logo-plate must not apply drop-shadow to the plate itself');
        }
    }

    const imgRuleIdx = rules.findIndex((r) =>
        r.selector.split(',').some((s) => s.trim().replace(/\s+/g, ' ') === '.logo-plate > img')
    );
    if (imgRuleIdx === -1) {
        errors.push('missing .logo-plate > img rule');
    } else {
        const imgRule = rules[imgRuleIdx];
        if (!/filter\s*:[^;]*drop-shadow\s*\(/i.test(imgRule.body)) {
            errors.push('.logo-plate > img must define a drop-shadow outline filter');
        }
        if (!/object-fit\s*:\s*contain/.test(imgRule.body)) {
            errors.push('.logo-plate > img must set object-fit: contain');
        }
    }

    const roundImgRuleIdx = rules.findIndex((r) =>
        r.selector.split(',').some((s) => s.trim().replace(/\s+/g, ' ') === '.logo-plate-round > img')
    );
    if (roundImgRuleIdx === -1) {
        errors.push('missing .logo-plate-round > img rule');
    } else {
        const roundImgRule = rules[roundImgRuleIdx];
        if (!/width\s*:\s*70%/.test(roundImgRule.body) || !/height\s*:\s*70%/.test(roundImgRule.body)) {
            errors.push('.logo-plate-round > img must set width: 70% and height: 70%');
        }
        if (imgRuleIdx !== -1 && roundImgRuleIdx < imgRuleIdx) {
            errors.push('.logo-plate-round > img must appear after .logo-plate > img');
        }
    }

    return errors;
}

function getTagName(node, sf) {
    if (ts.isJsxElement(node)) {
        return node.openingElement.tagName.getText(sf);
    }
    if (ts.isJsxSelfClosingElement(node) || ts.isJsxOpeningElement(node)) {
        return node.tagName.getText(sf);
    }
    return '';
}

function hasAncestorTag(node, tagName, sf) {
    let curr = node.parent;
    while (curr) {
        if (ts.isJsxElement(curr) && getTagName(curr, sf) === tagName) {
            return true;
        }
        curr = curr.parent;
    }
    return false;
}

function hasTruthyBooleanAttr(jsxEl, attrName, sf) {
    const attrs = jsxEl.attributes.properties.filter(ts.isJsxAttribute);
    const attr = attrs.find((a) => a.name.getText(sf) === attrName);
    if (!attr) return false;
    if (!attr.initializer) return true; // shorthand boolean prop: <Comp round />
    if (ts.isJsxExpression(attr.initializer) && attr.initializer.expression) {
        return attr.initializer.expression.kind === ts.SyntaxKind.TrueKeyword;
    }
    return false;
}

function checkLogoComponentAst(code, filePath) {
    const sf = ts.createSourceFile(filePath, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
    const errors = [];
    let imgCount = 0;
    let fallbackCount = 0;

    const visit = (node) => {
        if (ts.isJsxSelfClosingElement(node) || ts.isJsxOpeningElement(node)) {
            const tag = getTagName(node, sf);
            if (tag === 'img') {
                imgCount++;
                if (!hasAncestorTag(node, 'LogoPlate', sf)) {
                    errors.push('<img> is rendered outside <LogoPlate>');
                }
            }
            if (tag === 'Trophy') {
                fallbackCount++;
                if (hasAncestorTag(node, 'LogoPlate', sf)) {
                    errors.push('fallback <Trophy> is rendered inside <LogoPlate>');
                }
            }
            if (tag === 'div') {
                fallbackCount++;
                if (hasAncestorTag(node, 'LogoPlate', sf)) {
                    errors.push('fallback <div> is rendered inside <LogoPlate>');
                }
            }
        }
        ts.forEachChild(node, visit);
    };

    visit(sf);

    if (imgCount === 0) {
        errors.push('no <img> element found');
    }
    if (fallbackCount === 0) {
        errors.push('no fallback element found');
    }

    return errors;
}

function scanLogoCallers(filesWithCode) {
    let callerCount = 0;
    const violations = [];
    const roundCheckByFile = new Map();

    for (const { relPath, code } of filesWithCode) {
        const sf = ts.createSourceFile(relPath, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);

        const visit = (node) => {
            if (ts.isJsxSelfClosingElement(node) || ts.isJsxOpeningElement(node)) {
                const tag = getTagName(node, sf);
                if (tag === 'LogoImage' || tag === 'TournamentLogo') {
                    callerCount++;
                    const { line } = sf.getLineAndCharacterOfPosition(node.getStart(sf));
                    const attrs = node.attributes.properties.filter(ts.isJsxAttribute);

                    for (const propName of ['className', 'imgClassName']) {
                        const attr = attrs.find((a) => a.name.getText(sf) === propName);
                        const text = attr?.initializer ? attr.initializer.getText(sf) : '';
                        if (/\bdrop-shadow(?:\b|-)/.test(text)) {
                            violations.push(`${relPath}:${line + 1} <${tag}> passes drop-shadow in ${propName}`);
                        }
                        if (/\bobject-cover\b/.test(text)) {
                            violations.push(`${relPath}:${line + 1} <${tag}> passes object-cover in ${propName}`);
                        }
                    }

                    if (tag === 'TournamentLogo' && ROUND_TOURNAMENT_LOGO_CALLERS.includes(relPath)) {
                        const prev = roundCheckByFile.get(relPath) ?? { total: 0, withRound: 0 };
                        prev.total++;
                        if (hasTruthyBooleanAttr(node, 'round', sf)) {
                            prev.withRound++;
                        }
                        roundCheckByFile.set(relPath, prev);
                    }
                }
            }
            ts.forEachChild(node, visit);
        };

        visit(sf);
    }

    return { callerCount, violations, roundCheckByFile };
}

function checkProfileHeroAst(code, filePath) {
    const sf = ts.createSourceFile(filePath, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
    const errors = [];
    let foundTeam = false;
    let foundOrg = false;

    const visit = (node) => {
        if (ts.isConditionalExpression(node) && ts.isBinaryExpression(node.condition)) {
            const condText = node.condition.getText(sf).replace(/\s+/g, '');
            if (condText === "variant==='team'" || condText === 'variant==="team"') {
                foundTeam = true;
                const branchText = node.whenTrue.getText(sf);
                if (branchText.includes('nextElementSibling')) {
                    errors.push('ProfileHero team variant still uses nextElementSibling');
                }
            } else if (condText === "variant==='organisation'" || condText === 'variant==="organisation"') {
                foundOrg = true;
                const branchText = node.whenTrue.getText(sf);
                if (branchText.includes('nextElementSibling')) {
                    errors.push('ProfileHero organisation variant still uses nextElementSibling');
                }
                let hasRoundPlate = false;
                const findRoundPlate = (child) => {
                    if (ts.isJsxOpeningElement(child) || ts.isJsxSelfClosingElement(child)) {
                        if (getTagName(child, sf) === 'LogoPlate' && hasTruthyBooleanAttr(child, 'round', sf)) {
                            hasRoundPlate = true;
                        }
                    }
                    ts.forEachChild(child, findRoundPlate);
                };
                findRoundPlate(node.whenTrue);
                if (!hasRoundPlate) {
                    errors.push('ProfileHero organisation variant must use <LogoPlate round>');
                }
            }
        }
        ts.forEachChild(node, visit);
    };

    visit(sf);

    if (!foundTeam) {
        errors.push('could not find team variant branch in ProfileHero');
    }
    if (!foundOrg) {
        errors.push('could not find organisation variant branch in ProfileHero');
    }

    return errors;
}

test('self-check: catches logo plate regressions and allows valid code', () => {
    const badCss = `
        :root { --surface-page: #fff; }
        .logo-plate { background: #fff; filter: drop-shadow(0 0 1px #000); }
        .logo-plate > img { width: 82%; height: 82%; }
    `;
    const badCssErrors = checkThemeCss(badCss);
    assert.ok(badCssErrors.some((e) => e.includes('light')));
    assert.ok(badCssErrors.some((e) => e.includes('dark')));
    assert.ok(badCssErrors.some((e) => e.includes('drop-shadow outline')));
    assert.ok(badCssErrors.some((e) => e.includes('.logo-plate-round > img')));

    const goodCss = `
        :root, [data-theme="light"] { --logo-plate: #FFFFFF; }
        [data-theme="dark"], .dark { --logo-plate: #F7F9FC; }
        .logo-plate { background: var(--logo-plate); }
        .logo-plate > img { width: 82%; height: 82%; object-fit: contain; filter: drop-shadow(0 0 0.75px rgb(13 27 42 / 0.9)); }
        .logo-plate-round > img { width: 70%; height: 70%; }
    `;
    assert.deepEqual(checkThemeCss(goodCss), []);

    const badImgOutside = `export function X() { if (!src) return <div />; return <img src={src} />; }`;
    assert.ok(checkLogoComponentAst(badImgOutside, 'Bad.tsx').some((e) => e.includes('outside <LogoPlate>')));

    const badFallbackInside = `export function X() { return <LogoPlate><div /><img src={src} /></LogoPlate>; }`;
    assert.ok(checkLogoComponentAst(badFallbackInside, 'Bad.tsx').some((e) => e.includes('inside <LogoPlate>')));

    const badCallers = scanLogoCallers([
        {
            relPath: 'pages/Sample.tsx',
            code: `export function S() { return <><LogoImage className="drop-shadow-lg" /><TournamentLogo className="object-cover" /></>; }`,
        },
    ]);
    assert.equal(badCallers.callerCount, 2);
    assert.equal(badCallers.violations.length, 2);

    const badHero = `
        export const H = ({ variant }: any) => (
            variant === 'team' ? (
                <img onError={(e) => { e.target.nextElementSibling?.classList.remove('hidden'); }} />
            ) : variant === 'organisation' ? (
                <LogoPlate><img onError={(e) => { e.target.nextElementSibling?.classList.remove('hidden'); }} /></LogoPlate>
            ) : null
        );
    `;
    const badHeroErrors = checkProfileHeroAst(badHero, 'ProfileHero.tsx');
    assert.ok(badHeroErrors.some((e) => e.includes('team variant still uses nextElementSibling')));
    assert.ok(badHeroErrors.some((e) => e.includes('organisation variant still uses nextElementSibling')));
    assert.ok(badHeroErrors.some((e) => e.includes('<LogoPlate round>')));
});

test('theme.css defines --logo-plate in light and dark, outlined .logo-plate > img, and 70% .logo-plate-round > img', () => {
    const css = readFileSync(themeCssPath, 'utf8');
    const errors = checkThemeCss(css);
    assert.deepEqual(errors, [], `theme.css logo plate errors:\n${errors.join('\n')}`);
});

test('LogoImage and TournamentLogo wrap images in LogoPlate and keep fallbacks outside', () => {
    const logoImageCode = readFileSync(logoImagePath, 'utf8');
    const logoImageErrors = checkLogoComponentAst(logoImageCode, logoImagePath);
    assert.deepEqual(logoImageErrors, [], `LogoImage.tsx errors:\n${logoImageErrors.join('\n')}`);

    const tournamentLogoCode = readFileSync(tournamentLogoPath, 'utf8');
    const tournamentLogoErrors = checkLogoComponentAst(tournamentLogoCode, tournamentLogoPath);
    assert.deepEqual(tournamentLogoErrors, [], `TournamentLogo.tsx errors:\n${tournamentLogoErrors.join('\n')}`);
    assert.equal(
        tournamentLogoCode.includes('object-cover'),
        false,
        'TournamentLogo.tsx must not use object-cover'
    );
});

test('callers of LogoImage and TournamentLogo pass no drop-shadow or object-cover, and round boxes pass round', (t) => {
    const files = getAllTsxFiles(srcDir).map((filePath) => ({
        relPath: relative(srcDir, filePath).replace(/\\/g, '/'),
        code: readFileSync(filePath, 'utf8'),
    }));

    const { callerCount, violations, roundCheckByFile } = scanLogoCallers(files);
    t.diagnostic(`Found ${callerCount} LogoImage/TournamentLogo call sites across ${files.length} .tsx files`);

    assert.ok(callerCount > 0, 'expected to find LogoImage/TournamentLogo callers in src/');
    assert.deepEqual(
        violations,
        [],
        `Invalid drop-shadow or object-cover props on logo callers:\n${violations.join('\n')}`
    );

    for (const relPath of ROUND_TOURNAMENT_LOGO_CALLERS) {
        const stats = roundCheckByFile.get(relPath);
        assert.ok(stats && stats.total > 0, `expected to find <TournamentLogo> in ${relPath}`);
        assert.equal(
            stats.withRound,
            stats.total,
            `expected <TournamentLogo> in ${relPath} to pass the round prop`
        );
    }
});

test('ProfileHero team and organisation variants avoid nextElementSibling and organisation uses <LogoPlate round>', () => {
    const code = readFileSync(profileHeroPath, 'utf8');
    const errors = checkProfileHeroAst(code, profileHeroPath);
    assert.deepEqual(errors, [], `ProfileHero.tsx errors:\n${errors.join('\n')}`);
});

test('TournamentMatches.tsx has no dark:bg-slate-900/40', () => {
    const source = readFileSync(tournamentMatchesPath, 'utf8');
    assert.equal(
        source.includes('dark:bg-slate-900/40'),
        false,
        'TournamentMatches.tsx must not contain dark:bg-slate-900/40'
    );
});
