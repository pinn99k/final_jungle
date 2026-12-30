import assert from "node:assert/strict";
import { test } from "node:test";
import {
  adjustCamera,
  cameraSettings,
  nextLens,
  switchLens,
  videoSwitcher,
} from "./cameraInput.ts";

const rear = { facingMode: "environment" } as const;
const front = { facingMode: "user" } as const;

function track(deviceId: string, facingMode?: string) {
  const item = {
    kind: deviceId === "mic" ? "audio" : "video",
    readyState: "live",
    muted: false,
    getSettings: () => ({ deviceId, facingMode }),
    stop() {
      this.readyState = "ended";
    },
  };
  return item as unknown as MediaStreamTrack;
}

class Stream {
  tracks: MediaStreamTrack[];
  constructor(tracks: MediaStreamTrack[]) {
    this.tracks = tracks;
  }
  getTracks() {
    return this.tracks;
  }
  getVideoTracks() {
    return this.tracks.filter((t) => t.kind === "video");
  }
  getAudioTracks() {
    return this.tracks.filter((t) => t.kind === "audio");
  }
  addTrack(next: MediaStreamTrack) {
    this.tracks.push(next);
  }
  removeTrack(old: MediaStreamTrack) {
    this.tracks = this.tracks.filter((t) => t !== old);
  }
}
Object.defineProperty(globalThis, "MediaStream", { value: Stream });

function studio(
  ...requests: (MediaStreamTrack | Error | Promise<MediaStreamTrack>)[]
) {
  const camera = track("first", "user");
  const mic = track("mic");
  const stream = new MediaStream([camera, mic]);
  const calls: MediaStreamConstraints[] = [];
  const controller = new AbortController();
  Object.defineProperty(navigator, "mediaDevices", {
    configurable: true,
    value: {
      async getUserMedia(request: MediaStreamConstraints) {
        calls.push(request);
        const answer = await requests.shift();
        if (answer instanceof Error) throw answer;
        assert.ok(answer);
        return new MediaStream([answer]);
      },
    },
  });
  return { camera, mic, stream, calls, controller, signal: controller.signal };
}

test("T-334-1 전면과 후면을 맞바꾸고 방향을 모르면 기기 순서대로 바꾼다", () => {
  assert.deepEqual(nextLens(front, ["a", "b"]), rear);
  assert.deepEqual(nextLens(rear, ["a", "b"]), front);
  assert.deepEqual(nextLens({ deviceId: "b" }, ["a", "b"]), { deviceId: "a" });
  assert.equal(nextLens({ deviceId: "missing" }, ["a", "b"]), undefined);
  assert.equal(nextLens(front, ["a"]), undefined);
  assert.equal(nextLens({}, []), undefined);
});

test("T-334-1 새 입력이 붙을 때까지 기존 영상을 보내고 소리는 건드리지 않는다", async () => {
  const back = track("second", "environment");
  const again = track("first", "user");
  const { camera, mic, stream, calls, signal } = studio(back, again);
  const inputs = new Map<string, MediaStreamTrack>();
  const events: string[] = [];
  const send = videoSwitcher(
    {
      async addVideoInputDevice(source, name) {
        assert.equal(source.getAudioTracks().length, 0);
        assert.ok(!inputs.has(name));
        const [video] = source.getVideoTracks();
        inputs.set(name, video);
        events.push("추가 " + video.getSettings().deviceId);
      },
      removeVideoInputDevice(name) {
        const video = inputs.get(name)!;
        assert.equal(video.readyState, "live");
        events.push("제거 " + video.getSettings().deviceId);
        video.stop();
        inputs.delete(name);
      },
    },
    () => true,
  );
  await send(camera);
  assert.equal(await switchLens(stream, rear, signal, send), true);
  assert.deepEqual(stream.getVideoTracks(), [back]);
  assert.equal(await switchLens(stream, front, signal, send), true);
  assert.deepEqual([...inputs.values()], [again]);
  assert.deepEqual(events, [
    "추가 first",
    "추가 second",
    "제거 first",
    "추가 first",
    "제거 second",
  ]);
  assert.equal(camera.readyState, "ended");
  assert.equal(back.readyState, "ended");
  assert.deepEqual(stream.getAudioTracks(), [mic]);
  assert.equal(mic.readyState, "live");
  assert.ok(calls.every((request) => request.audio === false));
  assert.deepEqual((calls[0].video as MediaTrackConstraints).facingMode, {
    exact: "environment",
  });
});

test("T-334-1 권한 거부나 잘못 열린 카메라, 송출 입력 실패는 기존 영상을 살린다", async () => {
  const wrong = track("first", "user");
  const bad = track("second", "environment");
  const { camera, stream, calls, signal } = studio(
    new DOMException("", "NotAllowedError"),
    wrong,
    bad,
  );
  const reject = async () => {
    throw new Error("송출 실패");
  };
  assert.equal(await switchLens(stream, rear, signal), false);
  assert.equal(calls.length, 1);
  assert.equal(await switchLens(stream, rear, signal), false);
  assert.equal(await switchLens(stream, rear, signal, reject), false);
  assert.deepEqual(stream.getVideoTracks(), [camera]);
  assert.equal(camera.readyState, "live");
  assert.equal(wrong.readyState, "ended");
  assert.equal(bad.readyState, "ended");
});

test("T-334-1 한 대만 열 수 있으면 영상을 놓고 재시도한 뒤 실패하면 같은 기기로 복구한다", async () => {
  const restored = track("first", "user");
  const { camera, stream, mic, signal, calls } = studio(
    new DOMException("", "NotReadableError"),
    new DOMException("", "AbortError"),
    restored,
  );
  const sent: MediaStreamTrack[] = [];
  assert.equal(
    await switchLens(stream, rear, signal, async (video) => {
      sent.push(video);
    }),
    false,
  );
  assert.deepEqual(calls[0], calls[1]);
  assert.deepEqual((calls[2].video as MediaTrackConstraints).deviceId, {
    exact: "first",
  });
  assert.equal(camera.readyState, "ended");
  assert.deepEqual(stream.getVideoTracks(), [restored]);
  assert.deepEqual(sent, [restored]);
  assert.equal(mic.readyState, "live");
});

test("T-334-1 먼저 놓고 다시 열면 전환되고 원래 기기도 못 열면 연결 실패를 알린다", async () => {
  const busy = new DOMException("", "NotReadableError");
  const second = track("second", "environment");
  const { stream, signal, calls } = studio(busy, second, busy, busy, busy);
  assert.equal(await switchLens(stream, rear, signal), true);
  assert.equal(calls.length, 2);
  assert.deepEqual(stream.getVideoTracks(), [second]);
  await assert.rejects(switchLens(stream, front, signal), {
    name: "NotReadableError",
  });
  assert.equal(calls.length, 5);
});

test("T-334-1 전환 중 송출이 끊기면 마이크와 새 영상을 재연결에 남긴다", async () => {
  for (const disconnectDuringAdd of [false, true]) {
    const back = track("second", "environment");
    const { stream, signal, mic } = studio(
      new DOMException("", "NotReadableError"),
      back,
    );
    let connected = disconnectDuringAdd;
    let attempts = 0;
    const send = videoSwitcher(
      {
        async addVideoInputDevice() {
          attempts++;
          connected = false;
          throw new Error("연결 끊김");
        },
        removeVideoInputDevice() {
          assert.fail("끊어진 송출기의 입력을 지우면 안 된다");
        },
      },
      () => connected,
    );
    assert.equal(await switchLens(stream, rear, signal, send), true);
    assert.equal(attempts, disconnectDuringAdd ? 1 : 0);
    assert.deepEqual(stream.getVideoTracks(), [back]);
    assert.deepEqual(stream.getAudioTracks(), [mic]);
    assert.equal(mic.readyState, "live");
    assert.equal(back.readyState, "live");
  }
});

test("T-334-1 화면을 떠난 뒤에 열린 카메라는 바로 끄고 내보내지 않는다", async () => {
  const late = track("second", "environment");
  const { stream, signal, controller } = studio(late);
  let sent = false;
  const switching = switchLens(stream, rear, signal, async () => {
    sent = true;
  });
  controller.abort();
  await assert.rejects(switching, { name: "AbortError" });
  assert.equal(late.readyState, "ended");
  assert.equal(sent, false);
});

test("T-334-1 응답이 늦으면 이전 카메라를 유지하고 늦게 열린 기기를 끈다", async (t) => {
  const expired = new AbortController();
  t.mock.method(AbortSignal, "timeout", () => expired.signal);
  const late = track("second", "environment");
  let release!: (video: MediaStreamTrack) => void;
  const pending = new Promise<MediaStreamTrack>((resolve) => {
    release = resolve;
  });
  const { stream, camera, signal } = studio(pending);
  const switching = switchLens(stream, rear, signal);
  expired.abort(new DOMException("", "TimeoutError"));
  assert.equal(await switching, false);
  release(late);
  await new Promise<void>((resolve) => setImmediate(resolve));
  assert.equal(late.readyState, "ended");
  assert.equal(camera.readyState, "live");
  assert.deepEqual(stream.getVideoTracks(), [camera]);
});

test("T-334-1 송출 입력을 바꾸는 중에 화면을 떠나면 새 카메라도 즉시 끈다", async () => {
  const back = track("second", "environment");
  const { stream, controller, signal } = studio(back);
  await assert.rejects(
    switchLens(stream, rear, signal, async () => {
      controller.abort();
      assert.equal(back.readyState, "ended");
    }),
    { name: "AbortError" },
  );
  assert.ok(!stream.getTracks().includes(back));
});

test("T-334-2 줌 간격과 양 끝을 지키며 조명을 바꿔도 배율이 유지된다", async () => {
  const settings = { zoom: 1, torch: false };
  const video = {
    getSettings: () => settings,
    getCapabilities: () => ({
      zoom: { min: 1, max: 4, step: 0.25 },
      torch: [false, true],
    }),
    async applyConstraints({ advanced }: MediaTrackConstraints) {
      Object.assign(settings, advanced?.[0]);
    },
  } as unknown as MediaStreamTrack;
  await adjustCamera(video, { zoom: 2.48 });
  await adjustCamera(video, { torch: true });
  assert.deepEqual(settings, { zoom: 2.5, torch: true });
  await adjustCamera(video, { zoom: 6 });
  assert.deepEqual(settings, { zoom: 4, torch: true });
  await adjustCamera(video, { zoom: -1 });
  await adjustCamera(video, { torch: false });
  assert.deepEqual(settings, { zoom: 1, torch: false });
});

test("T-334-2 한쪽 현재값이 없을 때 다른 설정을 바꾸며 추측한 값을 보내지 않는다", async () => {
  const video = track("second");
  const current = { deviceId: "second" };
  video.getCapabilities = () => ({
    width: {},
    zoom: { min: 1, max: 4, step: 0.1 },
    torch: true,
  });
  video.getSettings = () => current;
  video.applyConstraints = async (request) => {
    assert.deepEqual(request?.advanced, [{ zoom: 2 }]);
    Object.assign(current, request?.advanced?.[0]);
  };
  await adjustCamera(video, { zoom: 2 });
});

test("T-334-2 범위가 없거나 고정인 설정은 요청하지 않는다", async () => {
  const video = track("first");
  assert.deepEqual(cameraSettings(video), {
    zoom: undefined,
    torch: undefined,
  });
  video.getCapabilities = () => {
    throw new DOMException("", "InvalidStateError");
  };
  assert.deepEqual(cameraSettings(video), {
    zoom: undefined,
    torch: undefined,
  });
  video.getCapabilities = () => ({
    width: {},
    zoom: { min: 1, max: 1 },
    torch: [false],
  });
  await assert.rejects(adjustCamera(video, { zoom: 2 }), {
    name: "NotSupportedError",
  });
  await assert.rejects(adjustCamera(video, { torch: true }), {
    name: "NotSupportedError",
  });
});

test("T-334-2 설정을 무시하거나 거부하면 적용됐다고 표시하지 않는다", async () => {
  const video = track("second");
  video.getCapabilities = () => ({ width: {}, torch: true });
  video.getSettings = () => ({ deviceId: "second", torch: false });
  video.applyConstraints = async () => {};
  await assert.rejects(adjustCamera(video, { torch: true }), {
    name: "OverconstrainedError",
  });
  video.applyConstraints = async () => {
    throw new DOMException("", "NotAllowedError");
  };
  await assert.rejects(adjustCamera(video, { torch: true }), {
    name: "NotAllowedError",
  });
  assert.equal(cameraSettings(video).torch, false);
});
