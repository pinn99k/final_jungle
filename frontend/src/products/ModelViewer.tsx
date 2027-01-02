import { useState } from "react";
import { Button, FOCUS } from "../ui/parts";
import { InteractiveModel } from "./InteractiveModel";
import type { ProductModel } from "./model";
import { directionFor, type OnModelReaction } from "./modelReaction";
import { initialView } from "./modelView";

const VIEWS = [
  ["정면", 0],
  ["측면", 90],
  ["후면", 180],
] as const;
const FOUR_VIEWS = [
  ["정면", 0],
  ["후면", 180],
  // 정면에서 왼쪽을 향한 사진은 카메라 +90도, 물체 회전은 그 반대다.
  ["왼쪽", 270],
  ["오른쪽", 90],
] as const;

type Props = {
  onReaction?: OnModelReaction;
  mesh: ProductModel;
  fourViews?: boolean;
  name: string;
  onError: () => void;
  onReady?: () => void;
  onPhotos?: () => void;
};

export function ModelViewer({
  fourViews,
  onReaction,
  mesh,
  name,
  onError,
  onPhotos,
  onReady,
}: Props) {
  const [view, setView] = useState(() => initialView(0));
  const [loading, setLoading] = useState(true);
  return (
    <div className="grid gap-2">
      <div className="relative">
        <InteractiveModel
          mesh={mesh}
          view={view}
          onChange={setView}
          onReaction={onReaction}
          onError={onError}
          onReady={() => {
            setLoading(false);
            onReady?.();
          }}
          focus={!!onPhotos}
          label={`${name} 3D`}
          className="block aspect-square w-full rounded-xl bg-gray-50"
        />
        {loading && (
          <p
            role="status"
            className="pointer-events-none absolute inset-0 grid place-items-center text-body-14 text-gray-500"
          >
            3D 준비 중
          </p>
        )}
      </div>
      <div className="flex gap-2">
        {(fourViews ? FOUR_VIEWS : VIEWS).map(([label, yaw]) => (
          <button
            type="button"
            key={label}
            aria-pressed={view.yaw === yaw && view.pitch === 0}
            className={`min-h-11 flex-1 rounded-full bg-gray-100 text-body-14 font-semibold hover:bg-brand-50 aria-pressed:bg-brand-500 aria-pressed:font-extrabold ${FOCUS}`}
            onClick={() => {
              if (!loading && view.yaw !== yaw) onReaction?.(directionFor(yaw));
              setView(initialView(yaw));
            }}
          >
            {label}
          </button>
        ))}
        {onPhotos && (
          <Button tone="plain" className="px-3!" onClick={onPhotos}>
            사진 보기
          </Button>
        )}
      </div>
      <p className="text-center text-caption-13 text-gray-500">
        드래그나 방향키로 회전 · 두 손가락이나 휠로 확대
      </p>
    </div>
  );
}
