# SWOLO design system

## Direction

SWOLO uses a confident clubhouse visual language for an active community: warm paper backgrounds for approachability, deep blue-green surfaces for focus, and coral actions for energy. Photography and member identity stay primary; decoration stays quiet.

The system is shared across iOS and Android, while navigation, sheets, menus, and feedback use each platform's native conventions.

## Canonical tokens

### Color

| Role | Light | Dark | Use |
|---|---|---|---|
| `action.primary` | `#E95768` | `#FF7180` | Main actions, selected states |
| `action.primaryPressed` | `#C83D53` | `#E95768` | Pressed / focused action |
| `brand.deep` | `#123E45` | `#B9E0D8` | Accent headings, secondary actions |
| `surface.canvas` | `#F7F5F0` | `#0E1B1E` | App background |
| `surface.card` | `#FFFBF7` | `#17282C` | Cards, rows, forms |
| `surface.grouped` | `#E9E5DE` | `#20363A` | Grouped controls and subtle fills |
| `text.primary` | `#172126` | `#F4F4EF` | Main copy |
| `text.secondary` | `#586467` | `#B7C3C1` | Supporting copy |
| `border.subtle` | `#D7D4CC` | `#385055` | Outlines and separators |
| `status.success` | `#2F8067` | `#65C7A4` | Confirmed / complete |
| `status.warning` | `#B66B21` | `#F0B66A` | Pending / attention |
| `status.error` | `#B73748` | `#FF8992` | Destructive / failed |

Never use raw color literals in a screen. Use the semantic roles above.

### Spacing and sizing

The base unit is 4. Use `xs=4`, `sm=8`, `md=12`, `lg=16`, `xl=24`, `2xl=32`, `3xl=40`. Standard screen gutters are 20pt/dp. Primary controls are at least 48pt/dp high, and icon-only controls are at least 44pt/dp on iOS and 48dp on Android.

### Type

Use the platform system sans with rounded emphasis for headings. Semantic roles are display, screen title, section title, body, supporting, caption, label, and numeric emphasis. iOS uses Dynamic Type-compatible system styles where possible; Android uses scalable `sp` values through Compose typography.

### Shape and depth

- Small control: 12pt/dp radius
- Card: 20pt/dp radius
- Sheet / featured surface: 28pt/dp radius
- Pill: fully rounded
- Border: 1pt/dp subtle outline
- Raised surface: restrained shadow/elevation, never a heavy glow

### Motion and states

Use quick native press feedback, clear selected states, and visible loading/error/success states. Reduce motion should remove scale and nonessential transitions. Color is always paired with text, icon, or layout for status.

## Component rules

- **Primary action:** one coral filled button per screen; use native button semantics and a minimum 48pt/dp target.
- **Secondary action:** outlined or text action in deep blue-green; never compete with the primary action.
- **Cards and rows:** use a warm/light or deep/dark surface, 20pt/dp corners, 16pt/dp internal padding, and a subtle border.
- **Inputs:** persistent labels, rounded native fields, clear focus and validation feedback.
- **Navigation:** active destination is shown with coral or a filled tonal indicator; platform navigation patterns remain native.
- **Empty and loading states:** explain what is happening and provide one useful next action; avoid decorative filler.

## Screen checklist

- [x] Onboarding and authentication
- [x] Feed, post creation, likes, and local drafts
- [x] Clubs, membership requests, and ownership transfer
- [x] Events, registration, cancellation, and registrations list
- [x] People, follow requests, blocks, and discovery
- [x] Notifications
- [x] Account, profile editing, sign-out, and deletion
- [x] Light/dark semantic theme foundations on both platforms
- [x] Native pressed, disabled, loading, confirmation, and destructive states retained

## Platform expression

iOS uses SwiftUI materials, Lists, NavigationStack, sheets, confirmation dialogs, SF Symbols, and Dynamic Type. Android uses Compose Material foundations, navigation-style surfaces, dialogs, ripple feedback, TalkBack semantics, and font scaling. The visual intent is shared; the interaction grammar is native.
