import { useEffect, useRef, useState } from "react";
import { rebuildForShow } from "../api/products";
import type { ProductMesh } from "../products/model";
import { PhotoDirections } from "../products/PhotoDirections";
import { FieldError } from "../ui/Field";
import { Button, FOCUS } from "../ui/parts";

type Props = {
  photos: string[];
  onModel: (mesh: ProductMesh, photos: string[]) => void;
  disabled: boolean;
  onBusy: (busy: boolean) => void;
};

export function PresenterPhotos({ photos, onModel, disabled, onBusy }: Props) {
  const [order, setOrder] = useState<number[]>([]);
  const [state, setState] = useState<"idle" | "busy" | "done" | "failed">(
    "idle",
  );
  const cancel = useRef<(() => void) | null>(null);
  useEffect(() => () => cancel.current?.(), []);

  if (photos.length !== 3 && photos.length !== 4) return null;
  const busy = state === "busy";

  async function rebuild() {
    if (disabled || cancel.current) return;
    const ordered = order.length ? order.map((index) => photos[index]) : photos;
    const controller = new AbortController();
    cancel.current = () => {
      controller.abort();
      cancel.current = null;
      onBusy(false);
    };
    onBusy(true);
    setState("busy");
    try {
      const mesh = await rebuildForShow(ordered, controller.signal);
      if (controller.signal.aborted) return;
      // 방송 대본은 정면·측면·후면 세 장면이다.
      onModel(
        mesh,
        ordered.length === 4 ? [ordered[0], ordered[3], ordered[1]] : ordered,
      );
      setState("done");
    } catch {
      if (!controller.signal.aborted) setState("failed");
    } finally {
      if (!controller.signal.aborted) {
        cancel.current = null;
        onBusy(false);
      }
    }
  }

  return (
    <details>
      <summary
        className={`min-h-11 cursor-pointer py-3 text-body-15 font-bold ${FOCUS}`}
      >
        사진 순서가 다른가요?
      </summary>
      <div className="grid gap-3 pb-3">
        <p className="text-body-14 break-keep text-gray-500">
          사진마다 방향을 고르고 ‘방송용 3D 다시 만들기’를 누르면 적용돼요. 새
          3D는 이번 방송에서만 사용하고 등록한 상품은 그대로 둬요.
        </p>
        <PhotoDirections
          photos={photos}
          order={order}
          onChange={(next) => {
            setOrder(next);
            setState("idle");
          }}
          disabled={disabled || busy}
        />
        <div className="flex flex-wrap gap-2">
          <Button
            className="flex-1 break-keep"
            tone="plain"
            onClick={rebuild}
            disabled={disabled || busy}
          >
            {busy ? "방송용 3D 만드는 중" : "방송용 3D 다시 만들기"}
          </Button>
          {busy && (
            <Button
              tone="plain"
              onClick={() => {
                cancel.current?.();
                setState("idle");
              }}
            >
              취소
            </Button>
          )}
        </div>
        {state === "failed" && (
          <FieldError>
            3D를 만들지 못했어요. 사진을 확인하고 다시 시도해 주세요.
          </FieldError>
        )}
        {state === "done" && (
          <p role="status" className="text-body-14">
            새 3D를 적용했어요. 미리보기에서 방향을 확인해 주세요.
          </p>
        )}
      </div>
    </details>
  );
}
