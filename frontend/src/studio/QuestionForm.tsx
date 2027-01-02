import {
  type FormEvent,
  type KeyboardEvent,
  useEffect,
  useId,
  useRef,
  useState,
} from "react";
import type { Answer, Question } from "../api/aiBroadcasts";
import { FieldError } from "../ui/Field";
import { koreanDate } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, FOCUS } from "../ui/parts";
import { answersOf, type Written } from "./script";
import { type ScriptProduct, ScriptProductMark } from "./ScriptProduct";

/** 임시. 한 문장으로 말할 만큼. */
const MAX_ANSWER = 200;

type Props = {
  questions: Question[];
  products: ScriptProduct[];
  /** 대본을 쓰기 시작했으면 끝난다. 실패는 까닭을 적은 Error로 알린다. */
  onSubmit: (answers: Answer[]) => Promise<unknown>;
};

type ItemProps = {
  question: Question;
  product?: ScriptProduct;
  /** 이 화면에서 적은 글. 손대지 않았으면 undefined, 지우기로 했으면 null이다. */
  text: string | null | undefined;
  onChange: (text: string | null | undefined) => void;
};

/** AI가 모르는 것에 기업이 답하고, 전에 적은 답을 한 번 더 보는 칸(R-1004, R-408). 모두 비우고 넘어갈 수 있다. */
export function QuestionForm({ questions, products, onSubmit }: Props) {
  const [written, setWritten] = useState<Written>({});
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const savedTitle = useId();

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setSending(true);
    setError("");
    onSubmit(answersOf(questions, written)).catch((failure: Error) => {
      setError(failure.message);
      setSending(false);
    });
  };

  const itemProps = (question: Question): ItemProps => ({
    question,
    product: products.find(({ id }) => id === question.productId),
    text: written[question.id],
    onChange: (text) =>
      setWritten((before) => ({ ...before, [question.id]: text })),
  });
  const asked = questions.filter(({ savedAt }) => !savedAt);
  const saved = questions.filter(({ savedAt }) => savedAt);

  return (
    <form onSubmit={submit} className="grid gap-6">
      {asked.length > 0 && (
        <ul className="min-w-0 divide-y divide-gray-200 border-y border-gray-200">
          {asked.map((question) => (
            <Asked key={question.id} {...itemProps(question)} />
          ))}
        </ul>
      )}
      {saved.length > 0 && (
        <section aria-labelledby={savedTitle} className="min-w-0">
          <h2 id={savedTitle} className="text-title-16 font-bold">
            전에 적어 주신 답 {saved.length}개
          </h2>
          <p className="mt-1 mb-4 text-body-15 break-keep text-gray-500">
            이번 방송에서도 이 답으로 말해요. 이제 안 맞는 것은 고치거나 지워
            주세요.
          </p>
          <ul className="min-w-0 divide-y divide-gray-200 border-y border-gray-200">
            {saved.map((question) => (
              <Saved key={question.id} {...itemProps(question)} />
            ))}
          </ul>
        </section>
      )}
      <div className="grid gap-3">
        {asked.length > 0 && (
          <p className="text-body-14 break-keep text-gray-500">
            적어 주신 답은 다음 방송에서도 써요.
          </p>
        )}
        <Button type="submit" disabled={sending} className="min-h-14">
          {sending ? "대본 쓰는 중" : "대본 쓰기"}
        </Button>
        {error && <FieldError>{error}</FieldError>}
      </div>
    </form>
  );
}

/** 엔터로 보내면 아래 칸이 빈 채로 가고, 보낸 답은 바꿀 수 없다. 다음 칸으로 옮긴다. */
function toNext(event: KeyboardEvent<HTMLInputElement>) {
  if (event.key !== "Enter" || event.nativeEvent.isComposing) return;
  event.preventDefault();
  const now = event.currentTarget;
  const all = [...(now.form?.querySelectorAll("input") ?? [])];
  const next = all[all.indexOf(now) + 1];
  if (next) next.focus();
  else now.blur();
}

/** 이번에 새로 물은 것. */
function Asked({ question: { question }, product, text, onChange }: ItemProps) {
  const id = useId();
  return (
    <li className="py-5">
      <div className="flex items-center gap-3">
        <ScriptProductMark product={product}>모두</ScriptProductMark>
        <span className="min-w-0 flex-1 truncate text-caption-13 text-gray-500">
          {product?.name ?? "모든 상품"}
        </span>
      </div>
      <label
        htmlFor={id}
        className="mt-2 block text-title-16 font-bold break-keep wrap-anywhere"
      >
        {question}
      </label>
      <input
        id={id}
        value={text ?? ""}
        maxLength={MAX_ANSWER}
        placeholder="모르면 비워 두세요"
        enterKeyHint="next"
        onKeyDown={toNext}
        onChange={(event) => onChange(event.target.value)}
        className={INPUT}
      />
    </li>
  );
}

/** 전에 적은 답. 대본을 쓸 때 고치거나 지운 것이 함께 저장된다. */
function Saved({
  question: { question, answer, savedAt },
  product,
  text,
  onChange,
}: ItemProps) {
  const id = useId();
  const row = useRef<HTMLLIElement>(null);
  const moved = useRef(false);
  const kept = text === undefined;
  const removed = text === null;

  // 누른 버튼이 사라지면 키보드로 쓰는 사람이 처음부터 다시 찾아와야 한다. 그 자리에 새로 나온 칸이나 버튼으로 옮긴다.
  useEffect(() => {
    if (!moved.current) return;
    moved.current = false;
    row.current?.querySelector<HTMLElement>("input, button")?.focus();
  }, [kept, removed]);

  const action = (label: string, next: string | null | undefined) => (
    <button
      type="button"
      aria-label={`${question} ${label}`}
      onClick={() => {
        moved.current = true;
        onChange(next);
      }}
      className={`min-h-11 shrink-0 px-2 text-body-14 underline ${FOCUS}`}
    >
      {label}
    </button>
  );

  return (
    <li ref={row} className="py-4 break-keep wrap-anywhere">
      <p className="truncate text-caption-13 text-gray-500">
        {product?.name ?? "모든 상품"}
      </p>
      <label
        htmlFor={kept || removed ? undefined : id}
        className="mt-1 block text-body-15 text-gray-500"
      >
        {question}
      </label>
      {kept || removed ? (
        <p className="mt-1 text-body-15 font-bold">
          {removed ? (
            <del className="font-normal text-gray-500">{answer}</del>
          ) : (
            answer
          )}
        </p>
      ) : (
        <input
          id={id}
          value={text}
          maxLength={MAX_ANSWER}
          placeholder="비워 두면 지워요"
          enterKeyHint="next"
          onKeyDown={toNext}
          onChange={(event) => onChange(event.target.value)}
          className={INPUT}
        />
      )}
      <div className="flex min-h-11 items-center justify-between gap-3">
        <span className="text-caption-13 text-gray-500">
          {removed
            ? "지웠어요. 방송에서 모른다고 말해요."
            : savedAt && `${koreanDate(savedAt)}에 적음`}
        </span>
        <span className="-mr-2 flex shrink-0">
          {kept ? (
            <>
              {action("고치기", answer ?? "")}
              {action("지우기", null)}
            </>
          ) : (
            action("되돌리기", undefined)
          )}
        </span>
      </div>
    </li>
  );
}
