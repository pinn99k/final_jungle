import {
  type FormEvent,
  type ReactNode,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ApiError } from "../api/client";
import {
  changeProduct,
  type Fact,
  type MyProduct,
  type MyProductDetail,
  type ProductChange,
} from "../api/products";
import { myProductQuery, myProductsQuery, PRODUCTS_KEY } from "../api/queries";
import { Field, FieldError } from "../ui/Field";
import { comma, won, wonInWords } from "../ui/format";
import { INPUT, keepNumber } from "../ui/input";
import { Button, Notice } from "../ui/parts";
import { useStepPress } from "../ui/useStepPress";
import {
  type ChangeDraft,
  changeFrom,
  movedMeanwhile,
  NO_CHANGE,
  rebase,
} from "./changes";
import { FactTable } from "./FactTable";
import { MOST_STOCK, optionName } from "./optionChoice";
import { SHEET, SHEET_BODY, SHEET_SCROLL, SheetHeader } from "./SheetHeader";

/** 저장되지 않은 것이 확실한 실패. 지금 값을 다시 읽어 보여 준다. */
const REFUSED: Record<string, string> = {
  INVALID_STATE:
    "그사이 이 상품을 파는 방송이 시작돼 저장하지 않았어요. 지금은 재고만 바꿀 수 있어요.",
  PRICE_CHANGED:
    "그사이 가격이 먼저 바뀌어 저장하지 않았어요. 지금 가격을 보고 다시 적어 주세요.",
};

/** 저장됐는지 모르는 실패. 고쳐서 보내면 재고가 두 번 바뀔 수 있어 같은 것만 다시 보내게 한다. */
const UNKNOWN = ["NETWORK", "BAD_RESPONSE", "INTERNAL_ERROR"];

/** 저장할 것 하나. 답을 못 받아 다시 눌러도 같은 번호로 보낸다. */
type Asked = { requestId: string; change: ProductChange };

const TITLE = {
  loading: "가격과 재고 바꾸기",
  write: "가격과 재고 바꾸기",
  ask: "이렇게 바꿀까요?",
  moved: "저장하는 사이 재고가 달라졌어요",
};

/** 올린 상품의 가격과 재고를 바꾸는 창(R-822). 저장하기 전에 무엇이 바뀌는지 한 번 더 보여 준다. */
export function ChangeSheet({
  product: { id, name },
  onClose,
}: {
  product: MyProduct;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const queries = useQueryClient();
  const { data, error, refetch, fetchStatus } = useQuery(myProductQuery(id));
  // 다시 읽는 사이나 읽지 못했을 때 적으면 옛 재고에서 적은 것인지 새 재고에서 적은 것인지 알 수 없다.
  const product = fetchStatus === "idle" && !error ? data : undefined;
  const [draft, setDraft] = useState(NO_CHANGE);
  // 적은 것이 어느 값을 보고 적은 것인지. 다시 읽기가 몇 번 실패했어도, 새로 읽은 때에 한 번만 옮긴다.
  const [seen, setSeen] = useState<MyProductDetail>();
  if (product && product !== seen) {
    setSeen(product);
    if (seen && draft !== NO_CHANGE) setDraft(rebase(draft, seen, product));
  }
  const [asked, setAsked] = useState<Asked>();
  const [problem, setProblem] = useState<string>();
  const save = useMutation<MyProductDetail, ApiError, Asked>({
    mutationFn: ({ requestId, change }) => changeProduct(id, requestId, change),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    // 답을 못 받았어도 저장됐을 수 있어 늘 새로 읽는다.
    onSettled: () => {
      queries.invalidateQueries({
        queryKey: myProductsQuery.queryKey,
        exact: true,
      });
      queries.invalidateQueries({ queryKey: PRODUCTS_KEY });
    },
  });
  const unknown = !!save.error && UNKNOWN.includes(save.error.code);
  const moved =
    save.data && asked ? movedMeanwhile(asked.change, save.data) : [];
  const step = !product
    ? "loading"
    : moved.length
      ? "moved"
      : asked
        ? "ask"
        : "write";
  const { title, press } = useStepPress(step);

  useLayoutEffect(() => {
    const box = dialog.current;
    box?.showModal();
    // 닫고 나서 사라져야 초점이 누른 버튼으로 돌아간다.
    return () => box?.close();
  }, []);

  const ask = (seen: MyProductDetail) => {
    const change = changeFrom(seen, draft);
    save.reset();
    setProblem(change ? undefined : "바꾼 것이 없어요.");
    if (change) setAsked({ requestId: crypto.randomUUID(), change });
  };

  const send = (sent: Asked) =>
    save.mutate(sent, {
      onSuccess: (changed) => {
        if (!movedMeanwhile(sent.change, changed).length) onClose();
      },
      onError: ({ code, message }) => {
        if (UNKNOWN.includes(code)) return;
        setProblem(REFUSED[code] ?? message);
        setAsked(undefined);
        refetch();
      },
    });

  return (
    <dialog
      ref={dialog}
      aria-labelledby="change-title"
      onCancel={(event) => {
        if (save.isPending) event.preventDefault();
      }}
      onClose={({ currentTarget }) => {
        if (currentTarget.open) return;
        // 브라우저는 Esc를 거듭 누르면 막아도 닫는다. 결과를 못 보고 지나가지 않게 다시 연다.
        if (save.isPending) currentTarget.showModal();
        else onClose();
      }}
      onClick={({ target, currentTarget }) => {
        // 적은 것이 있으면 창 밖을 잘못 눌러도 사라지지 않게 한다.
        if (target === currentTarget && draft === NO_CHANGE) press(onClose)();
      }}
      className={`${SHEET} md:max-w-120`}
    >
      <div className={SHEET_BODY}>
        <SheetHeader
          id="change-title"
          title={TITLE[step]}
          heading={title}
          onClose={press(onClose)}
          busy={save.isPending}
        />
        {!product ? (
          <Notice onRetry={error ? () => refetch() : undefined}>
            {error ? error.message : "불러오는 중"}
          </Notice>
        ) : moved.length ? (
          <>
            <Summary
              name={name}
              facts={moved.map(({ name, typed, now }) => ({
                label: name,
                value: `${comma(typed)}개로 적었고, 지금 ${comma(now)}개예요`,
              }))}
            />
            <Foot guide="그사이 팔린 것은 빼고, 늘리거나 줄인 만큼만 바꿨어요.">
              <Button onClick={press(onClose)} className="min-h-14 grow">
                닫기
              </Button>
            </Foot>
          </>
        ) : asked ? (
          <>
            <Summary name={name} facts={factsOf(asked.change, product)} />
            <Foot
              guide="이미 산 주문의 금액은 그대로예요."
              problem={
                unknown
                  ? "저장됐는지 확인하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요. 두 번 바뀌지는 않아요."
                  : undefined
              }
            >
              <Button
                tone="plain"
                disabled={save.isPending}
                onClick={press(unknown ? onClose : () => setAsked(undefined))}
                className="min-h-14 px-4!"
              >
                {unknown ? "닫기" : "다시 적기"}
              </Button>
              <Button
                disabled={save.isPending}
                onClick={press(() => send(asked))}
                className="min-h-14 grow px-3!"
              >
                {save.isPending
                  ? "저장하는 중"
                  : unknown
                    ? "다시 저장하기"
                    : "바꾸기"}
              </Button>
            </Foot>
          </>
        ) : (
          <ChangeForm
            name={name}
            product={product}
            draft={draft}
            problem={problem}
            onDraft={(changed) => {
              setDraft(changed);
              setProblem(undefined);
            }}
            onSubmit={press(() => ask(product))}
          />
        )}
      </div>
    </dialog>
  );
}

function ChangeForm({
  name,
  product: { price, priceLocked, options },
  draft,
  problem,
  onDraft,
  onSubmit,
}: {
  name: string;
  product: MyProductDetail;
  draft: ChangeDraft;
  problem: string | undefined;
  onDraft: (draft: ChangeDraft) => void;
  onSubmit: () => void;
}) {
  const written = priceLocked ? String(price) : (draft.price ?? String(price));
  const amount = Number(written);
  return (
    <form
      className="contents"
      onWheel={keepNumber}
      onSubmit={(event: FormEvent) => {
        event.preventDefault();
        onSubmit();
      }}
    >
      <div className={`${SHEET_SCROLL} grid content-start gap-5`}>
        <p className="text-title-16 font-extrabold break-keep wrap-anywhere">
          {name}
        </p>
        <Field
          label="가격 (원)"
          hint={
            priceLocked
              ? "방송에서 팔고 있어 가격은 방송이 끝나고 5분 뒤에 바꿀 수 있어요. 재고는 지금도 바꿀 수 있어요."
              : `지금 ${won(price)}${Number.isInteger(amount) && amount > 0 && amount !== price ? `, 바꿀 가격 ${wonInWords(amount)}` : ""}`
          }
        >
          <input
            type="number"
            inputMode="numeric"
            required
            min={100}
            max={10_000_000}
            disabled={priceLocked}
            value={written}
            onChange={({ target }) =>
              onDraft({ ...draft, price: target.value })
            }
            className={`${INPUT} disabled:bg-gray-100 disabled:text-gray-500`}
          />
        </Field>
        <div className="grid grid-cols-2 gap-x-3 gap-y-5">
          {options.map((option) => (
            <Field
              key={option.id}
              label={optionName(option) ?? "재고 (개)"}
              hint={`지금 ${comma(option.stock)}개`}
            >
              <input
                type="number"
                inputMode="numeric"
                required
                min={0}
                // 주문이 취소되면 10만 개를 넘을 수 있다. 그 재고를 손대지 않아도 가격을 바꿀 수 있게 한다.
                max={Math.max(MOST_STOCK, option.stock)}
                value={draft.stocks[option.id] ?? String(option.stock)}
                onChange={({ target }) =>
                  onDraft({
                    ...draft,
                    stocks: { ...draft.stocks, [option.id]: target.value },
                  })
                }
                className={INPUT}
              />
            </Field>
          ))}
        </div>
      </div>
      <Foot
        guide="재고를 0으로 적으면 품절로 보여요. 이름과 상품 정보는 고칠 수 없어요."
        problem={problem}
      >
        <Button type="submit" className="min-h-14 grow">
          바꿀 것 확인하기
        </Button>
      </Foot>
    </form>
  );
}

function Summary({ name, facts }: { name: string; facts: Fact[] }) {
  return (
    <section aria-label="바뀌는 것" tabIndex={0} className={SHEET_SCROLL}>
      <p className="mb-3 text-title-16 font-extrabold break-keep wrap-anywhere">
        {name}
      </p>
      <FactTable facts={facts} />
    </section>
  );
}

function Foot({
  guide,
  problem,
  children,
}: {
  guide: string;
  problem?: string;
  children: ReactNode;
}) {
  return (
    <>
      <div className="min-h-13 shrink-0 border-t border-gray-200 px-4 pt-3 text-body-14 break-keep text-gray-500 md:px-6">
        {problem ? <FieldError>{problem}</FieldError> : guide}
      </div>
      <div className="mt-3 flex shrink-0 gap-2 px-4 md:px-6">{children}</div>
    </>
  );
}

/** 무엇이 얼마에서 얼마로 바뀌는지. */
const factsOf = (
  { price, stocks }: ProductChange,
  { options }: MyProductDetail,
): Fact[] => [
  ...(price
    ? [
        {
          label: "가격",
          value: `${won(price.from)}에서 ${won(price.to)}으로\n${wonInWords(price.to)}`,
        },
      ]
    : []),
  ...stocks.map(({ optionId, from, to }) => {
    const option = options.find(({ id }) => id === optionId);
    return {
      label: (option && optionName(option)) ?? "재고",
      value: `${comma(from)}개에서 ${to ? `${comma(to)}개로` : "품절로"}`,
    };
  }),
];
