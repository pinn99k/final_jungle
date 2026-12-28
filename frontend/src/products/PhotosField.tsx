import { type ChangeEvent, useCallback, useState } from "react";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { FOCUS } from "../ui/parts";
import { shrinkPhoto } from "./shrinkPhoto";

/** 서버도 이보다 많으면 받지 않는다. */
const MOST = 10;

/** 여러 장을 골라 줄여서 보여 준다. 올라갈 사진 그대로이고, 첫 장이 대표 사진이다. */
export function PhotosField({
  photos,
  onChange,
  shrinking,
  onShrinking,
}: {
  photos: Blob[];
  onChange: (change: (photos: Blob[]) => Blob[]) => void;
  /** 고른 사진을 줄이는 중. 그동안은 더 고르지도 올리지도 못한다. */
  shrinking: boolean;
  onShrinking: (shrinking: boolean) => void;
}) {
  const [problem, setProblem] = useState<string>();

  const pick = async ({ target }: ChangeEvent<HTMLInputElement>) => {
    const files = [...(target.files ?? [])];
    const room = MOST - photos.length;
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
        `사진은 ${MOST}장까지 올릴 수 있어요. ${files.length - room}장은 넣지 않았어요.`,
      );
    }
  };

  return (
    <div>
      <Field
        label="사진"
        hint={`${MOST}장까지 고를 수 있어요. 첫 사진이 목록에 보여요.`}
      >
        <input
          type="file"
          accept="image/*"
          multiple
          required={photos.length === 0}
          disabled={shrinking}
          // 뺀 사진을 다시 고를 수 있게 비운다. 그대로 두면 같은 파일을 골라도 브라우저가 알리지 않는다.
          onClick={({ currentTarget }) => (currentTarget.value = "")}
          onChange={pick}
          className={`${INPUT} py-1.5 file:mr-4 file:min-h-9 file:rounded-lg file:border-0 file:bg-gray-100 file:px-3 file:text-body-14 file:font-bold`}
        />
      </Field>
      {problem && <FieldError>{problem}</FieldError>}
      {photos.length > 0 && (
        <ul className="mt-3 grid grid-cols-3 gap-3 md:grid-cols-5">
          {photos.map((photo, index) => (
            <li key={index}>
              <Preview photo={photo} number={index + 1} />
              <div className="flex justify-between">
                {index === 0 ? (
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

function Preview({ photo, number }: { photo: Blob; number: number }) {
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
      alt={`고른 사진 ${number}`}
      className="aspect-square w-full rounded-lg bg-gray-100 object-cover"
    />
  );
}
