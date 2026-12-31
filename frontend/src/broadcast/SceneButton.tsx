import { useState } from "react";
import type { ApiError } from "../api/client";
import { PlayIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import { OnAirBars } from "./OnAirBars";

type Props = {
  product: { id: number; name: string };
  label?: string;
  topic?: string;
  showTopic?: boolean;
  introduced: boolean;
  /** 지금 이 상품의 장면을 보고 있는가. */
  watching: boolean;
  onOpen: (productId: number) => Promise<void>;
};

/** 상품의 지난 설명 장면을 여는 버튼. 볼 수 없으면 영상을 열지 않고 까닭을 알린다. */
export function SceneButton({
  product,
  introduced,
  watching,
  onOpen,
  label,
  topic,
  showTopic,
}: Props) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  if (!introduced) {
    return <p className="mt-2 text-body-14 text-gray-500">아직 소개 전</p>;
  }
  const open = () => {
    setBusy(true);
    setError(undefined);
    onOpen(product.id)
      .catch(({ code, message }: ApiError) =>
        setError(
          code === "SCENE_NOT_READY" ? "잠시 뒤에 볼 수 있어요" : message,
        ),
      )
      .finally(() => setBusy(false));
  };
  return (
    <div className={label ? (showTopic ? "w-full" : "max-w-full") : "mt-2"}>
      <Button
        tone="plain"
        className={
          label
            ? `group/time rounded-xl! border-0! bg-transparent! px-1! text-body-14! tabular-nums ${showTopic ? "w-full justify-between! gap-2 pl-0!" : ""} ${watching ? "disabled:text-brand-600!" : ""}`
            : "gap-2 px-3! tabular-nums"
        }
        aria-busy={busy}
        aria-current={watching ? "time" : undefined}
        aria-label={
          label
            ? [product.name, topic, label, watching ? "재생 중" : "재생"].join(
                " ",
              )
            : `${product.name} 설명 장면 보기`
        }
        disabled={busy || watching}
        onClick={open}
      >
        {label ? (
          <>
            {showTopic && (
              <span className="min-w-0 text-left font-semibold wrap-anywhere group-hover/time:text-brand-600">
                {topic}
              </span>
            )}
            <span
              className={`inline-flex min-h-8 min-w-18 shrink-0 whitespace-nowrap items-center justify-center gap-1.5 rounded-lg px-2 motion-safe:transition-colors ${watching ? "bg-brand-600 text-white" : "bg-gray-100 group-hover/time:bg-brand-100 group-hover/time:text-gray-900"}`}
            >
              {busy ? (
                "여는 중"
              ) : (
                <>
                  {watching ? <OnAirBars /> : <PlayIcon className="size-4" />}
                  {label}
                </>
              )}
            </span>
          </>
        ) : (
          <>
            {!busy && !watching && <PlayIcon className="size-4" />}
            {busy
              ? "장면을 여는 중"
              : watching
                ? "설명 장면 보는 중"
                : "설명 장면 보기"}
          </>
        )}
      </Button>
      {error && (
        <p role="alert" className="mt-1 text-body-14 text-gray-500">
          {error}
        </p>
      )}
    </div>
  );
}
