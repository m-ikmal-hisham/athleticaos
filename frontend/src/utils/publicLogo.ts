import { getImageUrl } from './image';
import { rewritePublicLogoUrl, selectPublicLogoWidth, PUBLIC_LOGO_WIDTHS } from './publicLogoCore';

export { selectPublicLogoWidth, PUBLIC_LOGO_WIDTHS };
export type { PublicLogoWidth } from './publicLogoCore';

/**
 * Resolves a public logo URL to the conservative best-fit allow-listed derivative
 * size (`96`, `160`, or `320`) when it targets AthleticaOS's public logo endpoint.
 * External third-party URLs and legacy upload URLs (including SVG/WebP/GIF) pass
 * through `getImageUrl()` unchanged.
 */
export function resolvePublicLogoUrl(
    rawUrl: string | null | undefined,
    renderedCssPx: number
): string {
    if (!rawUrl || !rawUrl.trim()) {
        return '';
    }
    const apiUrl = import.meta.env.VITE_API_URL || '';
    const windowOrigin = typeof window !== 'undefined' ? window.location?.origin : undefined;
    const rewritten = rewritePublicLogoUrl(rawUrl, renderedCssPx, apiUrl, windowOrigin);
    if (rewritten !== null) {
        return rewritten;
    }
    return getImageUrl(rawUrl);
}
