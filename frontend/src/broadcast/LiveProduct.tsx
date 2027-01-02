import {
  useCallback,
  useLayoutEffect,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { InteractiveModel } from "../products/InteractiveModel";
import { initialView, zoomView, type ModelView } from "../products/modelView";
import { directions } from "../studio/presenterScript";
import { CloseIcon, ExpandIcon, GestureIcon, RefreshIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import type { StageProduct } from "./localPresentation";
import "./liveProduct.css";

/** 시청자가 고른 시점은 이 창에만 둔다. 큰 화면에서도 같은 대사와 시점을 쓴다. */
export function LiveProduct({ product }: { product: StageProduct }) {
  const subscribe = useCallback(
    (notify: () => void) => {
      const unsubscribe = product.subscribe(notify);
      // 새로고침하거나 창을 닫아도 진행 창에는 이전 시청 창의 구독을 남기지 않는다.
      const leave = (event: PageTransitionEvent) => {
        if (!event.persisted) unsubscribe();
      };
      window.addEventListener("pagehide", leave);
      return () => {
        window.removeEventListener("pagehide", leave);
        unsubscribe();
      };
    },
    [product],
  );
  const line = useSyncExternalStore(subscribe, product.current);
  const [manual, setManual] = useState<ModelView>();
  const [large, setLarge] = useState(false);
  const [failed, setFailed] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const follow = () => setManual(undefined);

  useLayoutEffect(() => {
    const box = dialog.current;
    if (!large || !box) return;
    box.showModal();
    return () => box.close();
  }, [large]);

  if (!line) return null;
  if (failed)
    return (
      <span
        role="status"
        className="mx-auto text-caption-12 break-keep text-white"
      >
        3D를 열지 못해 방송 영상으로 보여 드려요.
      </span>
    );
  const view = manual ?? initialView(directions.indexOf(line.direction) * 90);
  const model = {
    mesh: product.mesh,
    view,
    onChange: setManual,
    onError() {
      setLarge(false);
      setFailed(true);
    },
  };
  const zoom = (target: number) => setManual(zoomView(view, target));
  const percent = Math.round(view.zoom * 100);

  return (
    <>
      <div className="pointer-events-none absolute inset-x-0 top-0 bottom-13 [container-type:size]">
        <div className="live-model-frame">
          <div className="live-model-slot">
            <p className="live-model-state font-bold text-brand-600">
              {manual ? `직접 보기 · ${percent}%` : `3D · ${line.direction}`}
            </p>
            <p
              className="live-model-title truncate font-extrabold text-gray-900"
              title={product.name}
            >
              {product.name}
            </p>
            {!large && (
              <InteractiveModel
                {...model}
                label="방송 상품 3D"
                className="pointer-events-auto block size-full min-h-0 rounded-lg"
              />
            )}
          </div>
        </div>
      </div>
      <div className="ml-auto flex min-w-0 items-center gap-1 @lg:gap-2">
        {manual ? (
          <button
            className={`flex min-h-11 items-center gap-1 rounded-lg px-2 text-body-14 font-bold whitespace-nowrap text-white hover:bg-white/10 ${FOCUS} focus-visible:outline-white!`}
            onClick={follow}
          >
            <RefreshIcon className="hidden size-5 @md:inline" />
            AI 설명으로
          </button>
        ) : (
          <span className="hidden items-center gap-1 px-1 text-caption-12 font-semibold whitespace-nowrap text-white @min-[23rem]:flex @lg:px-2 @lg:text-body-14">
            <GestureIcon className="size-5" />
            <span className="hidden @lg:inline">드래그해 돌려 보세요</span>
            <span className="@lg:hidden">끌어 돌리기</span>
          </span>
        )}
        <Button
          tone="overlay"
          aria-label="상품만 크게 보기"
          className="min-w-11 gap-1 px-2! whitespace-nowrap @lg:px-3!"
          onClick={() => setLarge(true)}
        >
          <ExpandIcon className="size-5" />
          <span className={manual ? "hidden @md:inline" : ""}>
            <span className="hidden @lg:inline">상품만 </span>크게 보기
          </span>
        </Button>
      </div>
      {large && (
        <dialog
          ref={dialog}
          className="live-product-dialog bg-gray-50 text-gray-900 backdrop:bg-gray-900"
          aria-label="상품만 크게 보기"
          onClose={({ currentTarget }) => {
            if (!currentTarget.open) setLarge(false);
          }}
        >
          <div className="flex h-full flex-col">
            <header className="flex shrink-0 items-center gap-3 px-4 py-2 sm:px-8 sm:py-4">
              <h2 className="min-w-0 flex-1 truncate text-heading-20 font-extrabold sm:text-heading-24">
                {product.name}
              </h2>
              <button
                type="button"
                aria-label="큰 화면 닫기"
                onClick={() => setLarge(false)}
                className={`grid size-11 shrink-0 place-items-center rounded-full hover:bg-gray-100 ${FOCUS}`}
              >
                <CloseIcon />
              </button>
            </header>
            <InteractiveModel
              {...model}
              label="확대된 상품 3D"
              className="mx-auto block min-h-0 w-full flex-1 focus-visible:-outline-offset-2!"
            />
            <div className="flex shrink-0 flex-wrap items-center justify-center gap-2 px-2 py-2 sm:gap-4 sm:py-4">
              <div className="flex items-center gap-1 rounded-full border border-gray-200 bg-white">
                <ZoomButton
                  label="상품 축소"
                  disabled={view.zoom <= 1}
                  onClick={() => zoom(view.zoom - 0.25)}
                />
                <span
                  aria-live="polite"
                  className="w-14 text-center text-body-15 font-bold tabular-nums"
                >
                  {percent}%
                </span>
                <ZoomButton
                  label="상품 확대"
                  disabled={view.zoom >= 3}
                  onClick={() => zoom(view.zoom + 0.25)}
                  plus
                />
              </div>
              <Button tone="plain" className="px-3!" onClick={() => zoom(1)}>
                원래 크기
              </Button>
              <Button
                tone="plain"
                className="w-25 px-2!"
                onClick={follow}
                disabled={!manual}
              >
                {manual ? "AI 설명으로" : "AI 설명 중"}
              </Button>
            </div>
            <p className="mb-4 hidden px-4 text-center text-body-14 text-gray-500 sm:block [@media(height<32rem)]:hidden">
              드래그로 회전 · 휠이나 두 손가락으로 확대 · 확대 후 Shift를 누르고
              끌어서 이동
            </p>
            <div className="flex shrink-0 items-center justify-center gap-3 bg-brand-900 px-4 pt-3 pb-[max(.75rem,env(safe-area-inset-bottom))] text-white sm:py-5">
              <span className="shrink-0 text-caption-13 font-bold text-brand-100">
                AI 쇼호스트
              </span>
              <p className="max-w-3xl text-body-14 font-semibold break-keep wrap-anywhere sm:text-title-16">
                {line.text}
              </p>
            </div>
          </div>
        </dialog>
      )}
    </>
  );
}

function ZoomButton({
  label,
  disabled,
  onClick,
  plus,
}: {
  label: string;
  disabled: boolean;
  onClick: () => void;
  plus?: boolean;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
      className={`grid size-11 place-items-center rounded-full text-brand-600 hover:not-disabled:bg-brand-50 disabled:text-gray-400 ${FOCUS}`}
    >
      <svg
        aria-hidden="true"
        className="size-5"
        fill="none"
        viewBox="0 0 24 24"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
      >
        <path d="M4 12h16" />
        {plus && <path d="M12 4v16" />}
      </svg>
    </button>
  );
}
