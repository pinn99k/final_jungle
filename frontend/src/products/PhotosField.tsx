import {
  type ChangeEvent,
  type ComponentProps,
  useCallback,
  useState,
} from "react";
import { Field, FieldError } from "../ui/Field";
import { FOCUS } from "../ui/parts";
import { shrinkPhoto } from "./shrinkPhoto";

/** 여러 장을 골라 줄여서 보여 준다. 올라갈 사진 그대로이고, 첫 장이 대표 사진이다. */
export function PhotosField({
  evidence = false,
  photos,
  onChange,
  shrinking,
  onShrinking,
}: {
  evidence?: boolean;
  photos: Blob[];
  onChange: (change: (photos: Blob[]) => Blob[]) => void;
  /** 고른 사진을 줄이는 중. 그동안은 더 고르지도 올리지도 못한다. */
  shrinking: boolean;
  onShrinking: (shrinking: boolean) => void;
}) {
  const limit = evidence ? 3 : 10;
  const [problem, setProblem] = useState<string>();

  const pick = async ({ target }: ChangeEvent<HTMLInputElement>) => {
    const files = [...(target.files ?? [])];
    // 파일 이름과 개수는 아래 목록에서 관리한다. 뺀 사진도 바로 다시 고를 수 있다.
    target.value = "";
    const room = limit - photos.length;
    let broken = 0;
    onShrinking(true);
    setProblem(undefined);
    // 큰 사진 열 장을 한꺼번에 펼치면 휴대폰의 메모리가 모자랄 수 있어 한 장씩 한다.
    for (const file of files.slice(0, room)) {
      try {
        const small = await shrinkPhoto(file);
        onChange((before) => [...before, small]);
      } catch {
        broken++;
      }
    }
    onShrinking(false);
    if (broken > 0) {
      setProblem(
        `열 수 없는 사진 ${broken}장을 뺐어요. 다른 사진을 골라 주세요.`,
      );
    } else if (files.length > room) {
      setProblem(
        `사진은 ${limit}장까지 올릴 수 있어요. ${files.length - room}장은 넣지 않았어요.`,
      );
    }
  };

  return (
    <div className="photo-input">
      <Field
        optional={evidence}
        label={`${evidence ? "증빙 사진" : "사진"} (${photos.length}/${limit})`}
        isFixed={photos.length > 0}
        hint={
          evidence
            ? "운영자만 확인하고 결정 후 삭제해요. 개인정보가 담긴 사진은 올리지 마세요."
            : "첫 장은 상품 전체가 보이는 대표 사진으로 올려 주세요. 추가 사진에는 세부 모습이나 사용 예시를 담아 주세요. 3D를 만들려면 정면, 후면, 왼쪽, 오른쪽 사진을 먼저 올려 주세요. 정면, 측면, 후면 세 장으로도 만들 수 있어요."
        }
      >
        <PhotoPicker
          required={!evidence && photos.length === 0}
          disabled={shrinking || photos.length >= limit}
          onChange={pick}
          caption={
            shrinking
              ? "사진 줄이는 중"
              : photos.length >= limit
                ? "사진을 모두 골랐어요"
                : "사진 추가"
          }
        />
      </Field>
      {problem && <FieldError>{problem}</FieldError>}
      {photos.length > 0 && (
        <ul className="mt-3 grid grid-cols-2 gap-3 min-[24rem]:grid-cols-3 md:grid-cols-4 lg:grid-cols-5">
          {photos.map((photo, index) => (
            <li key={index}>
              <PhotoPreview photo={photo} alt={`고른 사진 ${index + 1}`} />
              <div className="flex justify-between">
                {evidence ? null : index === 0 ? (
                  <span className="flex min-h-11 items-center text-body-14 font-bold">
                    대표
                  </span>
                ) : (
                  <PhotoButton
                    label={`${index + 1}번째 사진을 대표로`}
                    onClick={() =>
                      onChange((before) => [
                        photo,
                        ...before.filter((other) => other !== photo),
                      ])
                    }
                  >
                    대표로
                  </PhotoButton>
                )}
                <PhotoButton
                  label={`${index + 1}번째 사진 빼기`}
                  onClick={() =>
                    onChange((before) =>
                      before.filter((other) => other !== photo),
                    )
                  }
                >
                  빼기
                </PhotoButton>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** 파일 선택창과 키보드 조작은 기본 입력 칸에 맡긴다. */
function PhotoPicker({
  caption,
  ...props
}: ComponentProps<"input"> & { caption: string }) {
  return (
    <div className="relative mt-2 flex min-h-20 items-center justify-center gap-2 rounded-xl border border-dashed border-gray-400 bg-gray-50 text-body-15 font-bold has-enabled:hover:border-brand-600 has-enabled:hover:bg-brand-50 has-disabled:text-gray-500 has-aria-invalid:border-danger focus-within:outline-2 focus-within:-outline-offset-2 focus-within:outline-gray-900">
      {!props.disabled && (
        <svg
          aria-hidden="true"
          className="size-4"
          viewBox="0 0 16 16"
          stroke="currentColor"
          strokeWidth="1.6"
          strokeLinecap="round"
        >
          <path d="M8 2v12M2 8h12" />
        </svg>
      )}
      <span aria-hidden="true">{caption}</span>
      <input
        {...props}
        type="file"
        accept="image/*"
        multiple
        className="absolute inset-0 size-full cursor-pointer opacity-0 file:cursor-pointer disabled:cursor-default"
      />
    </div>
  );
}

function PhotoButton({
  label,
  onClick,
  children,
}: {
  label: string;
  onClick: () => void;
  children: string;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      onClick={onClick}
      className={`min-h-11 min-w-11 text-body-14 text-gray-500 underline hover:text-gray-900 ${FOCUS}`}
    >
      {children}
    </button>
  );
}

export function PhotoPreview({ photo, alt }: { photo: Blob; alt: string }) {
  const show = useCallback(
    (image: HTMLImageElement) => {
      const url = URL.createObjectURL(photo);
      image.src = url;
      return () => URL.revokeObjectURL(url);
    },
    [photo],
  );

  return (
    <img
      ref={show}
      alt={alt}
      className="aspect-square w-full rounded-lg bg-gray-100 object-cover"
    />
  );
}
