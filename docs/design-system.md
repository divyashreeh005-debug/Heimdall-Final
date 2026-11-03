# HEIMDALL Design System

This document specifies the actual design tokens, components, patterns, and conventions used across the HEIMDALL web console.

## 1. Design Philosophy

HEIMDALL is an evidence-driven developer tool for engineering teams assessing pull request quality and merge risk. The visual system prioritizes clarity, structural hierarchy, accessibility, and functional honesty over decorative flourishes.

- **No purple gradients** or generic AI glow effects.
- **No pill-shaped buttons** or excessively rounded capsules.
- **No emoji icons** in UI chrome.
- **No fabricated metrics**, counters, or mock activity.
- **No "Made with AI"** or template branding.

---

## 2. Color Palette & Tokens

### Surfaces & Backgrounds
| Token | Hex | Tailwind Class | Usage |
|---|---|---|---|
| Deep Ink | `#070b12` | `bg-ink-950` | Primary viewport background |
| Surface Ink | `#0c121c` | `bg-ink-900` | Sidebar, cards, containers |
| Elevated Ink | `#121a27` | `bg-ink-800` | Hover states, elevated cards |
| Interactive Ink | `#1a2434` | `bg-ink-700` | Active navigation items |

### Text & Foreground
| Token | Hex / Class | Usage |
|---|---|---|
| Primary Text | `#ffffff` (`text-white`) | Headings, active values, high-contrast labels |
| Body Text | `#f1f5f9` (`text-slate-100`) | Standard body copy |
| Secondary Text | `#cbd5e1` (`text-slate-300`) | Descriptions, card content |
| Muted Text | `#94a3b8` (`text-slate-400`) | Metadata, helper text |
| Subdued Text | `#64748b` (`text-slate-500`) | Microcopy, category markers, timestamps |

### Borders & Dividers
| Token | Hex / Class | Usage |
|---|---|---|
| Default Border | `#1e293b` (`border-slate-800`) | Card outlines, dividers, nav borders |
| Subtle Border | `#334155` (`border-slate-700`) | Input borders, separator lines |

### Brand Accent
| Token | Hex | Tailwind Class | Usage |
|---|---|---|---|
| Accent Cyan | `#3ee0c3` | `text-accent`, `bg-accent` | Primary brand indicator, active highlights |
| Accent Muted | `#1f6f64` | `text-accent-muted` | Low-emphasis brand cues |

### Semantic Status
| Status | Text Color | Border Color | Dot / Indicator |
|---|---|---|---|
| UP / Success | `text-emerald-300` | `border-emerald-500/40` | `bg-emerald-500` |
| DOWN / Danger | `text-rose-300` | `border-rose-500/40` | `bg-rose-500` |
| Warning / Pending | `text-amber-200` | `border-amber-500/40` | `bg-amber-400` |
| Neutral / Unknown | `text-slate-300` | `border-slate-600` | `bg-slate-500` |

---

## 3. Typography

HEIMDALL uses two primary typefaces:
- **UI & Content**: `IBM Plex Sans`, fallback `Segoe UI`, `sans-serif`
  - Body: 14px (`text-sm`), regular or medium
  - Headings: 18px (`text-lg`), 24px (`text-2xl`), 30px (`text-3xl`), semi-bold (`font-semibold`)
- **Code & Identifiers**: `IBM Plex Mono`, fallback `Consolas`, `monospace`
  - Badges, version numbers, phases, key-value pairs, tracking labels (`tracking-[0.22em]`, `text-xs`)

---

## 4. Spacing & Grid System

- Spacing follows a 4px modular scale (`p-2`, `p-3`, `p-5`, `p-6`, `p-8`).
- Page layout uses a responsive split grid:
  - Sidebar: fixed `16rem` (`w-64`) on desktop, collapsible / top-stacked on narrow viewports.
  - Main view: `px-8 py-8`, max content width constrained by readable layout.
  - Dashboard cards: responsive grid (`grid gap-4 md:grid-cols-3`).

---

## 5. Corner Radii & Borders

- Modest corner radii are enforced consistently:
  - Badges and micro-tags: `rounded-md` (3px to 6px) — **no `rounded-full` pill badges**.
  - Navigation links and form controls: `rounded-lg` (8px).
  - Cards and panels: `rounded-xl` (12px).
- Borders are explicit 1px solid (`border border-slate-800`), avoiding unbordered floating panels.

---

## 6. Component Conventions

### Card (`<Card />`)
```tsx
<Card title="Database" action={<Badge tone="success">UP</Badge>}>
  <p className="text-sm text-slate-300">Connected to PostgreSQL catalog 'heimdall'</p>
</Card>
```
- Uniform padding `p-5`.
- Header flexbox with uppercase tracking title and optional action element.
- Semi-transparent background `bg-ink-900/80` with subtle elevation.

### Badge (`<Badge />`)
```tsx
<Badge tone="success">UP</Badge>
<Badge tone="warning">not implemented</Badge>
```
- Modest radius (`rounded-md`), modest padding (`px-2 py-0.5`).
- Semantic border and text tone. Never styled as a pill.

### Status Indicator (`<StatusDot />`)
```tsx
<StatusDot status="UP" />
```
- 10px circular indicator (`w-2.5 h-2.5 rounded-full`) indicating health state with accessible color representation.

---

## 7. Icon Usage

- SVG icons from **Lucide** (`lucide-react`).
- Icons must serve a clear functional purpose (status, navigation, external link, check).
- Emoji are strictly prohibited in user-facing UI chrome.
- Icon stroke width: standard 1.75px or 2px, size 16px–20px (`w-4 h-4` or `w-5 h-5`).

---

## 8. Motion & Animation Rules

- Animation is restricted to functional state transitions (spinners on loading, subtle fade on mount).
- No scroll-triggered parallax, bouncing cards, or decorative particle effects.
- All animated elements must respect user system preferences:
  `@media (prefers-reduced-motion: reduce)` / `motion-reduce:animate-none`.

---

## 9. Accessibility (a11y)

- Color contrast meets WCAG AA standards (high-contrast text against dark backgrounds).
- Semantic landmark elements (`<aside>`, `<main>`, `<nav>`, `<header>`, `<section>`).
- Buttons and interactive links have clear focus visible rings (`focus-visible:ring-2 focus-visible:ring-accent`).
- Status values are conveyed via both text labels and color (not color alone).
