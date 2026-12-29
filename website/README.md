# Notiq website

The React and Vite project here is separate from the desktop app. GitHub Pages serves the pre-rendered files in `../docs/`.

## Development

Use Node.js 22.12 or newer. Install the root dependencies first for TypeScript and the QR code generator.

```sh
bun install --frozen-lockfile
cd website
bun install --frozen-lockfile
npm run dev
```

Run `npm run build` in this directory to refresh the static pages and bundles in `../docs/`. Run `npm test` for the browser checks against the build at the project subpath. These use Chrome or a Chromium installation selected by `CHROME_PATH`. Use `npm run preview` for a local production preview.

## Content and publishing

- Edit release links and FAQ content in `src/content.js`. The source images, social preview and recording live in `../docs/`. The generated local `public/` folder mirrors these files.
- Guide chapters come from `../src/config/guide.ts`. The website build emits `guide-template.html` with updated bundle URLs. For chapter-only updates run `node scripts/build-guide.mjs` from the repo root as before.
- After editing the site, commit the source, guide template and generated changes in `../docs/` together. Review obsolete hashed files in `docs/assets/` when publishing a new bundle. Keep site verification files and other existing media.
- Run `node scripts/build-guide.mjs --check` at the repository root before submitting changes.
