import { type FormEvent, type KeyboardEvent, useId, useState } from "react";
import type { Answer, Question } from "../api/aiBroadcasts";
import { FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { answersOf } from "./script";
import { type ScriptProduct, ScriptProductMark } from "./ScriptProduct";

/** 임시. 한 문장으로 말할 만큼. */
const MAX_ANSWER = 200;

type Props = {
  questions: Question[];
  products: ScriptProduct[];
  /** 대본을 쓰기 시작했으면 끝난다. 실패는 까닭을 적은 Error로 알린다. */
  onSubmit: (answers: Answer[]) => Promise<unknown>;
};

/** AI가 모르는 것에 기업이 답하는 칸(R-1004). 모두 비우고 넘어갈 수 있다. */
export function QuestionForm({ questions, products, onSubmit }: Props) {
  const [written, setWritten] = useState<Record<string, string>>({});
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setSending(true);
    setError("");
    onSubmit(answersOf(questions, written)).catch((failure: Error) => {
      setError(failure.message);
      setSending(false);
    });
  };

  return (
    <form onSubmit={submit} className="grid gap-6">
      <ul className="min-w-0 divide-y divide-gray-200 border-y border-gray-200">
        {questions.map((question) => (
          <Item
            key={question.id}
            question={question}
            product={products.find(({ id }) => id === question.productId)}
            value={written[question.id] ?? ""}
            onChange={(value) =>
              setWritten((before) => ({ ...before, [question.id]: value }))
            }
          />
        ))}
      </ul>
      <div className="grid gap-3">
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

function Item({
  question: { question },
  product,
  value,
  onChange,
}: {
  question: Question;
  product?: ScriptProduct;
  value: string;
  onChange: (value: string) => void;
}) {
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
        value={value}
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
