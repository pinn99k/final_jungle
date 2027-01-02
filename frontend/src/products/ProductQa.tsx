import { useQuery } from "@tanstack/react-query";
import {
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type FormEvent,
} from "react";
import { ApiError } from "../api/client";
import {
  askProduct,
  type AnswerFact,
  type ProductDetail,
} from "../api/products";
import { productQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { BroadcastThumbnail } from "../broadcast/Poster";
import { AskSeller } from "../inquiry/AskSeller";
import { useNotificationSession } from "../notification/useNotificationSession";
import { Field } from "../ui/Field";
import { koreanFullDate } from "../ui/format";
import { AiIcon, NextIcon, SendIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import {
  SHEET,
  SHEET_BESIDE_VIDEO,
  SHEET_BODY,
  SHEET_SCROLL,
  SheetHeader,
} from "./SheetHeader";

export type QuestionProduct = Pick<ProductDetail, "id" | "name" | "imageUrl">;

export function AskButton({
  product,
  onAsk,
  compact = false,
}: {
  product: QuestionProduct;
  onAsk: (item: QuestionProduct) => void;
  compact?: boolean;
}) {
  return (
    <button
      type="button"
      aria-haspopup="dialog"
      aria-label={`${product.name} ${compact ? "AI 질문" : "AI에게 상품 질문하기"}`}
      className={`inline-flex min-h-11 shrink-0 items-center justify-center gap-1.5 rounded-xl text-body-14 font-bold text-brand-600 hover:underline underline-offset-4 ${FOCUS} ${compact ? "min-w-11" : "mt-4 w-full bg-brand-50 px-4 py-3"}`}
      onClick={() => onAsk(product)}
    >
      <AiIcon className="size-5 shrink-0 @max-[360px]/stage:hidden" />
      {compact ? (
        "AI 질문"
      ) : (
        <>
          AI에게 상품 질문하기 <NextIcon className="ml-auto size-4" />
        </>
      )}
    </button>
  );
}

/** 방송에서 소개하는 상품이 바뀌어도 처음 누른 상품 한 개만 묻는다. */
export function ProductQa({
  product,
  live = false,
  broadcastId,
  onClose,
}: {
  product: QuestionProduct;
  live?: boolean;
  broadcastId?: number;
  onClose: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const member = useMember();
  const { lost } = useNotificationSession();
  useLayoutEffect(() => {
    const box = ref.current!;
    box.showModal();
    return () => box.close();
  }, []);
  return (
    <dialog
      ref={ref}
      aria-labelledby={id}
      onClose={({ currentTarget }) => {
        if (!currentTarget.open) onClose();
      }}
      onClick={({ target, currentTarget }) => {
        if (target === currentTarget) onClose();
      }}
      className={`${SHEET} md:max-w-120 ${live ? SHEET_BESIDE_VIDEO : ""}`}
    >
      <div className={`${SHEET_BODY} ${live ? "xl:h-full xl:max-h-none" : ""}`}>
        <SheetHeader id={id} title="AI에게 상품 질문하기" onClose={onClose} />
        <section className={SHEET_SCROLL} aria-label="상품 질문" tabIndex={0}>
          <div className="flex items-center gap-3">
            <BroadcastThumbnail
              image={product.imageUrl}
              className="size-14 shrink-0 rounded-xl"
            />
            <h3 className="line-clamp-3 text-title-16 font-extrabold break-keep wrap-anywhere">
              {product.name}
            </h3>
          </div>
          <p className="mt-4 text-body-14 leading-relaxed break-keep text-gray-500">
            판매자가 등록한 정보로만 답해요. 나만 볼 수 있어요.
          </p>
          {member === undefined ? (
            <p role="status">로그인을 확인하고 있어요.</p>
          ) : lost ? (
            <SignIn expired />
          ) : member ? (
            <QuestionForm
              key={`${member.id}-${product.id}`}
              id={product.id}
              memberId={member.id}
              live={live}
              broadcastId={broadcastId}
              buyer={member.role === "BUYER"}
            />
          ) : (
            <SignIn />
          )}
        </section>
      </div>
    </dialog>
  );
}

function SignIn({ expired = false }: { expired?: boolean }) {
  return (
    <div className="mt-5 grid gap-3">
      <p role="status" className="text-body-15 font-bold break-keep">
        {expired
          ? "로그인이 만료됐어요. 다시 로그인한 후 질문을 새로 적어 주세요."
          : "로그인하면 이 상품에 대해 질문할 수 있어요."}
      </p>
      <LoginLink />
    </div>
  );
}

function suggestions(product?: ProductDetail) {
  if (!product) return [];
  const labels = [...product.features, ...product.notices]
    .map(({ label }) => label)
    .filter((label) => label.length <= 14);
  return [...new Set([...labels, "판매가"])].slice(0, 3);
}

type Response = { question: string; facts: AnswerFact[] };

function QuestionForm({
  id,
  memberId,
  live,
  broadcastId,
  buyer,
}: {
  id: number;
  memberId: number;
  live: boolean;
  broadcastId?: number;
  buyer: boolean;
}) {
  const input = useRef<HTMLInputElement>(null);
  const result = useRef<HTMLDivElement>(null);
  const [draft, setDraft] = useState("");
  const [answer, setAnswer] = useState<Response>();
  const [waiting, setWaiting] = useState(false);
  const [forwarded, setForwarded] = useState(false);
  const [error, setError] = useState<ApiError>();
  const { data } = useQuery({ ...productQuery(id), staleTime: 30_000 });
  const topics = suggestions(data);
  useLayoutEffect(() => {
    if (answer) {
      result.current?.focus({ preventScroll: true });
      // 가로로 든 휴대폰에서도 질문과 답의 시작을 바로 읽을 수 있게 한다.
      result.current?.scrollIntoView({ block: "start" });
    }
    if (error) result.current?.scrollIntoView({ block: "nearest" });
  }, [answer, error]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const question = draft.trim();
    if (waiting || !question) return;
    setWaiting(true);
    setForwarded(false);
    setAnswer(undefined);
    setError(undefined);
    try {
      const response = await askProduct(id, question, memberId);
      setAnswer({ question, facts: response.facts });
      setDraft("");
    } catch (e) {
      if (
        e instanceof ApiError &&
        (e.code === "UNAUTHORIZED" || e.code === "FORBIDDEN")
      )
        setDraft("");
      setError(
        e instanceof ApiError
          ? e
          : new ApiError(
              "NETWORK",
              "답을 불러오지 못했어요. 다시 시도해 주세요.",
            ),
      );
    } finally {
      setWaiting(false);
    }
  }

  if (error?.code === "UNAUTHORIZED" || error?.code === "FORBIDDEN")
    return <SignIn expired />;
  const canForward =
    buyer &&
    !waiting &&
    data?.id === id &&
    (answer ||
      (error &&
        error.code !== "VALIDATION_ERROR" &&
        error.code !== "NOT_FOUND"));
  return (
    <>
      {!answer && (
        <form className="mt-5" onSubmit={submit} autoComplete="off">
          <Field
            label="궁금한 점"
            hint="개인정보는 적지 마세요. 질문은 해외에서 처리될 수 있어요."
          >
            <input
              ref={input}
              type="text"
              maxLength={200}
              value={draft}
              onChange={(e) => {
                setDraft(e.target.value);
                setError(undefined);
              }}
              onKeyDown={(e) => {
                if (e.key === "Enter" && e.nativeEvent.isComposing)
                  e.preventDefault();
              }}
              placeholder="상품에 대해 물어보세요"
              readOnly={waiting}
              className="mt-2 min-h-12 w-full rounded-lg border border-gray-300 px-4 text-title-16 focus:border-gray-900 focus:outline-none"
            />
          </Field>
          {topics.length > 0 && (
            <div className="mt-1 flex flex-wrap gap-x-2" aria-label="질문 예시">
              {topics.map((label) => (
                <button
                  type="button"
                  key={label}
                  disabled={waiting}
                  onClick={() => {
                    setDraft(`${label} 알려주세요`);
                    setError(undefined);
                    input.current?.focus();
                  }}
                  className={`group flex min-h-11 items-center rounded-lg text-body-14 font-semibold break-keep disabled:opacity-50 ${FOCUS}`}
                >
                  <span className="rounded-lg bg-gray-100 px-3 py-1.5 group-hover:bg-brand-50">
                    {label}
                  </span>
                </button>
              ))}
            </div>
          )}
          <Button
            type="submit"
            disabled={!draft.trim() || waiting}
            className="mt-3 min-h-12 w-full gap-2"
          >
            {waiting ? (
              "답을 찾고 있어요"
            ) : (
              <>
                질문하기 <SendIcon className="size-4" />
              </>
            )}
          </Button>
        </form>
      )}
      <div
        ref={result}
        tabIndex={-1}
        className="outline-none"
        role="status"
        aria-live="polite"
        aria-atomic="true"
      >
        {waiting && (
          <span className="sr-only">등록된 정보에서 답을 찾고 있어요.</span>
        )}
        {error && (
          <p className="mt-4 text-body-14 break-keep text-danger">
            {error.message}
          </p>
        )}
        {answer && (
          <div className="mt-6 border-t border-gray-200 pt-5 text-body-15 break-keep wrap-anywhere">
            <p className="text-caption-13 font-semibold text-gray-500">
              내 질문
            </p>
            <p className="mt-1 font-bold">{answer.question}</p>
            <div className="mt-4 flex items-center gap-2 text-body-14 font-bold text-brand-600">
              <AiIcon className="size-5" /> AI 답변
            </div>
            {answer.facts.length ? (
              <dl className="mt-2 grid gap-3">
                {answer.facts.map(({ label, value, verifiedAt }, i) => (
                  <div key={i}>
                    <dt className="text-caption-13 font-semibold text-gray-500">
                      {verifiedAt ? (
                        <>
                          <span className="block text-brand-600">
                            판매자가 확인한 Q&A · {koreanFullDate(verifiedAt)}
                          </span>
                          {label !== answer.question && label}
                        </>
                      ) : (
                        "등록 정보 · " + label
                      )}
                    </dt>
                    <dd className="mt-1 text-title-16 font-bold leading-relaxed whitespace-pre-line">
                      {value}
                    </dd>
                  </div>
                ))}
              </dl>
            ) : (
              <p className="mt-2">등록된 상품 정보만으로는 확인할 수 없어요.</p>
            )}
          </div>
        )}
      </div>
      {canForward && data && (
        <div className="mt-5 grid gap-2 text-body-14 break-keep">
          {forwarded ? (
            <p role="status">
              판매자에게 문의를 보냈어요. 답변은 내 상품 문의에서 확인할 수
              있어요.
            </p>
          ) : (
            <>
              <p className="text-gray-500">
                {answer?.facts.length ? "답이 부족했나요? " : ""}
                판매자에게는 확인 후 보낸 문의만 보여요.
              </p>
              <AskSeller
                product={data}
                live={live}
                broadcastId={broadcastId}
                primary={!answer?.facts.length}
                initialQuestion={answer?.question ?? draft.trim()}
                onSent={() => setForwarded(true)}
              />
            </>
          )}
        </div>
      )}
      {answer && (
        <Button
          className="mt-5 min-h-12 w-full"
          tone="plain"
          onClick={() => {
            setAnswer(undefined);
            requestAnimationFrame(() => input.current?.focus());
          }}
        >
          다른 질문하기
        </Button>
      )}
    </>
  );
}
