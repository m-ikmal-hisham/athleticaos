import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, dirname, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

// #198 phone inputs: number fields open the right keyboard, and the page can still be pinch zoomed.

const __dirname = dirname(fileURLToPath(import.meta.url));
const srcDir = join(__dirname, '../src');
const indexHtml = join(__dirname, '../index.html');

function getAllFiles(dir) {
    let files = [];
    for (const entry of readdirSync(dir)) {
        const fullPath = join(dir, entry);
        if (statSync(fullPath).isDirectory()) files = files.concat(getAllFiles(fullPath));
        else if (/\.(tsx|jsx)$/.test(entry)) files.push(fullPath);
    }
    return files;
}

function attrValue(attr) {
    if (!attr.initializer) return true;
    if (ts.isStringLiteral(attr.initializer)) return attr.initializer.text;
    const expr = attr.initializer.expression;
    if (expr && ts.isStringLiteral(expr)) return expr.text;
    return attr.initializer.getText();
}

test('every form <input> / <Input> with type="number" sets inputMode', () => {
    const missing = [];
    let checked = 0;

    for (const filePath of getAllFiles(srcDir)) {
        const code = readFileSync(filePath, 'utf8');
        if (!code.includes('number')) continue;
        const sf = ts.createSourceFile(filePath, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);

        const visit = (node) => {
            if (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) {
                // Only form fields: recharts <XAxis type="number"> / <YAxis type="number"> are ignored.
                const tag = node.tagName.getText(sf);
                if (tag === 'input' || tag === 'Input') {
                    const attrs = node.attributes.properties.filter(ts.isJsxAttribute);
                    const type = attrs.find((a) => a.name.getText(sf) === 'type');
                    if (type && attrValue(type) === 'number') {
                        checked++;
                        if (!attrs.some((a) => a.name.getText(sf) === 'inputMode')) {
                            const { line } = sf.getLineAndCharacterOfPosition(node.getStart(sf));
                            missing.push(`${relative(srcDir, filePath)}:${line + 1}`);
                        }
                    }
                }
            }
            ts.forEachChild(node, visit);
        };
        visit(sf);
    }

    assert.ok(checked > 0, 'expected to find number inputs in src');
    assert.deepEqual(missing, [], `type="number" fields without inputMode:\n${missing.join('\n')}`);
});

test('index.html viewport tag does not block pinch zoom', () => {
    const html = readFileSync(indexHtml, 'utf8');
    const tag = html.match(/<meta[^>]*name=["']viewport["'][^>]*>/i);
    assert.ok(tag, 'viewport meta tag is missing');
    const content = (tag[0].match(/content=["']([^"']*)["']/i) || [, ''])[1].toLowerCase().replace(/\s+/g, '');
    assert.ok(content.includes('width=device-width'), `unexpected viewport: ${content}`);
    assert.ok(!/user-scalable=(no|0)/.test(content), `viewport blocks zoom: ${content}`);
    assert.ok(!content.includes('maximum-scale'), `viewport sets maximum-scale: ${content}`);
});
