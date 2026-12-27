// Writes the phone app's copy of the public-suffix table from src/lib/publicSuffixData.ts.
//   node scripts/psl-rust.mjs          write it
// src/lib/publicSuffixRust.test.ts fails while the copy is stale.
import { readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const at = (p) => fileURLToPath(new URL(`../${p}`, import.meta.url));
export const RUST_FILE = "mobile/core/src/site/psl_data.rs";

export function rustTable(ts) {
  // The data file is plain literals: dropping the type annotations leaves JavaScript.
  const body = ts.replace(/export const (\w+)\s*:[^=]+=/g, "const $1 =");
  const { SECOND_LEVEL, EXTRA, WILDCARD, EXCEPTION } = new Function(`${body}\nreturn { SECOND_LEVEL, EXTRA, WILDCARD, EXCEPTION };`)();
  const list = (name, items) => `pub const ${name}: &[&str] = &[\n${items.map((i) => `    ${JSON.stringify(i)},\n`).join("")}];\n`;
  const second = Object.entries(SECOND_LEVEL).map(([tld, l]) => `    (${JSON.stringify(tld)}, ${JSON.stringify(l)}),\n`).join("");
  return [
    "// Written by scripts/psl-rust.mjs from src/lib/publicSuffixData.ts. Don't edit.\n",
    `pub const SECOND_LEVEL: &[(&str, &str)] = &[\n${second}];\n`,
    list("EXTRA", EXTRA), list("WILDCARD", WILDCARD), list("EXCEPTION", EXCEPTION),
  ].join("\n");
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  writeFileSync(at(RUST_FILE), rustTable(readFileSync(at("src/lib/publicSuffixData.ts"), "utf8")));
}
