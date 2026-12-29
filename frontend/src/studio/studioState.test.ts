import assert from "node:assert/strict";
import test from "node:test";
import { studioState } from "./studioState.ts";

test("T-127-3 대기 탭은 시작 소식이나 재연결 뒤 조회로 방송 중임을 알고 송출하지 않는다", () => {
  const watching = { now: "LIVE", otherTab: true };
  assert.deepEqual(
    studioState("SCHEDULED", "SCHEDULED", true, false),
    watching,
  );
  assert.deepEqual(studioState("SCHEDULED", "LIVE", false, false), watching);
  assert.equal(
    studioState("SCHEDULED", undefined, false, false).now,
    "SCHEDULED",
  );
});

test("T-127-3 시작 요청을 보낸 탭과 방송 중 다시 들어온 탭은 송출을 유지한다", () => {
  const sending = { now: "LIVE", otherTab: false };
  assert.equal(
    studioState("STARTING", "SCHEDULED", false, false).now,
    "SCHEDULED",
  );
  assert.deepEqual(studioState("STARTING", "SCHEDULED", true, false), sending);
  assert.deepEqual(studioState("LIVE", undefined, false, false), sending);
});

test("T-127-3 종료 소식과 조회, 종료 응답이 모두 늦은 시작보다 우선한다", () => {
  assert.equal(studioState("LIVE", "LIVE", true, true).now, "ENDED");
  assert.equal(studioState("SCHEDULED", "ENDED", true, false).now, "ENDED");
  assert.equal(studioState("ENDED", "LIVE", true, false).now, "ENDED");
});
