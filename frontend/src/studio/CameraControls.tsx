import { useLayoutEffect, useRef, useState } from "react";
import { CameraRotateIcon, LightOffIcon, LightOnIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import {
  adjustCamera,
  cameraSettings,
  nextLens,
  type SendVideo,
} from "./cameraInput";
import type { Camera } from "./useCamera";

type Props = {
  camera: Extract<Camera, { state: "on" }>;
  devices: MediaDeviceInfo[];
  disabled: boolean;
  send?: SendVideo;
};

/** 채팅과 상품 사이에 고정해 한 손으로 조작한다. 영상에는 들어가지 않는다. */
export function CameraControls({ camera, devices, disabled, send }: Props) {
  const { video, changing } = camera;
  const current = video.getSettings();
  const ids = devices
    .filter((device) => device.kind === "videoinput")
    .map((device) => device.deviceId)
    .filter(Boolean);
  const target = nextLens(current, ids);
  const facing =
    current.facingMode === "environment"
      ? "후면"
      : current.facingMode === "user"
        ? "전면"
        : undefined;
  const number = ids.indexOf(current.deviceId ?? "") + 1;
  const [{ zoom, torch }, setSettings] = useState(() => cameraSettings(video));
  const [draft, setDraft] = useState<number>();
  const [applying, setApplying] = useState<"zoom" | "torch">();
  const queued = useRef<number | undefined>(undefined);
  const locked = disabled || !!changing;

  useLayoutEffect(() => {
    // 카메라가 실제로 영상을 내기 시작한 뒤에만 지원 범위를 알려 주는 브라우저가 있다.
    const read = () => setSettings(cameraSettings(video));
    read();
    video.addEventListener("unmute", read);
    document.addEventListener("visibilitychange", read);
    return () => {
      video.removeEventListener("unmute", read);
      document.removeEventListener("visibilitychange", read);
    };
  }, [video, devices, disabled]);

  const adjust = async (change: { zoom: number } | { torch: boolean }) => {
    if ("zoom" in change) {
      setDraft(change.zoom);
      // 손가락이 지나간 모든 배율을 순서대로 적용하면 손을 뗀 뒤에도 계속 확대된다.
      if (applying === "zoom") {
        queued.current = change.zoom;
        return;
      }
    }
    if (camera.message) camera.notify();
    setApplying("zoom" in change ? "zoom" : "torch");
    try {
      await adjustCamera(video, change);
      while (queued.current !== undefined && video.readyState === "live") {
        const value = queued.current;
        queued.current = undefined;
        await adjustCamera(video, { zoom: value });
      }
    } catch {
      camera.notify(
        "zoom" in change
          ? "줌을 바꾸지 못했어요. 다시 조절해 주세요."
          : "조명을 바꾸지 못했어요. 다시 눌러 주세요.",
      );
    } finally {
      queued.current = undefined;
      setDraft(undefined);
      setSettings(cameraSettings(video));
      setApplying(undefined);
    }
  };

  const value = draft ?? zoom?.value;
  const factor = value?.toFixed(2).replace(/0$/, "");
  const hasControls = !!(zoom || target || torch !== undefined);
  const progress = zoom
    ? ((value ?? zoom.min) - zoom.min) / (zoom.max - zoom.min)
    : 0;
  const lens = facing ?? (number && target ? `카메라 ${number}` : "카메라");
  const destination =
    target && "facingMode" in target
      ? target.facingMode === "user"
        ? "전면"
        : "후면"
      : undefined;
  const lightAction = torch ? "조명 끄기" : "조명 켜기";
  const switchAction = destination
    ? `카메라를 ${destination}으로 전환`
    : "다른 카메라로 전환";

  return (
    <div
      role="group"
      aria-label="카메라 설정"
      aria-busy={!!changing || !!applying}
      className={`@container flex min-w-0 flex-1 items-center gap-2 rounded-xl py-1.5 pr-1.5 text-body-14 ${hasControls ? "bg-gray-100 pl-3" : "bg-gray-50 pl-3 text-gray-500"}`}
    >
      <div className="flex min-w-0 flex-1 items-center gap-2">
        <div className="shrink-0">
          <b
            role="status"
            className={zoom ? "block text-caption-12 text-gray-500" : ""}
          >
            {changing === "camera"
              ? "연결 중"
              : facing && !zoom
                ? `${lens} 카메라`
                : lens}
          </b>
          {zoom && (
            <span className="block min-w-11 text-title-16 font-extrabold text-brand-600 tabular-nums">
              {factor}×
            </span>
          )}
        </div>
        {zoom ? (
          <div className="relative flex min-w-11 flex-1 items-center">
            <div
              aria-hidden
              className="pointer-events-none absolute inset-x-2.5 h-1 rounded-full bg-gray-400 forced-colors:hidden"
            >
              <div
                className="h-full origin-left rounded-full bg-brand-600"
                style={{ transform: `scaleX(${progress})` }}
              />
            </div>
            <input
              type="range"
              aria-label="카메라 줌"
              aria-valuetext={`${factor}배`}
              min={zoom.min}
              max={zoom.max}
              step={zoom.step}
              value={value}
              disabled={locked || applying === "torch"}
              onChange={(event) =>
                void adjust({ zoom: event.target.valueAsNumber })
              }
              className={`camera-zoom relative h-11 w-full cursor-pointer appearance-none rounded-lg forced-colors:appearance-auto bg-transparent disabled:cursor-default disabled:opacity-60 ${FOCUS}`}
            />
          </div>
        ) : (
          <span className="text-caption-13 break-keep text-gray-500">
            {hasControls
              ? torch === undefined
                ? "줌·조명 미지원"
                : "줌 미지원"
              : "전환·줌·조명 미지원"}
          </span>
        )}
      </div>
      {torch !== undefined && (
        <Button
          tone="plain"
          aria-label="카메라 조명"
          aria-pressed={torch}
          title={lightAction}
          disabled={locked || applying === "zoom"}
          aria-disabled={applying === "torch" || undefined}
          onClick={() => {
            if (!applying) void adjust({ torch: !torch });
          }}
          className="size-11 shrink-0 gap-1 rounded-lg! px-0! aria-pressed:border-brand-600 aria-pressed:bg-brand-50 aria-pressed:text-brand-600 @min-[23rem]:w-21"
        >
          {torch ? (
            <LightOnIcon className="size-5" />
          ) : (
            <LightOffIcon className="size-5" />
          )}
          <span className="hidden text-body-14 @min-[23rem]:inline">
            {torch ? "조명 켬" : "조명 끔"}
          </span>
        </Button>
      )}
      {target && (
        <Button
          tone="plain"
          aria-label={changing === "camera" ? "카메라 전환 중" : switchAction}
          disabled={locked || !!applying}
          onClick={() => camera.flip(target, send)}
          className="h-11 w-24 shrink-0 gap-1 rounded-lg! px-0!"
        >
          <CameraRotateIcon
            className={`size-5 ${changing === "camera" ? "motion-safe:animate-spin" : ""}`}
          />
          <span className="text-body-14">
            {changing === "camera"
              ? "전환 중"
              : destination
                ? `${destination}으로`
                : "전환"}
          </span>
        </Button>
      )}
    </div>
  );
}
