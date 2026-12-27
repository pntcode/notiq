# Design: the Notiq website ("runbook binder")

The site in `docs/` reads as one binder: a cobalt cover, three coloured divider tabs, white sheets.

## Colour
- Cover `#1b2fb5` (header, hero, download, footer; same in both themes)
- Dividers: Servers `#07103f`, Passwords `#b8321a`, Notes `#0a6344`, always with white text
- Tab yellow `#ffd23f`: the primary action and the selected tab, with ink `#0e1230`
- Page: white / `#eef0f8`; dark theme `#0d1026` / `#141936`

## Type
Archivo variable, self-hosted (`docs/fonts/archivo.woff2`, OFL). Headings: width 118%, weight 800-850. Body: normal width.

## Components
- Folder tabs (rounded top only) label sections and switch the hero screenshot.
- Facts are ruled index rows (term, description), not cards.
- Screenshots are the imagery, from `docs/shots/`.

## Rules
No third-party requests. No kickers above headings. No claim the app cannot back. Motion: the hero sheet wipe and small tab lifts only.
