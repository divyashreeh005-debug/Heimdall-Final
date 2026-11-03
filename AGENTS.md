# HEIMDALL: Product, Engineering, and Design Standards

Permanent engineering and design standards for HEIMDALL development across all phases.

## Design Philosophy

Build a credible, professional developer tool for engineers who care about code quality, security, and reliability. Prioritize clarity, usability, consistency, accessibility, and real functionality over visual effects.

The interface must not resemble a generic AI-generated template, hackathon mockup, or hastily assembled SaaS landing page.

## Prohibited Design Patterns

Never use:

- Purple gradients or generic AI-style gradient backgrounds.
- Pill-shaped buttons or excessive rounded corners (use modest corner radii like `rounded-md` or `rounded-lg`).
- Emoji icons in the interface.
- Generic AI-generated stock photos or obviously artificial imagery.
- Copied Cursor animations or imitation branding.
- Excessive scroll-triggered animations, parallax, or distracting transitions.
- Vague hero copy such as "Revolutionizing the future of code."
- Fake customer reviews, testimonials, company logos, or endorsements.
- Fake customer counters, repository counts, review counts, adoption statistics, or performance metrics.
- Fabricated benchmark results or unsupported accuracy claims.
- Placeholder dashboard data presented as real operational data.
- Decorative elements without a functional purpose.
- "Made with AI" badges or similar promotional labels.

Do not substitute alternative versions of these same patterns.

## Visual Design System

- Use neutral surfaces (`ink-950`, `ink-900`, `ink-800`), strong typography, clear hierarchy, and restrained functional accent colors (`accent` teal: `#3ee0c3`, `accent-muted`: `#1f6f64`, status semantic colors for success, warning, danger).
- Maintain consistent spacing, borders (`border-slate-800`), typography (`IBM Plex Sans` for UI, `IBM Plex Mono` for code/identifiers), and component behavior.
- Use modest corner radii (`rounded-md`, `rounded-lg`, `rounded-xl`). Avoid `rounded-full` for buttons and badges.
- Use a consistent SVG icon library, specifically `Lucide` (`lucide-react`).
- Animate only when motion communicates state or improves usability.
- Respect reduced-motion preferences (`motion-reduce:animate-none`).
- Make the interface responsive and accessible (proper ARIA semantics, color contrast, keyboard navigation).
- Implement deliberate loading, empty, error, success, and disabled states.
- Clearly label any sample data and never confuse it with production data.
- Document the actual palette, typography, spacing, and component conventions in `docs/design-system.md`.

## Website and Dashboard Requirements

The product must explain what HEIMDALL does, who it serves, and what outcome it provides.

Preferred positioning:

**"Evidence-driven pull request review."**

Explain that HEIMDALL coordinates specialized review agents, examines repository context, verifies findings against available evidence, and helps developers assess merge risk.

Never claim that HEIMDALL guarantees bug-free code or perfectly safe merges.

Dashboard content must reflect actual backend state:
- If no repositories are connected, show a useful empty state.
- If no reviews exist, explain the next step.
- If a review is running, display its actual status.
- If a dependency fails, show an honest error state.

Do not add fake signup flows, fake repository connections, fabricated activity, or decorative buttons.

## Icons, Imagery, and Copywriting

- Use consistent SVG icons (Lucide) rather than emoji.
- Do not add stock photography merely to fill space. Prefer actual product diagrams, useful data representations, or no image when imagery adds no value.
- Write specific, technically credible copy. Avoid filler, exaggerated claims, repeated AI buzzwords, and vague promises.

## No Fake Functionality

- Every button must perform its advertised action.
- Forms must validate inputs and handle errors.
- API-backed content must reflect real API responses.
- Repository status must come from the actual integration.
- Review status must reflect real jobs.
- Findings must originate from the review pipeline.
- Risk scores must come from the configured risk engine.
- Never fabricate a successful response when a dependency is unavailable.
- If a feature is not implemented, clearly identify it as unavailable or leave it out.

## Mandatory Pre-Launch Requirements

HEIMDALL must not be declared launched or production-ready until all applicable requirements are verified.

### Domain and Hosting
- Connect a custom domain controlled by the project owner.
- Configure and verify DNS.
- Configure HTTPS and verify certificate validity.
- Verify the production deployment and environment configuration.

### Branding
- Create and install a proper HEIMDALL favicon.
- Verify it in browser tabs and supported contexts.
- Remove "Made with AI" labels, template branding, and unintended development badges.
- Keep the product name and branding consistent.

### Privacy and Legal
- Publish a Privacy Policy page.
- Publish a Terms and Conditions page.
- Link both from appropriate navigation or the footer.
- Accurately document collected, stored, processed, shared, and retained data.
- Document GitHub permissions, repository data handling, AI processing, and retention practices as applicable.
- Do not invent legal assurances or claim unverified compliance.
- Obtain appropriate legal review before public launch.

### Security and Functionality
- Verify authentication and authorization.
- Test organization-level data isolation.
- Verify secret management and production configuration.
- Test critical workflows end to end.
- Test failure handling for GitHub, PostgreSQL, and the AI runtime.
- Ensure production data is not replaced by demo data.
- Test mobile responsiveness, accessibility, links, forms, and navigation.

Maintain `docs/launch-checklist.md` with `PASS`, `FAIL`, or `NOT VERIFIED` for every applicable check, plus evidence. Never mark an item PASS without verification. Any mandatory item that fails or remains unverified blocks the production launch.

A custom domain and legal pages are necessary but do not, by themselves, establish production readiness.

## Engineering Workflow

Before implementing any page or component:
1. Inspect the existing design system and project architecture.
2. Reuse existing components where appropriate.
3. Confirm intended behavior and data sources.
4. Make the smallest complete change.
5. Run relevant tests, builds, and accessibility checks.
6. Inspect desktop and mobile layouts.
7. Verify that no prohibited design patterns or fabricated data were introduced.

Avoid unrelated rewrites and unnecessary dependencies.

## Definition of Done

A feature is complete only when its behavior is implemented, its data comes from the correct source, its states are handled, it follows the design system, it contains no fabricated claims, relevant tests are run, and responsiveness and accessibility are checked.

A polished-looking website is not finished unless it is also functionally honest.
