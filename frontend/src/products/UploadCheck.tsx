import { useLayoutEffect, useRef, useState } from "react";
import type { Fact, NewProduct, ProductForm } from "../api/products";
import { FieldError } from "../ui/Field";
import { comma, won, wonInWords } from "../ui/format";
import { Button } from "../ui/parts";
import { useStepPress } from "../ui/useStepPress";
import { factsOf } from "./answers";
import { FactTable } from "./FactTable";
import { optionName } from "./optionChoice";
import { PhotoPreview } from "./PhotosField";
import { SHEET, SHEET_BODY, SHEET_SCROLL, SheetHeader } from "./SheetHeader";

type Props = {
  product: NewProduct;
  photos: Blob[];
  /** 목록에 없는 종류면 비어 있다. */
  kindName: string | undefined;
  questions: ProductForm;
  demoProof?: Fact;
  uploading: boolean;
  failure: string | null | undefined;
  onUpload: () => void;
  onClose: () => void;
};

const LAST = 3;

/** 올리면 고칠 수 없는 것을 올리기 전에 하나씩 확인받는 창(결정 #380). 닫으면 적던 화면이 그대로 있다. */
export function UploadCheck({
  product,
  photos,
  kindName,
  questions,
  demoProof,
  uploading,
  failure,
  onUpload,
  onClose,
}: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [step, setStep] = useState(1);
  const { title, press } = useStepPress(step);
  const { name, price, options, description, tags } = product;

  useLayoutEffect(() => {
    const box = dialog.current;
    box?.showModal();
    // 닫고 나서 사라져야 초점이 '상품 올리기'로 돌아간다.
    return () => box?.close();
  }, []);

  const words = wonInWords(price);
  const { heading, guide, confirm, body } = {
    1: {
      heading: "사진과 이름이 맞나요?",
      guide: "올린 뒤에는 사진과 이름을 고칠 수 없어요.",
      confirm: "사진과 이름이 맞아요",
      body: (
        <div className="grid gap-4">
          {/* 사진이 많아도 이름이 아래로 밀려 안 보이는 일이 없게 먼저 둔다. */}
          <div className="text-center">
            <p className="text-heading-20 font-extrabold break-keep wrap-anywhere">
              {name}
            </p>
            <p className="mt-1 text-body-14 text-gray-500">
              {kindName ?? "목록에 없는 종류"}
            </p>
          </div>
          <div className="grid grid-cols-4 gap-2">
            {photos.map((photo, index) => (
              <div
                key={index}
                className={index === 0 ? "col-span-4 mx-auto w-3/5" : ""}
              >
                <PhotoPreview
                  photo={photo}
                  alt={index === 0 ? "대표 사진" : `사진 ${index + 1}`}
                />
              </div>
            ))}
          </div>
        </div>
      ),
    },
    2: {
      heading: "가격이 맞나요?",
      guide:
        "가격은 올린 뒤에도 바꿀 수 있어요. 방송에서 파는 동안에는 바꿀 수 없어요.",
      confirm: `${words}이 맞아요`,
      body: (
        <div className="grid h-full content-center gap-2 text-center">
          <p className="text-body-15 text-gray-500 break-keep wrap-anywhere">
            {name}
          </p>
          <p className="text-[2.5rem] leading-tight font-extrabold break-keep">
            {words}
          </p>
          <p className="text-title-16 tabular-nums text-gray-500">
            {won(price)}
          </p>
        </div>
      ),
    },
    3: {
      heading: "재고와 상품 정보가 맞나요?",
      guide: product.appeal
        ? "운영자가 다시 심사해요. 승인하면 지금 제출하는 정보로 공개돼요."
        : questions.automaticApproval
          ? "검수를 통과하면 공개돼요. 등록 후에는 가격과 재고만 바꿀 수 있어요."
          : "비공개로 접수돼요. 운영자가 확인한 결과는 내 상품에서 볼 수 있어요.",
      confirm: uploading
        ? "검수 요청 중"
        : product.appeal
          ? "이의제기 제출하기"
          : "검수 요청하기",
      body: (
        <div className="grid gap-6">
          {product.appeal && (
            <p className="text-body-15 whitespace-pre-wrap wrap-anywhere">
              <strong>
                이의제기 사유 · 원래 접수 #{product.appeal.originalId}
              </strong>
              <br />
              {product.appeal.explanation}
            </p>
          )}
          <Facts
            title="파는 것과 재고"
            facts={options.map((option) => ({
              label: optionName(option) ?? "재고",
              value: option.stock ? `${comma(option.stock)}개` : "품절",
            }))}
          />
          {import.meta.env.DEV && demoProof && (
            <Facts title="판매 자격 · 모의 확인 완료" facts={[demoProof]} />
          )}
          <Facts
            title={`${questions.name} 정보`}
            facts={factsOf(questions, product.details)}
          />
          <Facts
            title="설명과 태그"
            facts={[
              { label: "설명", value: description.trim() || "적지 않았어요" },
              { label: "태그", value: tags.join(", ") || "달지 않았어요" },
            ]}
          />
        </div>
      ),
    },
  }[step as 1 | 2 | 3];

  return (
    <dialog
      ref={dialog}
      aria-labelledby="check-title"
      aria-describedby="check-guide"
      onCancel={(event) => {
        if (uploading) event.preventDefault();
      }}
      onClose={({ currentTarget }) => {
        if (currentTarget.open) return;
        // 브라우저는 Esc를 거듭 누르면 막아도 닫는다. 결과를 못 보고 지나가지 않게 다시 연다.
        if (uploading) currentTarget.showModal();
        else onClose();
      }}
      onClick={({ target, currentTarget }) => {
        if (target === currentTarget && !uploading) press(onClose)();
      }}
      className={`${SHEET} md:max-w-120`}
    >
      {/* 단계가 바뀌어도 버튼이 움직이지 않게 높이를 고정한다. */}
      <div className={`${SHEET_BODY} h-[40rem]`}>
        <SheetHeader
          id="check-title"
          title={heading}
          heading={title}
          onClose={press(onClose)}
          busy={uploading}
        />
        <section
          key={step}
          aria-label="확인할 것"
          tabIndex={0}
          className={SHEET_SCROLL}
        >
          {body}
        </section>
        <div className="min-h-19 shrink-0 border-t border-gray-200 px-4 pt-3 md:px-6">
          <p className="text-caption-13 font-bold text-gray-500">
            확인 {step} / {LAST}
          </p>
          {failure ? (
            <FieldError>{failure}</FieldError>
          ) : (
            <p
              aria-live="polite"
              id="check-guide"
              className="text-body-14 font-medium break-keep text-gray-500"
            >
              {uploading
                ? "상품을 접수하고 있어요. 잠시만 기다려 주세요."
                : guide}
            </p>
          )}
        </div>
        <div className="mt-3 flex shrink-0 gap-2 px-4 md:px-6">
          <Button
            tone="plain"
            disabled={uploading}
            onClick={press(onClose)}
            className="min-h-14 px-4!"
          >
            고치기
          </Button>
          <Button
            disabled={uploading}
            onClick={press(step < LAST ? () => setStep(step + 1) : onUpload)}
            className="min-h-14 grow px-3!"
          >
            {confirm}
          </Button>
        </div>
      </div>
    </dialog>
  );
}

function Facts({ title, facts }: { title: string; facts: Fact[] }) {
  return (
    <section>
      <h3 className="mb-2 text-title-16 font-bold">{title}</h3>
      <FactTable facts={facts} />
    </section>
  );
}
