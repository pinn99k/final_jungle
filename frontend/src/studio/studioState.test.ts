import assert from "node:assert/strict";
import test from "node:test";
import { QueryClient, QueryObserver } from "@tanstack/react-query";
import {
  type LocalStatus,
  localAfterStartFailure,
  resolveUnknownStart,
  studioState,
  watchStartResult,
} from "./studioState.ts";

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

test("T-127-3 시작 소식을 먼저 받은 뒤 응답만 유실돼도 켜는 탭이 송출을 유지한다", () => {
  const sending = { now: "LIVE", otherTab: false };
  for (const code of ["NETWORK", "BAD_RESPONSE"]) {
    const afterFailure = localAfterStartFailure(code, "SCHEDULED", true, false);
    assert.equal(afterFailure, "LIVE");
    assert.deepEqual(
      studioState(afterFailure, "SCHEDULED", true, false),
      sending,
    );
  }
});

test("T-127-3 응답 유실 뒤 소식이나 LIVE 재조회로 방송 중을 알면 송출을 이어 가고 SCHEDULED면 되돌린다", () => {
  const sending = { now: "LIVE", otherTab: false };
  const unknown = localAfterStartFailure("NETWORK", "SCHEDULED", false, false);
  assert.equal(unknown, "START_UNKNOWN");
  assert.deepEqual(studioState(unknown, "SCHEDULED", false, false), {
    now: "SCHEDULED",
    otherTab: false,
  });

  // 응답 유실 뒤 재조회로 LIVE 확인
  assert.deepEqual(studioState(unknown, "LIVE", false, false), sending);
  assert.equal(resolveUnknownStart(unknown, "LIVE"), "LIVE");

  // 응답 유실 뒤 시작 소식 수신
  assert.deepEqual(studioState(unknown, "SCHEDULED", true, false), sending);

  // 실제로 켜지지 않았음이 재조회로 확인되면 SCHEDULED로 돌아가 다른 탭 시작 시 대기한다
  const confirmedOff = resolveUnknownStart(unknown, "SCHEDULED");
  assert.equal(confirmedOff, "SCHEDULED");
  assert.deepEqual(studioState(confirmedOff, "SCHEDULED", true, false), {
    now: "LIVE",
    otherTab: true,
  });
});

test("T-127-3 시작과 직후 조회가 실패하고 재연결로 시작 전을 확인한 A는 B가 켜도 대기한다", async (t) => {
  const client = new QueryClient();
  const queryKey = ["broadcast", 1];
  const scheduled = { status: "SCHEDULED" } as const;
  let offline = true;
  const observer = new QueryObserver(client, {
    queryKey,
    initialData: scheduled,
    refetchOnMount: false,
    retry: false,
    queryFn: async () => {
      if (offline) throw new Error("NETWORK");
      return scheduled;
    },
  });
  t.after(observer.subscribe(() => {}));
  let local: LocalStatus = localAfterStartFailure(
    "NETWORK",
    "SCHEDULED",
    false,
    false,
  );
  const stop = watchStartResult(client, queryKey, (actual) => {
    local = resolveUnknownStart(local, actual);
  });
  assert.ok(stop);
  t.after(stop);

  assert.equal((await observer.refetch()).status, "error");
  client.setQueryData(queryKey, scheduled);
  assert.equal(local, "START_UNKNOWN");

  // useReadAgain은 연결이 복구되면 같은 내용이어도 서버에서 다시 읽는다.
  offline = false;
  await client.cancelQueries({ queryKey });
  await client.refetchQueries({ queryKey, type: "active" });
  assert.equal(local, "SCHEDULED");
  const afterNews = resolveUnknownStart(local, "LIVE");
  assert.deepEqual(studioState(afterNews, "SCHEDULED", true, false), {
    now: "LIVE",
    otherTab: true,
  });
  assert.equal(
    studioState("STARTING", "SCHEDULED", true, false).otherTab,
    false,
  );
});

test("T-127-3 시작 실패 전에 보낸 조회의 늦은 답은 무시하고 새 조회로 송출을 확인한다", async (t) => {
  const client = new QueryClient();
  const queryKey = ["broadcast", 1];
  const pending = client.fetchQuery({
    queryKey,
    queryFn: async () => ({ status: "SCHEDULED" }),
  });
  const results: string[] = [];
  const stop = watchStartResult(client, queryKey, (status) =>
    results.push(status),
  );
  assert.ok(stop);
  t.after(stop);
  await pending;
  await client.fetchQuery({
    queryKey: ["broadcast", 2],
    queryFn: async () => ({ status: "ENDED" }),
  });
  assert.deepEqual(results, []);
  await client.fetchQuery({
    queryKey,
    queryFn: async () => ({ status: "LIVE" }),
  });
  assert.deepEqual(results, ["LIVE"]);
});

test("T-127-3 서버가 명시적으로 거절한 실패는 SCHEDULED로 되돌리고 종료는 항상 우선한다", () => {
  const rejected = localAfterStartFailure("FORBIDDEN", "LIVE", true, false);
  assert.equal(rejected, "SCHEDULED");
  assert.deepEqual(studioState(rejected, "LIVE", true, false), {
    now: "LIVE",
    otherTab: true,
  });

  assert.equal(
    localAfterStartFailure("NETWORK", "ENDED", false, false),
    "ENDED",
  );
  assert.equal(
    localAfterStartFailure("INVALID_STATE", "SCHEDULED", false, true),
    "ENDED",
  );
  assert.equal(resolveUnknownStart("ENDED", "LIVE"), "ENDED");
});

test("T-127-3 종료 소식과 조회, 종료 응답이 모두 늦은 시작보다 우선한다", () => {
  assert.equal(studioState("LIVE", "LIVE", true, true).now, "ENDED");
  assert.equal(studioState("SCHEDULED", "ENDED", true, false).now, "ENDED");
  assert.equal(studioState("ENDED", "LIVE", true, false).now, "ENDED");
});
