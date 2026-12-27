import { describe, expect, it } from "vitest";
import ts from "./publicSuffixData.ts?raw";
import rust from "../../mobile/core/src/site/psl_data.rs?raw";
import { rustTable } from "../../scripts/psl-rust.mjs";
import cases from "./siteMatchCases.json";
import { siteMatches } from "./publicSuffix";
import { hostOf } from "./loginEntry";

const lf = (s: string) => s.replace(/\r\n/g, "\n");

describe("the phone's copy of the matching rules", () => {
  it("has the same public-suffix table (run: node scripts/psl-rust.mjs)", () => {
    expect(lf(rust)).toBe(rustTable(lf(ts)));
  });

  // mobile/core reads the same file.
  it.each(cases as [string, string, boolean][])("page %s, saved %s: %s", (page, saved, match) => {
    expect(siteMatches(page, hostOf(saved))).toBe(match);
  });
});
