import type { AmazonIVSBroadcastClient } from "amazon-ivs-web-broadcast";

/** 찍는 크기는 그대로 두고 IVS가 송출할 때 줄인다(기술 결정 #251). */
export const VIDEO = { width: { ideal: 1280 }, height: { ideal: 720 } };

type Facing = "user" | "environment";
export type Lens = { facingMode: Facing } | { deviceId: string };
export type SendVideo = (track: MediaStreamTrack) => Promise<void>;

/** IVS는 입력을 지우면 해당 트랙까지 끈다. 새 영상이 재생된 뒤에만 이전 입력을 지운다. */
export function videoSwitcher(
  client: Pick<
    AmazonIVSBroadcastClient,
    "addVideoInputDevice" | "removeVideoInputDevice"
  >,
  active: () => boolean,
): SendVideo {
  let current: string | undefined;
  return async (track) => {
    // 연결을 잃으면 로컬 전환만 마친다. 재연결할 때 같은 스트림에서 새 영상을 읽는다.
    if (!active()) return;
    const next = current === "camera" ? "otherCamera" : "camera";
    try {
      await client.addVideoInputDevice(new MediaStream([track]), next, {
        index: 0,
      });
    } catch (error) {
      if (!active()) return;
      throw error;
    }
    if (!active()) return;
    try {
      if (track.readyState !== "live")
        throw new DOMException("카메라가 꺼졌어요.", "AbortError");
      if (current) client.removeVideoInputDevice(current);
      current = next;
    } catch (error) {
      client.removeVideoInputDevice(next);
      throw error;
    }
  };
}

/** 방향을 알 수 없는 브라우저에서는 허용된 카메라를 순서대로 쓴다. */
export function nextLens(
  { facingMode, deviceId }: MediaTrackSettings,
  ids: string[],
): Lens | undefined {
  if (ids.length === 1) return;
  if (facingMode === "environment") return { facingMode: "user" };
  if (facingMode === "user") return { facingMode: "environment" };
  if (!deviceId || ids.length < 2 || !ids.includes(deviceId)) return;
  return { deviceId: ids[(ids.indexOf(deviceId) + 1) % ids.length] };
}

function openLens(lens: Lens) {
  const target =
    "deviceId" in lens
      ? { deviceId: { exact: lens.deviceId } }
      : { facingMode: { exact: lens.facingMode } };
  // 권한을 처음 요청할 때와 달리 전환은 답이 없으면 원래 카메라로 돌아간다.
  // getUserMedia는 취소할 수 없으므로 뒤늦게 열린 기기도 직접 끈다.
  const deadline = AbortSignal.timeout(10_000);
  const timeout = new Promise<never>((_, reject) => {
    deadline.onabort = () => reject(deadline.reason);
  });
  const opening = navigator.mediaDevices
    .getUserMedia({ video: { ...VIDEO, ...target }, audio: false })
    .then((opened) => {
      const track = opened.getVideoTracks()[0];
      if (!track || deadline.aborted) {
        opened.getTracks().forEach((t) => t.stop());
        throw new DOMException("카메라를 찾지 못했어요.", "NotFoundError");
      }
      return track;
    });
  return Promise.race([opening, timeout]).finally(() => {
    deadline.onabort = null;
  });
}

/**
 * 소리와 송출 연결이 같은 스트림을 계속 쓰므로 영상만 갈아 끼운다.
 * 두 카메라를 함께 켜지 못하는 휴대폰에서만 먼저 놓고 한 번 더 시도한다.
 */
export async function switchLens(
  stream: MediaStream,
  target: Lens,
  signal: AbortSignal,
  send?: SendVideo,
) {
  const old = stream.getVideoTracks()[0];
  const { deviceId, facingMode } = old.getSettings();
  const before: Lens | undefined = deviceId
    ? { deviceId }
    : facingMode === "user" || facingMode === "environment"
      ? { facingMode }
      : undefined;

  const install = async (track: MediaStreamTrack, lens: Lens) => {
    const stop = () => track.stop();
    signal.addEventListener("abort", stop);
    try {
      signal.throwIfAborted();
      const actual = track.getSettings();
      if (
        track.readyState !== "live" ||
        ("facingMode" in lens &&
          actual.facingMode &&
          actual.facingMode !== lens.facingMode) ||
        ("deviceId" in lens &&
          actual.deviceId &&
          actual.deviceId !== lens.deviceId) ||
        (lens === target && deviceId && deviceId === actual.deviceId)
      ) {
        throw new DOMException("요청한 카메라가 아니에요.", "NotFoundError");
      }
      await send?.(track);
      signal.throwIfAborted();
      if (track.readyState !== "live")
        throw new DOMException("카메라가 꺼졌어요.", "AbortError");
      stream.removeTrack(old);
      stream.addTrack(track);
      old.stop();
    } catch (error) {
      stop();
      throw error;
    } finally {
      signal.removeEventListener("abort", stop);
    }
  };

  try {
    let next: MediaStreamTrack;
    try {
      next = await openLens(target);
    } catch (error) {
      signal.throwIfAborted();
      const { name } = error as Error;
      if (!before || (name !== "NotReadableError" && name !== "AbortError"))
        throw error;
      old.stop();
      next = await openLens(target);
    }
    await install(next, target);
    return true;
  } catch (error) {
    signal.throwIfAborted();
    // 일부 휴대폰은 다른 카메라를 열기만 해도 원래 영상을 정지시킨다.
    if (old.readyState !== "live" || old.muted) {
      if (!before) throw error;
      old.stop();
      await install(await openLens(before), before);
    }
    return false;
  }
}

type Zoom = { min: number; max: number; step: number };
type Controls = { zoom?: number; torch?: boolean };
type Capabilities = { zoom?: Zoom; torch?: boolean | boolean[] };

/** 줌과 조명은 브라우저 전체가 아니라 지금 열린 카메라에서 지원해야 한다. */
export function cameraSettings(
  track: MediaStreamTrack,
  current = track.getSettings() as Controls,
) {
  let capabilities: Capabilities;
  try {
    capabilities = (track.getCapabilities?.() ?? {}) as Capabilities;
  } catch {
    // 지원 범위를 읽지 못해도 미리 보기와 카메라 전환은 계속 쓸 수 있다.
    return { torch: undefined, zoom: undefined };
  }
  const { zoom, torch } = capabilities;
  const canLight = Array.isArray(torch)
    ? torch.includes(true) && torch.includes(false)
    : torch === true;
  return {
    torch: canLight ? (current.torch ?? false) : undefined,
    zoom:
      zoom &&
      Number.isFinite(zoom.min) &&
      Number.isFinite(zoom.max) &&
      zoom.min < zoom.max
        ? {
            min: zoom.min,
            max: zoom.max,
            step: Number.isFinite(zoom.step) && zoom.step > 0 ? zoom.step : 0.1,
            value:
              current.zoom !== undefined && Number.isFinite(current.zoom)
                ? current.zoom
                : zoom.min,
          }
        : undefined,
  };
}

export async function adjustCamera(
  track: MediaStreamTrack,
  change: { zoom: number } | { torch: boolean },
) {
  const current = track.getSettings() as Controls;
  const { zoom, torch } = cameraSettings(track, current);
  const desired: Controls = {};
  if ("zoom" in change && zoom) {
    const { min, max, step } = zoom;
    const steps = Math.round((change.zoom - min) / step);
    desired.zoom = Math.max(
      min,
      Math.min(max, Number((min + step * steps).toFixed(6))),
    );
    if (torch !== undefined && current.torch !== undefined)
      desired.torch = torch;
  } else if ("torch" in change && torch !== undefined) {
    desired.torch = change.torch;
    if (zoom && current.zoom !== undefined) desired.zoom = zoom.value;
  } else {
    throw new DOMException(
      "지원하지 않는 카메라 설정이에요.",
      "NotSupportedError",
    );
  }
  // 일부 브라우저에서는 해상도와 조명을 한 요청에 섞을 수 없다. 바꾸지 않는 쪽의 설정도 함께 유지한다.
  await track.applyConstraints({
    advanced: [desired as MediaTrackConstraintSet],
  });
  // advanced에 든 값을 무시하고도 성공할 수 있다.
  const actual = track.getSettings() as Controls;
  if (
    (desired.torch !== undefined && actual.torch !== desired.torch) ||
    (desired.zoom !== undefined &&
      (actual.zoom === undefined ||
        Math.abs(actual.zoom - desired.zoom) > 0.0001))
  )
    throw new DOMException("설정이 적용되지 않았어요.", "OverconstrainedError");
}
