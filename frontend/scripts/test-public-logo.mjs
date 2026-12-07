import test from 'node:test';
import assert from 'node:assert/strict';
import { selectPublicLogoWidth, rewritePublicLogoUrl } from '../src/utils/publicLogoCore.ts';

const SAMPLE_TOKEN = 'AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRo'; // 35 valid base64url chars

test('selectPublicLogoWidth maps rendered CSS slots to 96, 160, 320 without 640', () => {
    assert.equal(selectPublicLogoWidth(24), 96);
    assert.equal(selectPublicLogoWidth(40), 96);
    assert.equal(selectPublicLogoWidth(48), 96);
    assert.equal(selectPublicLogoWidth(64), 160);
    assert.equal(selectPublicLogoWidth(80), 160);
    assert.equal(selectPublicLogoWidth(96), 320);
    assert.equal(selectPublicLogoWidth(112), 320);
});

test('rewritePublicLogoUrl rewrites only own public logo derivative paths', () => {
    // Relative public logo path
    assert.equal(
        rewritePublicLogoUrl(`/api/public/images/logos/${SAMPLE_TOKEN}?w=160`, 24, ''),
        `/api/public/images/logos/${SAMPLE_TOKEN}?w=96`
    );
    assert.equal(
        rewritePublicLogoUrl(`/api/public/images/logos/${SAMPLE_TOKEN}?w=160`, 112, ''),
        `/api/public/images/logos/${SAMPLE_TOKEN}?w=320`
    );

    // Own configured absolute API URL
    assert.equal(
        rewritePublicLogoUrl(
            `https://api.athleticaos.com/api/public/images/logos/${SAMPLE_TOKEN}?w=160`,
            80,
            'https://api.athleticaos.com/api/v1'
        ),
        `https://api.athleticaos.com/api/public/images/logos/${SAMPLE_TOKEN}?w=160`
    );

    // Foreign host URL stays completely untouched
    assert.equal(
        rewritePublicLogoUrl(
            `https://cdn.other.example/api/public/images/logos/${SAMPLE_TOKEN}?w=160`,
            24,
            'https://api.athleticaos.com/api/v1'
        ),
        `https://cdn.other.example/api/public/images/logos/${SAMPLE_TOKEN}?w=160`
    );

    // Protocol-relative URL is not rewritten (falls back to getImageUrl)
    assert.equal(
        rewritePublicLogoUrl(`//evil.example/api/public/images/logos/${SAMPLE_TOKEN}`, 40, ''),
        null
    );

    // Legacy upload URLs (including SVG/WebP/GIF) return null so caller falls back to getImageUrl
    assert.equal(rewritePublicLogoUrl('/api/v1/uploads/uuid_legacy.svg', 40, ''), null);
    assert.equal(rewritePublicLogoUrl('/api/v1/uploads/uuid_legacy.webp', 40, ''), null);
    assert.equal(rewritePublicLogoUrl('/api/v1/uploads/uuid_legacy.gif', 40, ''), null);
});
