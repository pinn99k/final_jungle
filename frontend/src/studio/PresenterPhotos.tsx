import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import {
  attachProductModel,
  rebuildForShow,
  type ProductDetail,
} from "../api/products";
import { myProductsQuery, productQuery } from "../api/queries";
import type { ProductModel } from "../products/model";
import { ModelViewer } from "../products/ModelViewer";
import { PhotoDirections } from "../products/PhotoDirections";
import { FieldError } from "../ui/Field";
import { won } from "../ui/format";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

type Props = {
  product: ProductDetail;
  registered: boolean;
  step?: {
    number: number;
    total: number;
    onChange: () => void;
    onRetry: () => void;
  };
  model?: ProductModel;
  onNext: (model?: ProductModel) => void;
};
type Preview = Awaited<ReturnType<typeof rebuildForShow>>;

export function PresenterPhotos({
  product,
  registered,
  model,
  step,
  onNext,
}: Props) {
  const queries = useQueryClient();
  const photos = [product.imageUrl, ...product.extraImageUrls].slice(0, 4);
  const [order, setOrder] = useState<number[]>([]);
  const [preview, setPreview] = useState<Preview>();
  const [ready, setReady] = useState(false);
  const [state, setState] = useState<
    "idle" | "busy" | "failed" | "saving" | "unknown"
  >("idle");
  const request = useRef<AbortController | null>(null);
  useEffect(() => () => request.current?.abort(), []);
  const busy = state === "busy";
  const saving = state === "saving";
  const mesh = model ?? preview?.mesh;

  async function rebuild() {
    if (registered || request.current) return;
    const ordered = order.length ? order.map((index) => photos[index]) : photos;
    const controller = new AbortController();
    request.current = controller;
    setState("busy");
    setReady(false);
    try {
      const result = await rebuildForShow(ordered, controller.signal);
      if (controller.signal.aborted) return;
      setPreview(result);
      setState("idle");
    } catch {
      if (!controller.signal.aborted) setState("failed");
    } finally {
      if (request.current === controller) request.current = null;
    }
  }

  async function connect() {
    if (!ready || !preview || saving) return;
    setState("saving");
    try {
      await attachProductModel(product.id, preview.file);
      onNext(preview.mesh);
    } catch {
      // 응답을 잃어도 이미 저장됐을 수 있어 사진으로 넘어가지 않는다.
      setState("unknown");
    } finally {
      for (const queryKey of [
        myProductsQuery.queryKey,
        productQuery(product.id).queryKey,
      ]) {
        void queries.invalidateQueries({ queryKey, refetchType: "none" });
      }
    }
  }

  const blocked = registered && (!model || state === "failed");
  return (
    <>
      <PageTitle
        action={
          !saving &&
          (step ? (
            <Button tone="plain" onClick={step.onChange}>
              상품 변경
            </Button>
          ) : (
            <LinkButton to="/studio/presenter">상품 변경</LinkButton>
          ))
        }
      >
        방송 상품 확인
      </PageTitle>
      <div className="mx-auto grid max-w-2xl gap-5 break-keep">
        <div>
          {step && (
            <p
              className="mb-1 text-body-14 font-bold text-brand-600"
              role="status"
            >
              상품 {step.number} / {step.total}
            </p>
          )}
          <h2 className="text-heading-20 font-extrabold wrap-anywhere">
            {product.name}
          </h2>
          <p className="font-bold tabular-nums">{won(product.price)}</p>
        </div>
        {blocked || state === "unknown" ? (
          <Notice onRetry={step?.onRetry ?? (() => window.location.reload())}>
            {blocked
              ? "등록된 3D를 열지 못했어요. 다시 시도하거나 다른 상품을 골라 주세요."
              : "3D 연결 결과를 확인할 수 없어요. 상품을 다시 불러와 주세요."}
          </Notice>
        ) : mesh ? (
          <>
            <div className="mx-auto w-full max-w-80">
              <ModelViewer
                mesh={mesh}
                name={product.name}
                fourViews
                onReady={() => setReady(true)}
                onError={() => {
                  setPreview(undefined);
                  setReady(false);
                  setState("failed");
                }}
              />
            </div>
            <p className="text-body-15 text-gray-600">
              {registered
                ? "등록된 3D를 돌려서 확인해 주세요. 방송 중 시청자도 같은 3D를 볼 수 있어요."
                : "3D를 돌려 모양과 방향을 확인해 주세요. 상품에 연결하면 다음 방송에도 사용하며 교체할 수 없어요."}
            </p>
            {registered ? (
              <Button disabled={!ready} onClick={() => onNext(model)}>
                {step ? "이 3D로 진행" : "대본 확인하기"}
              </Button>
            ) : (
              <div className="flex flex-wrap gap-2">
                <Button
                  disabled={saving}
                  tone="plain"
                  onClick={() => {
                    setPreview(undefined);
                    setReady(false);
                  }}
                >
                  방향 다시 맞추기
                </Button>
                <Button
                  className="grow"
                  disabled={!ready || saving}
                  onClick={connect}
                >
                  {saving ? "연결 중" : "이 3D를 상품에 연결"}
                </Button>
              </div>
            )}
          </>
        ) : (
          <>
            {photos.length >= 3 ? (
              <>
                <p className="text-body-15 text-gray-600">
                  사진마다 상품 방향을 맞춰 주세요. 윤곽을 따라 3D를 만들기
                  때문에 안쪽으로 파인 부분은 메워질 수 있어요.
                </p>
                <PhotoDirections
                  photos={photos}
                  order={order}
                  onChange={(next) => {
                    setOrder(next);
                    setState("idle");
                  }}
                  disabled={busy}
                />
                {state === "failed" && (
                  <FieldError>
                    3D를 만들지 못했어요. 사진 방향을 확인하고 다시 시도하거나
                    사진으로 방송해 주세요.
                  </FieldError>
                )}
                <Button disabled={busy} onClick={rebuild}>
                  {busy
                    ? "3D 만드는 중"
                    : state === "failed"
                      ? "3D 다시 만들기"
                      : "사진으로 3D 만들기"}
                </Button>
              </>
            ) : (
              <>
                <img
                  className="mx-auto aspect-square w-full max-w-80 rounded-xl bg-gray-50 object-contain"
                  src={product.imageUrl}
                  alt={product.name}
                />
                <p className="text-body-15 text-gray-600">
                  3D를 만들려면 사진이 세 장 이상 필요해요. 이 상품은 대표
                  사진으로 방송할 수 있어요.
                </p>
              </>
            )}
            {busy ? (
              <Button
                tone="plain"
                onClick={() => {
                  request.current?.abort();
                  request.current = null;
                  setState("idle");
                }}
              >
                만들기 취소
              </Button>
            ) : (
              <Button
                tone={photos.length >= 3 ? "plain" : "primary"}
                onClick={() => onNext()}
              >
                {step ? "사진으로 진행" : "사진으로 방송하기"}
              </Button>
            )}
          </>
        )}
      </div>
    </>
  );
}
