# SWOLO native design system and working checklist

## Direction and audit
The supplied references emphasise strong identity, simple typography, compact actions, quiet tonal surfaces and media at the centre. We keep the direction established in the first pass: cool, slightly green neutral surfaces and near-black type with a restrained lime action. The new references reinforce the identity and density decisions; their full-bleed photos, stories, counts, messages and maps are not added because this app has no corresponding native features or real media. No reference branding is reproduced. iOS uses SF Symbols and native navigation; Android uses Material symbols and native Compose controls. Both use system fonts and respect system text scaling.

Repository inventory: both apps contain sign-in/registration, text feed and local drafts, clubs and membership/ownership management, events and registrations, people/follow/block, notifications, profile editing and destructive account actions. iOS uses stacks, tabs, lists and sheets; Android uses bottom navigation and dialogs. Android also provides a notification shortcut in the header, with Back returning to the previous destination. People, notifications and several management flows are loaded differently on the two platforms. No onboarding, media, comments UI, messaging, maps, achievements or trainer screens are implemented; no mock destinations have been added.

## Canonical tokens
`tokens.json` is the source of truth. Run `python3 scripts/generate_design_tokens.py` after a change; `python3 scripts/check_design.py` verifies generated color/spacing/shape/size mappings and selected contrast pairs. Colors provide light and dark background, surface, text, accent, status and control-outline roles. The visual palette is intentionally small; semantic containers have their own roles. The decorative border is softer than the control outline, which is checked to at least 3:1 on the main surface. The check is limited to specified pairs, not proof of all rendered contrast.

The 4-point/dp spacing scale, radii and component sizes are generated on both platforms. Typography is native system sans-serif: display = large title bold / headlineLarge bold; screen = title2 / headlineMedium; section = headline / titleLarge; body = body / bodyLarge; supporting = subheadline / bodyMedium; metadata = caption / labelMedium. These roles, icon, motion, elevation and border rules are **documented mappings**, not all generated or fully consumed across screens yet. Native sheets/dialogs use platform transitions and elevation; reduced-motion preferences remain system-managed. Do not add decorative motion or haptics without a functional reason.

## Component usage
* **Primary action:** lime with dark text, one per task; primary submit buttons expose native press and disabled feedback. Text actions use the interactive role. Destructive actions use the platform's destructive/error treatment. Do not colour-code status without text.
* **Surface:** `SWCard` on Android / `swCardRow` on iOS for real content groups. Subtle tone, no strong shadow. Native grouped lists remain appropriate for settings and management.
* **Identity:** `SWIdentity` uses an initial in a neutral circle, not a fabricated photo; the initial is hidden from assistive technology, leaving the real display name.
* **Status:** `SWStatus` is a small, wrapping text capsule; use for actual membership or draft states, not decoration. Text remains the state signal.
* **Form field:** iOS `SWField` retains a visible label and accessible name; Android `OutlinedTextField` has a persistent label. Use correct secure input and keyboard. Errors remain server-level alerts in existing flows; field-specific validation remains incomplete.
* **Privacy choice:** Android `SWCheckRow` exposes a single labeled checkbox target; iOS keeps native toggles. Do not nest independent click targets.
* **Navigation and overlays:** retain native tabs, back, sheets and confirmations. Safe-area/IME handling is native; system pressed/focus feedback is retained. Loading disables applicable actions and shows progress. Do not substitute visual effects for interaction semantics.

Component previews are available in `DesignSystem.swift` and `DesignSystem.kt`; they have not been rendered in this environment. Source-level tokens/components are a foundation, not a declaration that every state or device is polished.

## Screen/platform checklist
Source changes below are **unbuilt and not device-verified**. “Native controls” means an intentional native implementation using the shared canvas/tint or Compose theme, not pixel-level parity.

| Existing area | iOS | Android | Remaining review |
|---|---|---|---|
| Sign-in, registration | shared canvas, persistent labels and primary action | themed form, primary action, keyboard types and progress | autofill, field errors, large text and keyboard |
| Feed | shared canvas, identity, content rows, empty/load/error | themed card, identity, loading/empty and actions | compact/large layouts, refresh and action states |
| Draft creation, list, edit, retry, removal | shared canvas, labels, status, native sheet/dialog | themed cards, status, dialogs | lengthy content, screen-reader order, failure states |
| Club list and join | shared canvas, content rows and membership status | themed cards and membership status | large text and role-specific controls |
| Club requests, ownership transfer/offers | shared canvas and native list/dialog | themed native dialogs | long lists, paging and confirmation accessibility |
| Event list, create and cancel | shared canvas, rows, labeled form | themed cards and native create/cancel dialogs | date entry parity, keyboard, destructive feedback |
| My registrations | shared canvas, native list, loading/error | themed native dialog | long lists, paging, cancellation confirmation |
| People, follow requests and blocks | shared canvas, identity and native lists | identity, themed surfaces, loading and error | large text, multiple action layout and semantics |
| Profile and privacy | shared canvas, identity, persistent labels and toggles | identity, fields and labeled checkbox rows | save feedback, validation, keyboard and scaling |
| Notifications | shared canvas and content rows, loading/error | themed rows and loading/error; header shortcut | back flow, reading states and large text |
| Sign-out and deletion | native confirmations and labeled deletion fields | themed dialogs, secure input | destructive semantics and real-device verification |

Still required before calling this a full redesign: replace remaining per-screen hard-coded spacing with tokens, complete generated type and interaction-state mappings, audit all dialog/row interactions and individual accessibility labels, provide field-associated validation and success feedback where appropriate, and verify system bars, scroll/IME, large text, screen-reader and all real backend journeys. Check compact phones, landscape and supported tablets on both systems in light and dark. Current appearance and navigation have not been compared to simulator screenshots. No backend contracts or storage schema were changed.
