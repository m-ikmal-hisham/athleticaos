import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import fs from 'fs'
import path from 'path'
import { fileURLToPath } from 'url'
import { execSync } from 'child_process'

const __dirname = path.dirname(fileURLToPath(import.meta.url))

const localCspPolicy = fs
  .readFileSync(fileURLToPath(new URL('./csp/policy.production.txt', import.meta.url)), 'utf8')
  .split(/\r?\n/)
  .map((line) => line.trim())
  .filter(Boolean)
  .join(' ')
  .replace(/https:\/\/api\.athleticaos\.com/g, 'http://localhost:8080')

let gitSha = 'unknown'
try {
  gitSha = execSync('git rev-parse --short HEAD').toString().trim()
} catch (e) {
  console.warn('Could not get git sha', e)
}

// Staging builds (VITE_ENV=staging) tell search engines not to list the site, so only the live
// platform appears in results. Production keeps index.html's own "index, follow". This works on any
// CloudFront plan, unlike a response-header policy; staging-api sends the same as an nginx header.
function stagingNoindex() {
  let isStaging = false
  return {
    name: 'athleticaos-staging-noindex',
    configResolved(config: { env: Record<string, string> }) {
      isStaging = config.env.VITE_ENV === 'staging'
    },
    transformIndexHtml(html: string) {
      if (!isStaging) return html
      const tag = '<meta name="robots" content="noindex, nofollow" />'
      const robots = /<meta\s+name="robots"\s+content="[^"]*"\s*\/?>/i
      return robots.test(html) ? html.replace(robots, tag) : html.replace('</head>', `  ${tag}\n</head>`)
    },
  }
}

// https://vitejs.dev/config/
export default defineConfig({
  define: {
    'import.meta.env.VITE_GIT_SHA': JSON.stringify(gitSha),
  },
  plugins: [react(), stagingNoindex()],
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
})
