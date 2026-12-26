import { useState } from "react";
import { fetchScene, type Scene } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { Button } from "../ui/parts";

type Props = {
  broadcastId: number;
  product: { id: number; name: string };
  introduced: boolean;
  /** 지금 이 상품의 장면을 보고 있는가. */
  watching: boolean;
  onOpen: (scene: Scene) => void;
};

/** 상품의 지난 설명 장면을 여는 버튼. 볼 수 없으면 영상을 열지 않고 까닭을 알린다. */
export function SceneButton({
  broadcastId,
  product,
  introduced,
  watching,
  onOpen,
}: Props) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  if (!introduced) {
    return <p className="mt-2 text-sm text-neutral-600">아직 소개 전</p>;
  }
  const open = () => {
    setBusy(true);
    setError(undefined);
    fetchScene(broadcastId, product.id)
      .then(onOpen, ({ code, message }: ApiError) =>
        setError(
          code === "SCENE_NOT_READY" ? "잠시 뒤에 볼 수 있어요" : message,
        ),
      )
      .finally(() => setBusy(false));
  };
  return (
    <div className="mt-2">
      <Button
        tone="plain"
        aria-label={`${product.name} 설명 장면 보기`}
        disabled={busy || watching}
        onClick={open}
      >
        {watching ? "설명 장면 보는 중" : "설명 장면 보기"}
      </Button>
      {error && (
        <p role="alert" className="mt-1 text-sm text-neutral-600">
          {error}
        </p>
      )}
    </div>
  );
}
