import { useId, useLayoutEffect, useRef, useState } from "react";
import type { Member } from "../api/auth";
import type { DemoProof, Requirement } from "./demoProof";
import { Button, FOCUS } from "../ui/parts";
import { FactTable } from "./FactTable";
import { SHEET, SHEET_BODY, SHEET_SCROLL, SheetHeader } from "./SheetHeader";

type Props = {
  company: Pick<Member, "id" | "nickname">;
  requirement: Requirement;
  selected?: DemoProof;
  onUse: (proof: DemoProof) => void;
};

// 이 탭에서 예시 서류를 등록했는지만 남긴다. 신청할 상품이나 실제 서류는 보관하지 않는다.
function wasAdded(key: string) {
  try {
    return sessionStorage.getItem(key) === "1";
  } catch {
    return false;
  }
}

export function DemoQualification({
  company,
  requirement,
  selected,
  onUse,
}: Props) {
  const storageKey = `demo-proof:${company.id}:${requirement.key}`;
  const [added, setAdded] = useState(() => wasAdded(storageKey));
  const [open, setOpen] = useState(false);
  const { label, existing, sample, hint } = requirement;
  const available = added ? sample : existing;

  const confirm = (number: string) => {
    let temporary = false;
    if (number === sample) {
      setAdded(true);
      try {
        sessionStorage.setItem(storageKey, "1");
      } catch {
        temporary = true;
      }
    }
    onUse({ number, temporary });
    setOpen(false);
  };

  return (
    <>
      <div className="flex items-center gap-3 rounded-xl border border-gray-200 p-3 sm:p-4">
        <div className="min-w-0 grow break-keep" role="status">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-title-16 font-bold">{label}</span>
            <span
              className={`rounded-md px-2 py-1 text-caption-13 font-bold ${selected ? "bg-success-soft text-success" : "bg-brand-50 text-brand-600"}`}
            >
              {selected ? "모의 확인 완료" : "시연용"}
            </span>
          </div>
          <p className="mt-1 text-body-14 text-gray-500">
            {selected
              ? selected.number
              : available
                ? "등록된 신고증을 선택해 주세요."
                : "예시 서류로 등록해 주세요."}
          </p>
          {selected?.temporary && (
            <p className="mt-1 text-body-14 text-danger">
              브라우저에 저장할 수 없어 이번 상품에만 적용돼요.
            </p>
          )}
        </div>
        <Button
          tone="plain"
          className="shrink-0 px-3! sm:px-5!"
          aria-haspopup="dialog"
          onClick={() => setOpen(true)}
        >
          {selected ? "신고증 보기" : available ? "신고증 선택" : "신고증 등록"}
        </Button>
      </div>
      <div className="grid gap-1 text-body-14 break-keep text-gray-500">
        {!selected && <p>{hint}</p>}
        <p>모의 확인 후에도 운영자가 상품을 승인해야 공개돼요.</p>
      </div>
      {open && (
        <ProofDialog
          company={company}
          requirement={requirement}
          selected={selected}
          added={added}
          onUse={confirm}
          onClose={() => setOpen(false)}
        />
      )}
    </>
  );
}

function ProofDialog({
  company,
  requirement,
  selected,
  added,
  onUse,
  onClose,
}: Omit<Props, "onUse"> & {
  added: boolean;
  onUse: (number: string) => void;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const { label, existing, sample } = requirement;
  const saved = [existing, added ? sample : null].filter(
    (n): n is string => !!n,
  );
  const [choice, setChoice] = useState(selected?.number ?? saved[0] ?? "");
  const [loaded, setLoaded] = useState(false);
  const number = choice || (loaded ? sample : "");

  useLayoutEffect(() => {
    const box = dialog.current!;
    box.showModal();
    return () => box.close();
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-labelledby={title}
      className={`${SHEET} md:max-w-120`}
      onClose={({ currentTarget }) => {
        if (!currentTarget.open) onClose();
      }}
      onClick={({ target, currentTarget }) => {
        if (target === currentTarget) onClose();
      }}
    >
      <div className={SHEET_BODY}>
        <SheetHeader id={title} title="판매 자격 확인" onClose={onClose} />
        <div className={`${SHEET_SCROLL} grid gap-5 break-keep`}>
          <div>
            <h3 className="text-title-16 font-bold">{label}</h3>
            <p className="mt-1 text-body-14 text-gray-500">
              시연용 서류예요. 실제 파일을 받거나 기관에 조회하지 않아요.
            </p>
          </div>
          {saved.length > 0 && (
            <fieldset>
              <legend className="sr-only">사용할 신고증</legend>
              {[...saved, ...(added ? [] : [""])].map((n) => (
                <label
                  key={n}
                  className="flex min-h-11 cursor-pointer flex-wrap items-center gap-2 text-body-15 font-semibold"
                >
                  <input
                    type="radio"
                    className="size-5"
                    name="demo-choice"
                    checked={choice === n}
                    onChange={() => setChoice(n)}
                  />
                  {n ? "등록된 신고증" : "새 신고증 등록"}
                  {n && (
                    <span className="ml-auto text-body-14 font-normal text-gray-500">
                      {n}
                    </span>
                  )}
                </label>
              ))}
            </fieldset>
          )}
          {!choice && !loaded && (
            <button
              type="button"
              className={`flex min-h-28 flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-gray-300 bg-gray-50 p-4 text-body-15 font-bold hover:bg-gray-100 ${FOCUS}`}
              onClick={() => setLoaded(true)}
            >
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.7"
                strokeLinejoin="round"
                strokeLinecap="round"
                className="size-7 text-brand-600"
                aria-hidden="true"
              >
                <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6M12 18v-6m-3 3h6" />
              </svg>
              예시 신고증 불러오기
            </button>
          )}
          {number && (
            <div role="status">
              <FactTable
                facts={[
                  { label: "판매자", value: company.nickname },
                  { label: "신고번호", value: number },
                  {
                    label: "서류 상태",
                    value: choice ? "모의 승인 완료" : "예시 서류 · 등록 전",
                  },
                ]}
              />
            </div>
          )}
          {!choice && (
            <p className="text-body-14 text-gray-500">
              등록하면 바로 모의 승인돼요. 같은 탭에서 다른 상품을 올릴 때도
              다시 쓸 수 있어요.
            </p>
          )}
        </div>
        <div className="flex shrink-0 gap-2 border-t border-gray-200 px-4 pt-4 md:px-6">
          <Button tone="plain" onClick={onClose}>
            취소
          </Button>
          <Button
            className="grow"
            disabled={!number}
            onClick={() => onUse(number)}
          >
            {choice ? "이 신고증 사용하기" : "등록하고 사용하기"}
          </Button>
        </div>
      </div>
    </dialog>
  );
}
