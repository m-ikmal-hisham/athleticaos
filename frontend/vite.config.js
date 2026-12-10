import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { execSync } from 'child_process';
var __dirname = path.dirname(fileURLToPath(import.meta.url));
var localCspPolicy = fs
    .readFileSync(fileURLToPath(new URL('./csp/policy.production.txt', import.meta.url)), 'utf8')
    .split(/\r?\n/)
    .map(function (line) { return line.trim(); })
    .filter(Boolean)
    .join(' ')
    .replace(/https:\/\/api\.athleticaos\.com/g, 'http://localhost:8080');
var gitSha = 'unknown';
try {
    gitSha = execSync('git rev-parse --short HEAD').toString().trim();
}
catch (e) {
    console.warn('Could not get git sha', e);
}
// Only the live platform may appear in search results. A build counts as live when the mode is
// "production" AND VITE_ENV is not "staging"; VITE_ENV=staging always wins, so staging stays hidden
// even when built without --mode staging. Live builds keep index.html's own "index, follow" and get
// a robots.txt that keeps private and personal pages out; every other build gets "noindex, nofollow"
// and a robots.txt that blocks everything. This works on any CloudFront plan, unlike a
// response-header policy; staging-api sends the same as an nginx header.
var ROBOTS_LIVE = [
    'User-agent: *',
    'Allow: /',
    'Disallow: /dashboard',
    'Disallow: /api/',
    // Certificate verification pages show people's names.
    'Disallow: /certificates/',
    '',
    '# Add a "Sitemap:" line once the sitemap exists (#197).',
    '',
].join('\n');
var ROBOTS_HIDDEN = ['User-agent: *', 'Disallow: /', ''].join('\n');
function searchVisibility() {
    var isLive = false;
    return {
        name: 'athleticaos-search-visibility',
        configResolved: function (config) {
            isLive = config.mode === 'production' && config.env.VITE_ENV !== 'staging';
        },
        generateBundle: function () {
            this.emitFile({ type: 'asset', fileName: 'robots.txt', source: isLive ? ROBOTS_LIVE : ROBOTS_HIDDEN });
        },
        transformIndexHtml: function (html) {
            if (isLive)
                return html;
            var tag = '<meta name="robots" content="noindex, nofollow" />';
            var robots = /<meta\s+name="robots"\s+content="[^"]*"\s*\/?>/i;
            return robots.test(html) ? html.replace(robots, tag) : html.replace('</head>', "  ".concat(tag, "\n</head>"));
        },
    };
}
// https://vitejs.dev/config/
export default defineConfig({
    define: {
        'import.meta.env.VITE_GIT_SHA': JSON.stringify(gitSha),
    },
    plugins: [react(), searchVisibility()],
    resolve: {
        alias: {
            '@': path.resolve(__dirname, './src'),
        },
    },
    server: {
        port: 5173,
        proxy: {
            '/api': {
                target: 'http://localhost:8080',
                changeOrigin: true,
            },
        },
    },
    preview: {
        headers: {
            'Content-Security-Policy-Report-Only': localCspPolicy,
            'Reporting-Endpoints': 'csp="http://localhost:8080/api/public/csp-report"',
        },
    },
    build: {
        target: 'es2015',
        chunkSizeWarningLimit: 9000,
        rollupOptions: {
            output: {
                manualChunks: {
                    'vendor-react': ['react', 'react-dom', 'react-router', 'react-router-dom'],
                    'vendor-charts': ['recharts'],
                    'vendor-icons': ['@phosphor-icons/react'],
                    'vendor-forms': ['react-hook-form', '@hookform/resolvers', 'zod'],
                    'vendor-three': ['three'],
                }
            }
        }
    },
});
