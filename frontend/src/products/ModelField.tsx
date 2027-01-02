import { useRef } from "react";
import { FieldError } from "../ui/Field";
import { Button } from "../ui/parts";
import { ModelInspection } from "./ModelInspection";
import { PhotoDirections } from "./PhotoDirections";
import type { useModelDraft } from "./useModelDraft";

export function ModelField({
  draft,
  disabled,
  name,
  price,
}: {
  name: string;
  price: number;
  draft: ReturnType<typeof useModelDraft>;
  disabled: boolean;
}) {
  const picker = useRef<HTMLInputElement>(null);
  return (
    <div className="grid min-w-0 gap-2">
      <h3 className="text-title-16 font-bold">
        AI 방송용 3D{" "}
        <span className="text-body-14 font-normal text-gray-500">선택</span>
      </h3>
      {draft.mesh ? (
        <>
          {draft.file && (
            <span className="truncate text-body-14" title={draft.file.name}>
              {draft.file.name} · {(draft.file.size / 1048576).toFixed(2)} MiB
            </span>
          )}
          <ModelInspection
            mesh={draft.mesh}
            fourViews={!draft.file && draft.photos.length === 4}
            name={name}
            price={price}
            ready={draft.ready}
            onReady={draft.onReady}
            onError={draft.onError}
          />
          <label className="flex min-h-11 items-center gap-2 text-body-15 font-bold">
            <input
              type="checkbox"
              className="size-5 accent-brand-600"
              disabled={disabled || !draft.ready}
              checked={!!draft.model}
              onChange={(e) => draft.setApproved(e.target.checked)}
            />
            이 3D를 상품에 사용
          </label>
          <p className="text-body-14 text-gray-500">
            모양과 색이 실제 상품과 맞는지 확인해 주세요. 선택하지 않으면 사진만
            올라가요.
          </p>
        </>
      ) : (
        <>
          <p className="text-body-14 text-gray-500">
            V11 원본은 따로 보관하고, 고정밀 Draco 압축본만 선택해 주세요. GLB
            파일 1개, 최대 8 MiB예요.
          </p>
          <input
            hidden
            ref={picker}
            type="file"
            aria-label="Draco GLB 파일"
            accept=".glb,model/gltf-binary"
            disabled={disabled || draft.pending}
            onChange={(e) => {
              const file = e.currentTarget.files?.[0];
              e.currentTarget.value = "";
              if (file) draft.start(file);
            }}
          />
          {draft.canGenerate && (
            <>
              <p className="text-body-14 break-keep">
                {draft.photos.length === 4 ? "앞의 네 장" : "세 장"}으로 3D를
                만들어요. 사진마다 촬영한 방향을 확인해 주세요.
              </p>
              <PhotoDirections
                photos={draft.photos}
                order={draft.order}
                onChange={draft.setOrder}
                disabled={disabled || draft.pending}
              />
            </>
          )}
          <div className="flex flex-wrap gap-2">
            <Button
              tone="plain"
              disabled={disabled || draft.pending}
              onClick={() => picker.current?.click()}
            >
              3D 파일 선택
            </Button>
            {draft.canGenerate && (
              <Button
                tone="plain"
                disabled={disabled || draft.pending}
                onClick={() => draft.start()}
              >
                사진으로 3D 만들기
              </Button>
            )}
          </div>
          {draft.pending && (
            <p role="status" className="text-body-14 text-gray-500">
              {draft.file
                ? "3D 파일 확인 중"
                : "3D를 만드는 동안 다른 상품 정보를 적을 수 있어요."}
            </p>
          )}
          {draft.error && (
            <FieldError>
              {draft.file
                ? "3D를 열 수 없어요. V11용 Draco 압축본인지 확인하거나 사진만 올려 주세요."
                : "3D를 만들지 못했어요. 다시 시도하거나 사진만 올려 주세요."}
            </FieldError>
          )}
        </>
      )}
      {(draft.mesh || draft.pending || draft.error) && (
        <Button tone="plain" disabled={disabled} onClick={draft.clear}>
          사진만 사용
        </Button>
      )}
    </div>
  );
}
