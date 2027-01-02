import {
  type ComponentPropsWithoutRef,
  type RefObject,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import { useQuery } from "@tanstack/react-query";
import { productModelQuery } from "../api/queries";
import { directionFor, type OnModelReaction } from "../products/modelReaction";
import { InteractiveModel } from "../products/InteractiveModel";
import {
  initialView,
  detailView,
  wholeView,
  type ModelView,
} from "../products/modelView";
import {
  CloseIcon,
  CollapseIcon,
  GestureIcon,
  RefreshIcon,
  MinusIcon,
  PlusIcon,
} from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";

import type { ExpandProduct } from "./useFullscreen";
import { directions } from "../studio/presenterScript";
import { useStageMotion } from "./useStageMotion";
import { StageCaption } from "./StageCaption";
import { stageYaw } from "./stageDirection";
import "./liveProduct.css";

type Props = { url: string; name: string; onReaction?: OnModelReaction };

// 빠르게 끌고 놓은 직후에는 휴대폰이 다음 탭의 click을 생략하기도 한다.
// 버튼 안에서 손을 뗄 때 한 번 실행하고, 뒤따라오는 같은 탭의 click만 무시한다.
function StageButton({
  onPress,
  ...props
}: Omit<ComponentPropsWithoutRef<"button">, "onClick"> & {
  onPress: () => void;
}) {
  const handled = useRef(false);
  return (
    <button
      {...props}
      type="button"
      onPointerDown={() => {
        handled.current = false;
      }}
      onPointerUp={(e) => {
        if (
          e.pointerType !== "touch" ||
          !e.isPrimary ||
          e.currentTarget.disabled ||
          !e.currentTarget.contains(
            document.elementFromPoint(e.clientX, e.clientY),
          )
        )
          return;
        handled.current = true;
        onPress();
      }}
      onClick={(e) => {
        if (!handled.current || !e.detail) onPress();
        handled.current = false;
      }}
    />
  );
}

const hintKey = "salgu.stage.gestures.v1";
function showHint() {
  try {
    return !sessionStorage.getItem(hintKey);
  } catch {
    return true;
  }
}

/** 입장할 때 첫 프레임까지 그려 두고, 시청자가 만지기 전에는 방송 영상만 보여 준다. */
export function StageModel({
  url,
  name,
  video,
  onReaction,
  expandProduct,
}: Props & {
  video: RefObject<HTMLVideoElement | null>;
  expandProduct?: ExpandProduct;
}) {
  const [unknown, setUnknown] = useState(false);
  const [active, setActive] = useState(false);
  const [ready, setReady] = useState(false);
  const [failed, setFailed] = useState(false);
  const [view, setView] = useState(() => initialView(0));
  const [attempt, setAttempt] = useState(0);
  const model = useQuery(productModelQuery(url));
  const error = unknown || failed || (model.isError && !model.data);
  const visible = active && ready && !error;
  const enlarged = visible && view.zoom > 1;
  const touching = useRef(false);
  const [hint, setHint] = useState(showHint);
  const motion = useStageMotion(
    view,
    enlarged,
    change,
    ready ? onReaction : undefined,
  );
  const [autoFull, setAutoFull] = useState(false);

  // 시작할 때의 화면을 기억해 기기를 돌려도 직접 켜 둔 전체 화면은 닫지 않는다.
  function change(next: ModelView) {
    if (view.zoom === 1 && next.zoom > 1)
      setAutoFull(
        touching.current &&
          !!expandProduct &&
          matchMedia(
            "(max-width: 40rem), (max-height: 40rem) and (max-width: 64rem)",
          ).matches,
      );
    setView(next);
  }

  useLayoutEffect(() => {
    if (!enlarged || !autoFull) return;
    return expandProduct?.(
      () => setView((v) => ({ ...initialView(v.yaw), pitch: v.pitch })),
      touching.current,
    );
  }, [enlarged, autoFull, expandProduct]);

  function engage(): ModelView | undefined {
    const yaw = stageYaw(video.current);
    setUnknown(yaw === undefined);
    if (yaw === undefined) return;
    if (failed) {
      setAttempt((value) => value + 1);
      setFailed(false);
      setReady(false);
    } else if (model.isError && !model.data) {
      void model.refetch();
    }
    if (hint) {
      setHint(false);
      try {
        sessionStorage.setItem(hintKey, "1");
      } catch {
        console.info("이번 시청 화면에서만 3D 조작 안내를 숨깁니다.");
      }
    }
    const start = initialView(yaw);
    setActive(true);
    setView(start);
    return start;
  }
  function follow() {
    setActive(false);
    setView(initialView(view.yaw));
  }

  return (
    <div
      className="live-model-frame stage-product pointer-events-none"
      role="group"
      aria-label={name + " 3D"}
      data-manual={visible || undefined}
      data-active={(active && !error) || undefined}
      onPointerDownCapture={motion.stop}
      onKeyDownCapture={motion.stop}
      onWheelCapture={motion.stop}
      data-zoomed={enlarged || undefined}
      data-detail={view.detail !== undefined || undefined}
    >
      <div
        className="stage-item"
        {...motion.gestures}
        onTouchStart={(e) => {
          touching.current = e.targetTouches.length > 0;
        }}
        onTouchEnd={(e) => {
          touching.current = e.targetTouches.length > 0;
        }}
        onTouchCancel={() => {
          touching.current = false;
        }}
      >
        <InteractiveModel
          key={attempt}
          label={name + " 3D 돌려 보기"}
          className="pointer-events-auto block size-full focus-visible:-outline-offset-2!"
          mesh={model.data}
          view={view}
          stage
          onEngage={active && !error ? undefined : engage}
          onChange={motion.change}
          onReaction={onReaction}
          onReady={() => setReady(true)}
          onError={() => setFailed(true)}
        />
      </div>
      {enlarged && (
        <>
          <StageCaption video={video} />
          <div className="stage-detail-tools pointer-events-auto">
            <StageButton
              className={`stage-detail-toggle ${FOCUS}`}
              onPress={() => {
                if (view.detail === undefined) onReaction?.("MODEL_ZOOM");
                setView(
                  view.detail === undefined
                    ? detailView(view, 1.75)
                    : wholeView(view),
                );
              }}
            >
              {view.detail === undefined ? (
                <>
                  <svg
                    viewBox="0 0 24 24"
                    className="size-4"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="2"
                    strokeLinecap="round"
                    aria-hidden="true"
                  >
                    <circle cx="10" cy="10" r="7" />
                    <path d="M10 7v6M7 10h6M15 15l6 6" />
                  </svg>
                  부분 확대
                </>
              ) : (
                <>
                  <CollapseIcon className="size-4" />
                  전체 보기
                </>
              )}
            </StageButton>
            {view.detail !== undefined && (
              <div className="stage-detail-scale">
                <StageButton
                  aria-label="부분 축소"
                  className={FOCUS}
                  disabled={view.detail <= 1}
                  onPress={() =>
                    setView(detailView(view, (view.detail ?? 1) - 0.25))
                  }
                >
                  <MinusIcon className="size-4" />
                </StageButton>
                <span>{Number(view.detail.toFixed(2))}×</span>
                <StageButton
                  aria-label="부분 더 확대"
                  className={FOCUS}
                  disabled={view.detail >= 3}
                  onPress={() => {
                    onReaction?.("MODEL_ZOOM");
                    setView(detailView(view, (view.detail ?? 1) + 0.25));
                  }}
                >
                  <PlusIcon className="size-4" />
                </StageButton>
              </div>
            )}
          </div>
        </>
      )}
      <StageButton
        className={`stage-action pointer-events-auto flex min-h-11 items-center justify-center gap-1 font-bold whitespace-nowrap text-brand-600 ${FOCUS}`}
        aria-label={!error && !active ? "끌어 돌리기" : undefined}
        onPress={error || !active ? engage : follow}
      >
        {(!active || error) && <GestureIcon className="size-[1.25em]" />}
        {error ? "3D 다시 시도" : active ? "AI 설명으로" : "끌어 돌리기"}
        {hint && !active && !error && (
          <span className="stage-hint">두 번 눌러 확대</span>
        )}
      </StageButton>
      {visible && (
        <button
          type="button"
          className={`stage-reset pointer-events-auto grid size-11 place-items-center text-brand-600 ${FOCUS}`}
          aria-label="정면으로 돌아가기"
          title="정면으로 돌아가기"
          onClick={() => motion.change(initialView(0))}
        >
          <RefreshIcon className="size-5" />
        </button>
      )}
      {enlarged && (
        <button
          type="button"
          className={`stage-collapse pointer-events-auto grid size-11 place-items-center text-brand-600 ${FOCUS}`}
          aria-label="원래 크기로"
          title="원래 크기로"
          onClick={() =>
            motion.change({ ...initialView(view.yaw), pitch: view.pitch })
          }
        >
          <CollapseIcon className="size-5" />
        </button>
      )}
      {visible && (
        <div
          className="stage-angles pointer-events-auto"
          role="group"
          aria-label="상품 보는 방향"
        >
          {directions.map((label, index) => {
            const yaw = index * 90;
            const select = () =>
              setView((current) =>
                current.yaw === yaw &&
                current.pitch === 0 &&
                !current.x &&
                !current.y
                  ? current
                  : {
                      ...initialView(yaw),
                      zoom: current.zoom,
                      detail: current.detail,
                    },
              );
            return (
              <StageButton
                key={label}
                className={FOCUS}
                aria-pressed={view.yaw === yaw && view.pitch === 0}
                onPress={() => {
                  if (view.yaw !== yaw) onReaction?.(directionFor(yaw));
                  select();
                }}
              >
                {label}
              </StageButton>
            );
          })}
        </div>
      )}
      <span
        role="status"
        className="stage-status absolute text-caption-12 font-bold text-gray-900"
      >
        {unknown
          ? "방향을 못 읽었어요"
          : active &&
            (error ? "방송으로 보고 있어요" : !ready ? "3D 준비 중" : "")}
      </span>
    </div>
  );
}

export function BroadcastModel({
  url,
  name,
  photo,
  onReaction,
}: Props & { photo: string }) {
  const [open, setOpen] = useState(false);
  const [view, setView] = useState(() => initialView(0));
  const [ready, setReady] = useState(false);
  const [failed, setFailed] = useState(false);
  const model = useQuery(productModelQuery(open ? url : undefined));
  const error = failed || (model.isError && !model.data);
  if (!open)
    return (
      <Button
        tone="overlay"
        className="absolute right-2 top-2 whitespace-nowrap px-3! ring-1 ring-gray-900/10 lg:right-4 lg:top-4"
        onClick={() => {
          setReady(false);
          setFailed(false);
          setView(initialView(0));
          setOpen(true);
        }}
      >
        3D로 보기
      </Button>
    );
  const control = `absolute top-1 grid size-11 place-items-center rounded-full bg-white/95 text-gray-900 hover:bg-brand-50 ${FOCUS}`;
  return (
    <div
      className="cover-photo absolute inset-y-0 right-0 overflow-hidden bg-gray-50"
      role="group"
      aria-label={name + " 3D"}
    >
      {!error && model.data && (
        <InteractiveModel
          mesh={model.data}
          onError={() => setFailed(true)}
          onReady={() => setReady(true)}
          view={view}
          onChange={setView}
          onReaction={onReaction}
          label={name + " 3D 돌려 보기"}
          focus
          className="block size-full focus-visible:-outline-offset-2!"
        />
      )}
      {(error || !ready) && (
        <div
          role="status"
          className="absolute inset-0 flex flex-col items-center justify-center gap-1 px-2 pt-11 pb-2 text-center text-caption-13 break-keep text-gray-900"
        >
          {error && (
            <img
              src={photo}
              alt={name}
              className="min-h-0 flex-1 object-contain"
            />
          )}
          {error ? "3D를 열지 못해 사진을 보여 드려요." : "3D 불러오는 중"}
        </div>
      )}
      {ready && !error && (
        <>
          <button
            type="button"
            className={control + " left-1"}
            aria-label="정면으로 돌아가기"
            onClick={() => setView(initialView(0))}
          >
            <RefreshIcon className="size-5" />
          </button>
          <p className="pointer-events-none absolute inset-x-0 bottom-1 mx-auto w-fit rounded-full bg-white/95 px-2 py-1 text-caption-12 font-bold text-brand-600">
            {view.zoom > 1
              ? Math.round(view.zoom * 100) + "%"
              : "끌어서 돌려 보기"}
          </p>
        </>
      )}
      <button
        type="button"
        className={control + " right-1"}
        aria-label="3D 닫기"
        onClick={() => setOpen(false)}
      >
        <CloseIcon className="size-5" />
      </button>
    </div>
  );
}
