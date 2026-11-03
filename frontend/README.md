# HEIMDALL frontend

React, TypeScript, Vite, Tailwind CSS frontend for the HEIMDALL engineering review console.

## Local development

1. Install Node.js 20 or newer.
2. Copy `.env.example` to `.env` only if local frontend configuration is required.
3. Install dependencies: `npm ci`.
4. Start the development server: `npm run dev`.
5. Run checks: `npm test` and `npm run build`.

The frontend must not contain GitHub App private keys, webhook secrets, model provider keys, or other server credentials. Keep those in the backend environment.

## Design and product constraints

- Engineering-focused interface. No purple gradients, pill-shaped controls, emoji icons, stock AI imagery, fake testimonials, fake customer counts, or invented product metrics.
- No decorative scroll effects. Reduced-motion preferences are respected.
- API-backed information must have honest loading, error, empty, and disconnected states.
- Review recommendations are advisory. Human maintainers retain merge authority.
- Privacy and terms pages are pre-release drafts. They must be reconciled with the deployed data flows and reviewed before public launch.
- Public launch is blocked until a custom domain with HTTPS is configured, the final favicon is verified, legal pages are finalized, branding is checked for unwanted third-party attribution, and the launch checklist is evidenced.

## Phase 4.2 integration note

This package updates the visual system, navigation hierarchy, and pre-release legal copy while preserving the existing API client and review workflow. GitHub installation, repository browsing, pull request browsing, and changed-file selection must be wired to the exact Phase 4.1 backend controller routes and DTOs. Do not add mock GitHub records or guess endpoint contracts.
