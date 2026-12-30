import { useState } from "react";
import type { ApiError } from "../api/client";
import { PlayIcon } from "../ui/icons";
import { Button } from "../ui/parts";

type Props = {
  product: { id: number; name: string };
  label?: string;
  topic?: string;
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
    <div className={label ? "max-w-full" : "mt-2"}>
      <Button
        tone="plain"
        className={
          label
            ? `min-w-20 gap-1.5 rounded-lg! px-2! text-body-14! tabular-nums ${watching ? "disabled:bg-brand-50! disabled:text-brand-600!" : "border-gray-200! hover:bg-brand-50! hover:text-brand-600!"}`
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
        {!busy && !watching && <PlayIcon className="size-4" />}
        {watching && label && (
          <span className="size-2 rounded-full bg-brand-600" />
        )}
        {busy
          ? label
            ? "여는 중"
            : "장면을 여는 중"
          : (label ?? (watching ? "설명 장면 보는 중" : "설명 장면 보기"))}
      </Button>
      {error && (
        <p role="alert" className="mt-1 text-body-14 text-gray-500">
          {error}
        </p>
      )}
    </div>
  );
}
