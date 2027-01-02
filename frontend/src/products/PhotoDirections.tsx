import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { PhotoPreview } from "./PhotosField";

export function PhotoDirections({
  photos,
  order,
  onChange,
  disabled,
}: {
  photos: (Blob | string)[];
  order: number[];
  onChange: (order: number[]) => void;
  disabled: boolean;
}) {
  const labels =
    photos.length === 4
      ? ["정면", "후면", "왼쪽", "오른쪽"]
      : ["정면", "측면", "후면"];
  // 각 방향에 배정된 사진 번호만 맞바꾼다. 대표 사진과 상품 사진 순서는 유지한다.
  const assigned = order.length ? order : photos.map((_, i) => i);
  function assign(index: number, direction: number) {
    const next = [...assigned];
    next[assigned.indexOf(index)] = assigned[direction];
    next[direction] = index;
    onChange(next);
  }
  return (
    <div
      className={
        photos.length === 4
          ? "grid grid-cols-2 gap-2 sm:grid-cols-4"
          : "grid grid-cols-3 gap-2"
      }
    >
      {photos.map((photo, index) => (
        <div key={index} className="grid min-w-0 gap-1 [&_img]:object-contain">
          {typeof photo === "string" ? (
            <img
              src={photo}
              alt={`상품 사진 ${index + 1}`}
              className="aspect-square w-full rounded-lg bg-gray-50"
            />
          ) : (
            <PhotoPreview photo={photo} alt={`상품 사진 ${index + 1}`} />
          )}
          <Field label={`사진 ${index + 1} 방향`}>
            <select
              className={`${INPUT} min-w-0 px-2!`}
              value={labels[assigned.indexOf(index)]}
              disabled={disabled}
              onChange={(event) =>
                assign(index, event.currentTarget.selectedIndex)
              }
            >
              {labels.map((direction) => (
                <option key={direction}>{direction}</option>
              ))}
            </select>
          </Field>
        </div>
      ))}
    </div>
  );
}
