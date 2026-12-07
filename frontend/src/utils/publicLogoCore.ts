export const PUBLIC_LOGO_WIDTHS = [96, 160, 320] as const;
export type PublicLogoWidth = (typeof PUBLIC_LOGO_WIDTHS)[number];

const PUBLIC_LOGO_PATH_RE = /^(\/api\/public\/images\/logos\/[A-Za-z0-9_-]{35})(?:[?#].*)?$/;

/**
 * Picks a single conservative bounding-box size from the Phase 1 allow-list
 * (96, 160, 320) for a rendered CSS pixel slot at 2x DPR.
 *
 * We intentionally return one best-fit URL rather than emitting srcset `w`
 * descriptors because `w` is a maximum bounding box (portrait logos and tiny
 * non-upscaled originals can have smaller intrinsic widths).
 */
export function selectPublicLogoWidth(renderedCssPx: number): PublicLogoWidth {
    const safePx = Number.isFinite(renderedCssPx) && renderedCssPx > 0 ? renderedCssPx : 40;
    const target = safePx * 2;
    if (target <= 96) {
        return 96;
    }
    if (target <= 160) {
        return 160;
    }
    return 320;
}

/**
 * Pure URL rewriter for AthleticaOS's dedicated public logo derivative route
 * (`/api/public/images/logos/{assetId}`). Returns `null` when `rawUrl` is not
 * an eligible own-origin public logo URL so the caller can fall back to `getImageUrl()`.
 */
export function rewritePublicLogoUrl(
    rawUrl: string | null | undefined,
    renderedCssPx: number,
    configuredApiUrl: string,
    windowOrigin?: string
): string | null {
    if (!rawUrl || !rawUrl.trim()) {
        return '';
    }
    const trimmed = rawUrl.trim();
    const width = selectPublicLogoWidth(renderedCssPx);

    const relMatch = PUBLIC_LOGO_PATH_RE.exec(trimmed);
    if (relMatch) {
        const baseUrl = configuredApiUrl.replace(/\/api\/v1\/?$/, '').replace(/\/api\/?$/, '');
        return `${baseUrl}${relMatch[1]}?w=${width}`;
    }

    if (/^https?:\/\//i.test(trimmed)) {
        try {
            const parsed = new URL(trimmed);
            const pathMatch = PUBLIC_LOGO_PATH_RE.exec(parsed.pathname);
            if (pathMatch && isConfiguredOwnOrigin(parsed.origin, configuredApiUrl, windowOrigin)) {
                parsed.search = `?w=${width}`;
                parsed.hash = '';
                return parsed.toString();
            }
        } catch {
            return trimmed;
        }
        return trimmed;
    }

    return null;
}

function isConfiguredOwnOrigin(
    candidateOrigin: string,
    configuredApiUrl: string,
    windowOrigin?: string
): boolean {
    if (configuredApiUrl && /^https?:\/\//i.test(configuredApiUrl)) {
        try {
            return new URL(configuredApiUrl).origin === candidateOrigin;
        } catch {
            return false;
        }
    }
    if (windowOrigin) {
        return windowOrigin === candidateOrigin;
    }
    return false;
}
