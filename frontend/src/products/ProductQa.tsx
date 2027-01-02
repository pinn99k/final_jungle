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
import { officialQasQuery, productQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { BroadcastThumbnail } from "../broadcast/Poster";
import { AskSeller } from "../inquiry/AskSeller";
import { useNotificationSession } from "../notification/useNotificationSession";
import { koreanFullDate } from "../ui/format";
import { NextIcon, UpIcon } from "../ui/icons";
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
      className={`inline-flex min-h-11 shrink-0 items-center justify-center gap-2 text-body-14 font-bold underline-offset-4 ${FOCUS} ${compact ? "min-w-11 text-brand-600 hover:underline" : "mt-3 w-full justify-between rounded-xl border border-gray-200 px-4 py-3 text-gray-900 hover:bg-gray-50"}`}
      onClick={() => onAsk(product)}
    >
      {compact ? (
        "AI 질문"
      ) : (
        <>
          AI에게 상품 질문하기 <NextIcon className="size-4 text-gray-500" />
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
      className={`${SHEET} product-question md:max-w-120 ${live ? SHEET_BESIDE_VIDEO : ""}`}
    >
      <div
        className={`${SHEET_BODY} max-md:max-h-[max(66dvh,min(100dvh,27.5rem))]! ${live ? "xl:h-full xl:max-h-none" : ""}`}
      >
        <SheetHeader
          id={id}
          onClose={onClose}
          title={
            <span className="flex items-center gap-3">
              <BroadcastThumbnail
                image={product.imageUrl}
                className="size-11 shrink-0 rounded-lg"
              />
              <span className="min-w-0">
                <span className="line-clamp-2 text-title-16 font-bold wrap-anywhere">
                  {product.name}
                </span>
                <span className="block text-caption-13 font-medium text-gray-500">
                  나만 보는 AI 상품 질문
                </span>
              </span>
            </span>
          }
        />
        {member && !lost ? (
          <QuestionForm
            key={`${member.id}-${product.id}`}
            id={product.id}
            memberId={member.id}
            live={live}
            broadcastId={broadcastId}
            buyer={member.role === "BUYER"}
          />
        ) : (
          <section className={SHEET_SCROLL}>
            {member === undefined ? (
              <p role="status">로그인을 확인하고 있어요.</p>
            ) : (
              <SignIn expired={!!lost} />
            )}
          </section>
        )}
      </div>
    </dialog>
  );
}

function SignIn({ expired = false }: { expired?: boolean }) {
  return (
    <div className="grid gap-3">
      <p role="status" className="text-body-15 font-bold break-keep">
        {expired
          ? "로그인이 만료됐어요. 다시 로그인한 후 질문을 새로 적어 주세요."
          : "로그인하면 이 상품에 대해 질문할 수 있어요."}
      </p>
      <LoginLink />
    </div>
  );
}

const EXAMPLES: Record<string, string> = {
  색상: "어떤 색상이 있나요?",
  "파는 크기": "어떤 사이즈가 있나요?",
  "관리 방법": "어떻게 관리하나요?",
  "세탁 방법과 주의할 점": "어떻게 세탁하나요?",
  "배송·설치 비용": "배송비가 있나요?",
  "품질보증 기준": "품질보증 기준을 알려주세요",
  "상품 구성": "구성품은 무엇인가요?",
  "제품 구성": "구성품은 무엇인가요?",
  치수: "치수 알려주세요",
  사이즈표: "사이즈표를 보여주세요",
  "제조국이나 원산지": "제조국이나 원산지를 알려주세요",
  소비기한: "언제까지 먹을 수 있나요?",
  "보관 방법": "어떻게 보관하나요?",
  "보관 온도": "어떻게 보관하나요?",
  무게: "무게가 얼마나 되나요?",
  구성품: "구성품은 무엇인가요?",
  "배터리 사용 시간": "한 번 충전하면 몇 시간 써요?",
  "연결 방식": "어떻게 연결하나요?",
};

function suggestions(product?: ProductDetail, official?: string) {
  if (!product) return [];
  const labels = [...product.features, ...product.notices]
    .filter(
      ({ label, value }) =>
        label.length <= 14 &&
        !/전화번호|연락처/.test(label) &&
        value.trim() &&
        !/해당 없음|미정|문의|미기재|상세.{0,4}참조/.test(value),
    )
    .map(({ label, value }) => {
      if (label === "용량이나 중량" || label === "담긴 양") {
        if (/\d\s*(?:m?l|리터)/i.test(value)) return "용량이 어떻게 되나요?";
        if (/\d\s*(?:k?g|그램)/i.test(value)) return EXAMPLES.무게;
      }
      return EXAMPLES[label] ?? `${label} 알려주세요`;
    });
  if (official) labels.unshift(official);
  if (labels.length < 2) labels.push("판매가는 얼마인가요?");
  return [...new Set(labels)].slice(0, 3);
}

type Response = { question: string; facts: AnswerFact[] };

function Answer({ question, facts }: Response) {
  return (
    <>
      <p className="ml-auto w-fit max-w-[90%] rounded-xl rounded-br-sm bg-gray-100 px-3 py-2 text-body-15 leading-relaxed whitespace-pre-wrap wrap-anywhere">
        <span className="sr-only">내 질문 </span>
        {question}
      </p>
      <div className="mt-3 text-body-15 leading-relaxed break-keep wrap-anywhere">
        <span className="mb-1 block text-body-14 font-bold">AI 답변</span>
        {facts.length ? (
          <dl className="grid gap-3">
            {facts.map(({ label, value, verifiedAt }, i) => (
              <div key={i}>
                <dt className="text-caption-13 font-semibold text-gray-500">
                  {verifiedAt ? (
                    <>
                      <span className="block text-brand-600">
                        판매자가 확인한 Q&A · {koreanFullDate(verifiedAt)}
                      </span>
                      {label !== question && label}
                    </>
                  ) : (
                    "등록 정보 · " + label
                  )}
                </dt>
                <dd className="mt-1 text-title-16 leading-relaxed whitespace-pre-line">
                  {value}
                </dd>
              </div>
            ))}
          </dl>
        ) : (
          <p>등록된 상품 정보만으로는 확인할 수 없어요.</p>
        )}
      </div>
    </>
  );
}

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
  const input = useRef<HTMLTextAreaElement>(null);
  const result = useRef<HTMLDivElement>(null);
  const exampleList = useRef<HTMLDivElement>(null);
  const fieldId = useId();
  const [draft, setDraft] = useState("");
  // 창 안에서 이전 답을 비교할 수 있다. 요청마다 지금 쓴 문장만 보내고 닫을 때 모두 버린다.
  const [answers, setAnswers] = useState<Response[]>([]);
  const [waiting, setWaiting] = useState(false);
  const [forwarded, setForwarded] = useState<string>();
  const [examples, showExamples] = useState(false);
  const [error, setError] = useState<ApiError>();
  const { data, isError, refetch } = useQuery({
    ...productQuery(id),
    staleTime: 30_000,
  });
  const official = useQuery({
    ...officialQasQuery(id),
    staleTime: 30_000,
  });
  const answer = answers.at(-1);
  function reveal() {
    result.current?.focus({ preventScroll: true });
    result.current?.scrollIntoView({ block: "start" });
  }
  useLayoutEffect(() => {
    if (answer) reveal();
  }, [answer]);
  useLayoutEffect(() => {
    if (error) reveal();
  }, [error]);

  useLayoutEffect(() => {
    if (examples) exampleList.current?.querySelector("button")?.focus();
  }, [examples]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const question = draft.trim();
    if (waiting || !question) return;
    setWaiting(true);
    showExamples(false);
    setError(undefined);
    try {
      const response = await askProduct(id, question, memberId);
      setAnswers((previous) => [
        ...previous,
        { question, facts: response.facts },
      ]);
      setForwarded(undefined);
      setDraft("");
    } catch (e) {
      if (
        e instanceof ApiError &&
        (e.code === "UNAUTHORIZED" || e.code === "FORBIDDEN")
      ) {
        setDraft("");
        setAnswers([]);
      }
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
    return (
      <section className={SHEET_SCROLL}>
        <SignIn expired />
      </section>
    );

  const offer = error
    ? error.code !== "VALIDATION_ERROR" && error.code !== "NOT_FOUND"
      ? draft.trim()
      : undefined
    : answer?.question;
  const noAnswer = !!error || !answer?.facts.length;
  const sample = official.data?.find(
    (qa) => qa.question.length <= 44,
  )?.question;
  const topics = suggestions(data, sample);
  function fill(question: string) {
    setDraft(question);
    showExamples(false);
    input.current?.focus();
  }
  const choices = (
    <div className="divide-y divide-gray-200" aria-label="질문 예시">
      {answer && !answer.facts.length && (
        <button
          type="button"
          className={`min-h-12 w-full text-left text-body-15 font-semibold text-brand-600 ${FOCUS}`}
          onClick={() => fill(answer.question)}
        >
          방금 질문 고치기
        </button>
      )}
      {topics.map((example) => (
        <button
          type="button"
          key={example}
          disabled={waiting}
          onClick={() => fill(example)}
          className={`flex min-h-12 w-full items-center justify-between gap-2 py-2 text-left text-body-15 font-medium break-keep wrap-anywhere hover:text-brand-600 disabled:opacity-50 ${FOCUS}`}
        >
          {example}
          <NextIcon className="size-4 shrink-0 text-gray-500" />
        </button>
      ))}
    </div>
  );
  return (
    <>
      <section
        className={`${SHEET_SCROLL} flex flex-col gap-3`}
        aria-label="상품 질문"
        tabIndex={0}
      >
        {!answer && !error && (
          <div>
            <h3 className="text-title-16 font-bold">어떤 점이 궁금하세요?</h3>
            <p className="mt-1 text-body-14 break-keep text-gray-500">
              판매자가 등록한 상품 정보와 공식 Q&A에서 찾아드려요.
            </p>
            <div className="mt-3">{choices}</div>
          </div>
        )}
        {answers.map((item, index) => (
          <div
            key={index}
            ref={item === answer && !error ? result : undefined}
            tabIndex={-1}
            className="shrink-0 scroll-mt-4 outline-none not-first:mt-3"
          >
            <Answer {...item} />
          </div>
        ))}
        {error && (
          <div
            ref={result}
            role="alert"
            tabIndex={-1}
            className="scroll-mt-4 text-body-14 break-keep text-danger outline-none"
          >
            {error.message}
          </div>
        )}
        {buyer && !waiting && offer && (
          <div className="grid shrink-0 gap-2 text-body-14 break-keep">
            {forwarded === offer ? (
              <p role="status">
                판매자에게 문의를 보냈어요. 답변은 내 상품 문의에서 확인할 수
                있어요.
              </p>
            ) : data?.id === id ? (
              <>
                {noAnswer && (
                  <p className="text-gray-500 [@media(height<28rem)]:hidden">
                    내용과 공개 범위를 확인한 뒤 보낼 수 있어요.
                  </p>
                )}
                <AskSeller
                  product={data}
                  live={live}
                  broadcastId={broadcastId}
                  primary={noAnswer}
                  initialQuestion={offer}
                  onSent={() => setForwarded(offer)}
                />
              </>
            ) : (
              isError && (
                <Button tone="plain" onClick={() => void refetch()}>
                  문의할 상품 다시 불러오기
                </Button>
              )
            )}
          </div>
        )}
        {answer && examples && <div ref={exampleList}>{choices}</div>}
      </section>
      <form
        onSubmit={submit}
        autoComplete="off"
        className="shrink-0 border-t border-gray-200 px-4 pt-3 md:px-6"
      >
        <div className="flex items-center justify-between gap-2">
          <label htmlFor={fieldId} className="text-body-14 font-bold">
            궁금한 점
          </label>
          {waiting ? (
            <span role="status" className="text-caption-13 text-gray-500">
              답을 찾고 있어요
            </span>
          ) : draft.length >= 160 ? (
            <span className="text-caption-13 text-gray-500 tabular-nums">
              {draft.length} / 200
            </span>
          ) : (
            answer &&
            topics.length > 0 &&
            !draft &&
            !error && (
              <button
                type="button"
                aria-expanded={examples}
                onClick={() => showExamples(!examples)}
                className={`-my-3 min-h-11 text-caption-13 font-semibold text-brand-600 hover:underline ${FOCUS}`}
              >
                {examples ? "예시 접기" : "다른 질문하기"}
              </button>
            )
          )}
        </div>
        <div className="mt-2 flex items-end gap-2 rounded-xl border border-gray-300 bg-white p-1 focus-within:border-gray-900 focus-within:outline-1 focus-within:outline-gray-900">
          <textarea
            id={fieldId}
            aria-describedby={fieldId + "-privacy"}
            ref={input}
            rows={1}
            maxLength={200}
            value={draft}
            onChange={(e) => {
              setDraft(e.target.value);
              showExamples(false);
              setError(undefined);
            }}
            onKeyDown={(e) => {
              if (
                e.key !== "Enter" ||
                e.shiftKey ||
                e.nativeEvent.isComposing ||
                e.keyCode === 229
              )
                return;
              e.preventDefault();
              e.currentTarget.form?.requestSubmit();
            }}
            placeholder={
              answer ? "다른 궁금한 점을 적어 주세요" : "상품에 대해 물어보세요"
            }
            readOnly={waiting}
            enterKeyHint="send"
            className="max-h-24 min-h-11 min-w-0 flex-1 resize-none field-sizing-content py-2.5 pl-2 text-title-16 leading-6 placeholder:text-gray-500 focus:outline-none"
          />
          <Button
            type="submit"
            aria-label="질문하기"
            disabled={!draft.trim() || waiting}
            className="size-11 shrink-0 rounded-lg! p-0!"
          >
            <UpIcon className="size-5" />
          </Button>
        </div>
        <p
          id={fieldId + "-privacy"}
          className="mt-2 text-caption-12 break-keep text-gray-500"
        >
          개인정보는 빼 주세요. 질문은 해외에서 처리될 수 있어요.
        </p>
      </form>
    </>
  );
}
