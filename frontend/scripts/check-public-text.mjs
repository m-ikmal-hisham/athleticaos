import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, dirname, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

const __dirname = dirname(fileURLToPath(import.meta.url));
const srcDir = join(__dirname, '../src');
const scanDirs = [
    join(srcDir, 'pages/public'),
    join(srcDir, 'components/public'),
];

// World Rugby standard terms & technical constants allowed in UI
const ALLOWED_TERMS = new Set([
    'AthleticaOS',
    'Ragbi Online',
    'Rugby',
    'Malaysia Rugby',
    'FT',
    'W/O',
    'PLD',
    'PF',
    'PA',
    'PD',
    'BP',
    'PTS',
    'POS',
    'P',
    'W',
    'D',
    'L',
    'Try',
    'Conversion',
    'Penalty Try',
    'Drop Goal',
    'Yellow Card',
    'Red Card',
    'Sin Bin',
    'Scrum',
    'Lineout',
    'Ruck',
    'Maul',
    'Loosehead Prop',
    'Hooker',
    'Tighthead Prop',
    'Scrum-half',
    'Fly-half',
    'Centre',
    'Wing',
    'DG',
    'YC',
    'RC',
    'PT',
    'PEN',
    'CON',
    'SUB',
    'Website', // Honeypot hidden input
]);

// EN locale files, to check that every fixed t() key used on public pages exists
const enDir = join(srcDir, 'i18n/locales/en');
const enLocales = Object.fromEntries(
    readdirSync(enDir)
        .filter((f) => f.endsWith('.json'))
        .map((f) => [f.replace(/\.json$/, ''), JSON.parse(readFileSync(join(enDir, f), 'utf8'))])
);

function keyExists(ns, key) {
    let node = enLocales[ns];
    if (node === undefined) return false;
    for (const part of key.split('.')) {
        if (node && typeof node === 'object' && part in node) {
            node = node[part];
        } else if (node && typeof node === 'object' && Object.keys(node).some((k) => k.startsWith(`${part}_`))) {
            return true; // plural forms (key_one / key_other)
        } else {
            return false;
        }
    }
    return true;
}

function getAllFiles(dir, exts = ['.tsx']) {
    let files = [];
    if (!readdirSync) return files;
    const entries = readdirSync(dir);
    for (const entry of entries) {
        const fullPath = join(dir, entry);
        const stat = statSync(fullPath);
        if (stat.isDirectory()) {
            files = files.concat(getAllFiles(fullPath, exts));
        } else if (exts.some((ext) => entry.endsWith(ext))) {
            files.push(fullPath);
        }
    }
    return files;
}

function cleanText(text) {
    return text.replace(/\s+/g, ' ').trim();
}

function isAllowed(str) {
    const trimmed = cleanText(str);
    if (!trimmed) return true;

    // Only numbers, punctuation, symbols (e.g. "·", "•", "-", "/", ":", "+", "%", "()", etc.)
    if (/^[\d\s\p{P}\p{S}·•—–→←+/*#%:()|&,-]+$/u.test(trimmed)) return true;

    if (ALLOWED_TERMS.has(trimmed)) return true;
    if (trimmed.length <= 1) return true;

    // Compound of allowed tokens and numbers/symbols
    const tokens = trimmed.split(/[\s·•—–→←+/*#%:()|&,-]+/).filter(Boolean);
    if (tokens.length > 0 && tokens.every((tok) => ALLOWED_TERMS.has(tok) || /^\d+$/.test(tok))) {
        return true;
    }

    return false;
}

let totalIssues = 0;
const issuesByFile = new Map();

for (const dir of scanDirs) {
    const files = getAllFiles(dir, ['.tsx']);
    for (const filePath of files) {
        const relPath = relative(srcDir, filePath);
        const code = readFileSync(filePath, 'utf8');

        const sourceFile = ts.createSourceFile(
            filePath,
            code,
            ts.ScriptTarget.Latest,
            true,
            ts.ScriptKind.TSX
        );

        // Default namespace = first one passed to useTranslation in this file
        const nsMatch = code.match(/useTranslation\(\s*(\[[^\]]*\]|'[^']*')/);
        const defaultNs = nsMatch ? (nsMatch[1].match(/'([^']+)'/) || [, 'common'])[1] : 'common';

        function visit(node) {
            // t('ns:key') / t('key') with a fixed string: the key must exist in the EN locale files
            if (node.kind === ts.SyntaxKind.CallExpression
                && node.expression.kind === ts.SyntaxKind.Identifier
                && node.expression.text === 't'
                && node.arguments.length > 0
                && node.arguments[0].kind === ts.SyntaxKind.StringLiteral) {
                const raw = node.arguments[0].text;
                const [ns, key] = raw.includes(':') ? raw.split(/:(.*)/s) : [defaultNs, raw];
                if (!keyExists(ns, key)) {
                    const { line } = sourceFile.getLineAndCharacterOfPosition(node.getStart(sourceFile));
                    const fileIssues = issuesByFile.get(relPath) || [];
                    fileIssues.push({ line: line + 1, text: `[missing key] ${ns}:${key}` });
                    issuesByFile.set(relPath, fileIssues);
                    totalIssues++;
                }
            }

            // Check JSX Text: <tag>Literal Text</tag>
            if (node.kind === ts.SyntaxKind.JsxText) {
                const rawText = node.getText(sourceFile);
                if (!isAllowed(rawText)) {
                    const { line } = sourceFile.getLineAndCharacterOfPosition(node.getStart(sourceFile));
                    const fileIssues = issuesByFile.get(relPath) || [];
                    fileIssues.push({ line: line + 1, text: cleanText(rawText) });
                    issuesByFile.set(relPath, fileIssues);
                    totalIssues++;
                }
            }

            // Check literal string attributes: placeholder="...", aria-label="...", title="..."
            if (node.kind === ts.SyntaxKind.JsxAttribute) {
                const attrName = node.name.getText(sourceFile);
                if (['placeholder', 'aria-label', 'title', 'alt'].includes(attrName) && node.initializer) {
                    if (node.initializer.kind === ts.SyntaxKind.StringLiteral) {
                        const attrText = node.initializer.text;
                        if (!isAllowed(attrText)) {
                            const { line } = sourceFile.getLineAndCharacterOfPosition(node.getStart(sourceFile));
                            const fileIssues = issuesByFile.get(relPath) || [];
                            fileIssues.push({ line: line + 1, text: `[${attrName}] ${cleanText(attrText)}` });
                            issuesByFile.set(relPath, fileIssues);
                            totalIssues++;
                        }
                    }
                }
            }

            ts.forEachChild(node, visit);
        }

        visit(sourceFile);
    }
}

// Guard against em dashes (—) creeping back into locale JSONs and content files
function addIssue(relPath, issue) {
    const fileIssues = issuesByFile.get(relPath) || [];
    fileIssues.push(issue);
    issuesByFile.set(relPath, fileIssues);
    totalIssues++;
}

function scanLocaleJsonForEmDash(node, relPath, keyPath = '') {
    if (typeof node === 'string') {
        if (node.includes('\u2014')) {
            addIssue(relPath, { line: keyPath || '(root)', text: `[em dash] ${cleanText(node)}` });
        }
    } else if (Array.isArray(node)) {
        node.forEach((item, idx) => scanLocaleJsonForEmDash(item, relPath, `${keyPath}[${idx}]`));
    } else if (node && typeof node === 'object') {
        for (const [k, v] of Object.entries(node)) {
            scanLocaleJsonForEmDash(v, relPath, keyPath ? `${keyPath}.${k}` : k);
        }
    }
}

for (const filePath of getAllFiles(join(srcDir, 'i18n/locales'), ['.json'])) {
    const relPath = relative(srcDir, filePath);
    const data = JSON.parse(readFileSync(filePath, 'utf8'));
    scanLocaleJsonForEmDash(data, relPath);
}

for (const filePath of getAllFiles(join(srcDir, 'content'), ['.ts', '.tsx'])) {
    const relPath = relative(srcDir, filePath);
    const code = readFileSync(filePath, 'utf8');
    const sourceFile = ts.createSourceFile(
        filePath,
        code,
        ts.ScriptTarget.Latest,
        true,
        filePath.endsWith('.tsx') ? ts.ScriptKind.TSX : ts.ScriptKind.TS
    );

    function visitContent(node) {
        if (
            node.kind === ts.SyntaxKind.StringLiteral
            || node.kind === ts.SyntaxKind.NoSubstitutionTemplateLiteral
            || node.kind === ts.SyntaxKind.TemplateHead
            || node.kind === ts.SyntaxKind.TemplateMiddle
            || node.kind === ts.SyntaxKind.TemplateTail
        ) {
            if (node.text.includes('\u2014')) {
                const { line } = sourceFile.getLineAndCharacterOfPosition(node.getStart(sourceFile));
                addIssue(relPath, { line: line + 1, text: `[em dash] ${cleanText(node.text)}` });
            }
        }
        ts.forEachChild(node, visitContent);
    }

    visitContent(sourceFile);
}

// Guard against sub-12px Tailwind arbitrary font sizes anywhere under src/
// Large decorative sizes (e.g. ProfileHero watermarks at 120/180/240px) remain allowed.
const SUB_12PX_RE = /(?:^|[\s"'`:])(text-\[(\d+(?:\.\d+)?)(px|rem)\])/g;
for (const filePath of getAllFiles(srcDir, ['.ts', '.tsx', '.css'])) {
    const relPath = relative(srcDir, filePath);
    const lines = readFileSync(filePath, 'utf8').split('\n');
    lines.forEach((line, idx) => {
        SUB_12PX_RE.lastIndex = 0;
        let match;
        while ((match = SUB_12PX_RE.exec(line)) !== null) {
            const [, token, numStr, unit] = match;
            const value = parseFloat(numStr);
            const isSub12 = unit === 'px' ? value < 12 : value < 0.75;
            if (isSub12) {
                addIssue(relPath, { line: idx + 1, text: `[sub-12px] ${token}` });
            }
        }
    });
}

// Guard against undefined CSS custom properties: every var(--name) used under src/ (and in
// tailwind.config.js) must be defined in src/styles/*.css, or be set from JS at runtime (allow-list).
const RUNTIME_CSS_VARS = new Set([
    '--admin-top-chrome',        // AppLayout: admin top bar height (phones)
    '--admin-bottom-chrome',     // AppLayout: admin tab bar + accessory clearance
    '--public-header-offset',    // PublicLayout: follows the public top bar hide / show
    '--public-bottom-chrome',    // PublicLayout: phone tab bar clearance
    '--public-tour-bottom-chrome', // TourOverlay: public tour card clearance
    '--public-tour-chip-h',      // VisitorTourChip: floating tour prompt height (+ lg bottom offset)
    '--journey-bottom-chrome',   // PublicLayout: JourneyOverlay / VisitorTourChip clearance
    '--setup-stepper-h',         // admin TournamentDetail: sticky setup stepper height
    '--setup-stepper-gap',       // admin TournamentDetail: gap under the setup stepper
    '--tournament-tabbar-h',     // admin TournamentDetail: sticky tab strip height
    '--tab-label-size',          // GlassTabBar: fitted label size
    '--bar-width',               // MatchStatsSection: stat bar width
    '--preview-primary',         // BrandingSettings: live preview colours
    '--preview-secondary',
    '--preview-accent',
    '--preview-cover',
]);

const definedCssVars = new Set();
for (const filePath of getAllFiles(join(srcDir, 'styles'), ['.css'])) {
    const code = readFileSync(filePath, 'utf8');
    for (const match of code.matchAll(/(--[A-Za-z0-9_-]+)\s*:/g)) {
        definedCssVars.add(match[1]);
    }
}

const VAR_USE_RE = /var\(\s*(--[A-Za-z0-9_-]+)/g;
const cssVarFiles = [...getAllFiles(srcDir, ['.ts', '.tsx', '.css']), join(__dirname, '../tailwind.config.js')];
for (const filePath of cssVarFiles) {
    const relPath = relative(srcDir, filePath);
    const lines = readFileSync(filePath, 'utf8').split('\n');
    lines.forEach((line, idx) => {
        VAR_USE_RE.lastIndex = 0;
        let match;
        while ((match = VAR_USE_RE.exec(line)) !== null) {
            const name = match[1];
            if (name.startsWith('--tw-')) continue; // Tailwind internals
            if (!definedCssVars.has(name) && !RUNTIME_CSS_VARS.has(name)) {
                addIssue(relPath, { line: idx + 1, text: `[undefined css var] var(${name})` });
            }
        }
    });
}

if (totalIssues > 0) {
    console.log(`\n❌ Found ${totalIssues} text/typography issue(s) in src/:\n`);
    for (const [file, issues] of issuesByFile) {
        console.log(`📄 ${file}:`);
        for (const issue of issues) {
            const loc = typeof issue.line === 'number' ? `Line ${issue.line}` : `Key ${issue.line}`;
            console.log(`   ${loc}: "${issue.text}"`);
        }
    }
    process.exit(1);
} else {
    console.log('✔ Public text & typography scan passed: no hardcoded strings, missing keys, em dashes, or sub-12px sizes.');
    process.exit(0);
}
