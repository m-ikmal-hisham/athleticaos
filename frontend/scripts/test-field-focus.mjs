import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, dirname, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

// #258 field focus: form fields share the focus rule in src/styles/globals.css
// instead of per-field focus:ring-*, focus:border-*, or focus-visible:ring-* classes.

const __dirname = dirname(fileURLToPath(import.meta.url));
const srcDir = join(__dirname, '../src');

const EXCLUDED_INPUT_TYPES = new Set([
    'checkbox', 'radio', 'range', 'file', 'color', 'hidden', 'submit', 'button', 'reset',
]);

const FORBIDDEN_FOCUS_RE = /(?:^|[\s"'`])((?:(?:dark|sm|md|lg|xl|2xl):)*(?:focus:(?:ring|border)|focus-visible:ring)-[^\s"'`\}]+)/g;

function getAllFiles(dir) {
    let files = [];
    for (const entry of readdirSync(dir)) {
        const fullPath = join(dir, entry);
        if (statSync(fullPath).isDirectory()) files = files.concat(getAllFiles(fullPath));
        else if (/\.(tsx|jsx)$/.test(entry)) files.push(fullPath);
    }
    return files;
}

function getStringAttr(attr) {
    if (!attr || !attr.initializer) return undefined;
    if (ts.isStringLiteral(attr.initializer)) return attr.initializer.text;
    const expr = attr.initializer.expression;
    if (expr && ts.isStringLiteral(expr)) return expr.text;
    return undefined;
}

test('form input, Input, textarea, and select elements do not set focus:ring-*, focus:border-*, or focus-visible:ring-*', () => {
    const violations = [];
    let checked = 0;

    for (const filePath of getAllFiles(srcDir)) {
        const code = readFileSync(filePath, 'utf8');
        const sf = ts.createSourceFile(filePath, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);

        const visit = (node) => {
            if (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) {
                const tag = node.tagName.getText(sf);
                if (tag === 'input' || tag === 'Input' || tag === 'textarea' || tag === 'select') {
                    const attrs = node.attributes.properties.filter(ts.isJsxAttribute);
                    const typeAttr = attrs.find((a) => a.name.getText(sf) === 'type');
                    const typeVal = getStringAttr(typeAttr);

                    if (!typeVal || !EXCLUDED_INPUT_TYPES.has(typeVal)) {
                        checked++;
                        const classAttr = attrs.find((a) => a.name.getText(sf) === 'className');
                        if (classAttr && classAttr.initializer) {
                            const text = classAttr.initializer.getText(sf);
                            FORBIDDEN_FOCUS_RE.lastIndex = 0;
                            const found = [];
                            let m;
                            while ((m = FORBIDDEN_FOCUS_RE.exec(text)) !== null) {
                                found.push(m[1]);
                            }
                            if (found.length > 0) {
                                const { line } = sf.getLineAndCharacterOfPosition(node.getStart(sf));
                                violations.push(`${relative(srcDir, filePath)}:${line + 1} <${tag}> ${found.join(', ')}`);
                            }
                        }
                    }
                }
            }
            ts.forEachChild(node, visit);
        };
        visit(sf);
    }

    assert.ok(checked > 0, 'expected to scan form fields in src');
    assert.deepEqual(
        violations,
        [],
        `Form fields with per-field focus ring/border classes:\n${violations.join('\n')}`,
    );
});
