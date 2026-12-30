import assert from "node:assert/strict";
import { test } from "node:test";
import type { AiStep } from "../api/aiBroadcasts";
import { lookAgain } from "./lookAgain.ts";

const startsAt = "2026-12-31T11:00:00Z";
const before = (ms: number) => Date.parse(startsAt) - ms;
const at = (step: AiStep) => ({ status: "SCHEDULED", step, startsAt }) as const;

test("AI가 읽고 쓰는 동안에만 3초마다 다시 본다", () => {
  assert.equal(lookAgain(at("READING"), 0), 3_000);
  assert.equal(lookAgain(at("WRITING"), 0), 3_000);
  assert.equal(lookAgain(at("ASKING"), 0), false);
  assert.equal(lookAgain(at("REVIEWING"), 0), false);
  assert.equal(lookAgain(undefined, 0), false);
});

test("승인한 뒤에는 시작 시각에 맞춰 보고, 켜질 때까지 다시 본다", () => {
  assert.equal(lookAgain(at("APPROVED"), before(3_600_000)), 60_000);
  assert.equal(lookAgain(at("APPROVED"), before(20_000)), 20_000);
  assert.equal(lookAgain(at("APPROVED"), before(0)), 3_000);
  assert.equal(lookAgain(at("APPROVED"), before(-60_000)), 3_000);
});

test("켜진 뒤에는 다시 보지 않는다", () => {
  assert.equal(
    lookAgain({ ...at("APPROVED"), status: "LIVE" }, before(0)),
    false,
  );
});
