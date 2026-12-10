# Content Security Policy (Report-Only)

This directory holds the single source of truth for the frontend Content Security Policy.

## Files

- `policy.production.txt`: directives for the production site (`https://api.athleticaos.com`).
- `policy.staging.txt`: directives for the staging site (`https://staging-api.athleticaos.com`).

Each file lists one directive per line for readability. The header value is formed by joining the lines with a single space.

## How it is deployed

The policy is sent in **report-only** mode (`Content-Security-Policy-Report-Only`), so browsers log and report violations without blocking anything for users.

CloudFront holds the live copy of these headers:

- `Content-Security-Policy-Report-Only`: the lines of the matching policy file joined with a single space.
- `Reporting-Endpoints`: `csp="https://api.athleticaos.com/api/public/csp-report"` (or the staging API URL on staging).

When updating a policy here, update the corresponding CloudFront response headers policy to match.

## Testing locally

`vite.config.ts` attaches `Content-Security-Policy-Report-Only` and `Reporting-Endpoints` to `vite preview` only (not `vite dev`, because React Fast Refresh injects an inline script during development). It reads `policy.production.txt` and swaps the API origin to `http://localhost:8080`.

To test locally:

1. Start the backend on `http://localhost:8080`.
2. Build and preview the frontend:
   ```bash
   cd frontend
   npm run build
   npm run preview
   ```
3. Browse the preview site and watch the backend logs for lines prefixed with `CSP report:`.
