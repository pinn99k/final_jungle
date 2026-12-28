import {
  type MouseEvent,
  type ReactNode,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import type { BroadcastProduct } from "../api/broadcasts";
import type { Order } from "../api/orders";
import { useFromHere } from "../auth/useFromHere";
import { OptionPicker } from "../products/OptionPicker";
import {
  findOption,
  optionName,
  pickedAtFirst,
  unpicked,
} from "../products/optionChoice";
import { ProductFacts } from "../products/ProductFacts";
import { koreanTime, won } from "../ui/format";
import { CartIcon } from "../ui/icons";
import { Button, LinkButton } from "../ui/parts";
import { useDoublePress } from "../ui/useDoublePress";
import type { Step } from "./useOrder";

type Props = {
  step: Step;
  product: BroadcastProduct;
  /** 고른 조합. 아직 고르지 않았으면 null. */
  optionId: number | null;
  /** 이미 보냈고, 주문됐는지 아직 모른다. */
  asked: boolean;
  /** 파는 기업. */
  seller: string;
  /** '구매'를 누를 때 본 가격. 보낸 뒤에는 보낸 가격이다. */
  seenPrice: number;
  ordered: Order | undefined;
  onChoose: (optionId: number | null) => void;
  onAddToCart: (optionId: number) => void;
  onConfirm: () => void;
  /** 로그인하러 떠난다. */
  onLeave: () => void;
  onReload: () => void;
  onClose: () => void;
};

const TITLE: Record<Step, string> = {
  checking: "이 상품을 주문할까요?",
  choose: "어떤 것으로 주문할까요?",
  ask: "이 상품을 주문할까요?",
  login: "로그인하면 주문할 수 있어요",
  notBuyer: "소비자 계정으로만 살 수 있어요",
  memberChanged: "로그인한 계정이 바뀌었어요",
  priceChanged: "그사이 가격이 바뀌었어요",
  sending: "주문하는 중이에요",
  unknown: "주문됐는지 확인하지 못했어요",
  soldOut: "품절됐어요",
  optionSoldOut: "고른 것이 품절됐어요",
  closed: "이 방송에서는 이제 살 수 없어요",
  unavailable: "지금은 살 수 없어요",
  canceled: "이미 취소한 주문이에요",
  done: "주문했어요",
};

/** 보내기 전이면 색과 크기를 바꿀 수 있는 단계. */
const CHOOSING: Step[] = [
  "checking",
  "login",
  "choose",
  "ask",
  "priceChanged",
  "optionSoldOut",
];

/**
 * 방송 위에서 상품을 자세히 보고 사는 창(#218). 휴대폰에서는 아래에서 올라오고, 영상이 보이게 화면을 다 덮지 않는다. 길면
 * 상품만 스크롤되고 버튼은 늘 보인다.
 */
export function OrderSheet({
  step,
  product,
  optionId,
  asked,
  seller,
  seenPrice,
  ordered,
  onChoose,
  onAddToCart,
  onConfirm,
  onLeave,
  onReload,
  onClose,
}: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useRef<HTMLHeadingElement>(null);
  const { changed, tooSoon } = useDoublePress();
  const before = useRef({ step, price: 0 });
  const option = product.options.find(({ id }) => id === optionId);
  // 다 고른 뒤에는 살 것을 그대로 보인다. 따로 기억하면 화면에 고른 것과 다른 것을 살 수 있다.
  const [halfPicked, setHalfPicked] = useState(() =>
    pickedAtFirst(product.options),
  );
  const picked = option ?? halfPicked;
  const choosing =
    CHOOSING.includes(step) && !asked && product.options.length > 1;
  const fromHere = useFromHere();

  useLayoutEffect(() => {
    const box = dialog.current;
    box?.showModal();
    // 닫고 나서 사라져야 초점이 '구매'로 돌아간다.
    return () => box?.close();
  }, []);

  const press = (act: () => void) => () => {
    if (!tooSoon()) act();
  };
  const sending = step === "sending";
  const price = ordered?.totalAmount ?? (asked ? seenPrice : product.price);

  // 다 그려진 뒤에 재면 그 사이에 누른 것이 지나간다. 그래서 화면에 나타나기 전에 잰다.
  useLayoutEffect(() => {
    // 색과 크기를 다 골라서 켜진 버튼은 바로 눌리게 둔다. 손님이 보고 고른 것이라 잘못 이어 누른 것이 아니다.
    const last = before.current;
    const justPicked =
      ["choose", "optionSoldOut"].includes(last.step) && last.price === price;
    if (!justPicked) changed();
    before.current = { step, price };
    // 바뀐 것을 읽어 주고, 누르던 Enter가 새 버튼에 이어지지 않게 한다. 색과 크기를 고르는 중이면 이어서 고르게 둔다.
    // 고른 것이 그사이 팔려 막힌 칸에서는 키보드로 옮겨 갈 수 없다.
    const at = document.activeElement;
    if (!(at instanceof HTMLInputElement) || at.disabled)
      title.current?.focus();
  }, [step, price, changed]);

  return (
    <dialog
      ref={dialog}
      aria-labelledby="order-title"
      aria-describedby="order-guide"
      onCancel={(event) => {
        if (sending) event.preventDefault();
      }}
      onClose={({ currentTarget }) => {
        if (currentTarget.open) return;
        // 브라우저는 Esc를 거듭 누르면 막아도 닫는다. 결과를 못 보고 지나가지 않게 다시 연다.
        if (sending) currentTarget.showModal();
        else onClose();
      }}
      onClick={({ target, currentTarget }) => {
        if (target === currentTarget && !sending) press(onClose)();
      }}
      className="mt-auto max-h-none w-full max-w-none rounded-t-xl bg-dark-panel text-dark-text shadow-float transition-transform duration-200 backdrop:bg-black/60 motion-reduce:transition-none md:m-auto md:max-w-120 md:rounded-xl starting:translate-y-6"
    >
      <div className="flex max-h-[max(66dvh,min(100dvh,24rem))] flex-col md:max-h-[max(85dvh,min(100dvh,24rem))] pt-5 pb-[max(1.25rem,env(safe-area-inset-bottom))]">
        <h2
          ref={title}
          id="order-title"
          tabIndex={-1}
          className="px-6 text-heading-20 font-bold break-keep outline-none"
        >
          {TITLE[step]}
        </h2>
        <section
          aria-label="상품 상세"
          // 마우스 없이도 스크롤할 수 있어야 한다.
          tabIndex={0}
          className="mt-4 min-h-0 overflow-y-auto overscroll-contain px-6 pb-4 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-dark-text"
        >
          <div className="grid grid-cols-[2fr_3fr] gap-x-4 gap-y-4">
            <img
              src={product.imageUrl}
              alt={product.name}
              className="aspect-square w-full rounded-lg bg-dark-placeholder object-cover md:row-span-2"
            />
            <div className="min-w-0">
              <p className="text-body-14 text-dark-muted">{seller}</p>
              <p className="mt-1 text-title-16 wrap-anywhere">{product.name}</p>
              {!choosing && option && (
                <p className="text-body-14 text-dark-muted">
                  {optionName(option)}
                </p>
              )}
              <b className="mt-1 block text-heading-20 font-extrabold tabular-nums">
                {won(price)}
              </b>
            </div>
            {choosing && (
              <div className="grid gap-4 max-md:col-span-2">
                <OptionPicker
                  options={product.options}
                  picked={picked}
                  onPick={(next) => {
                    setHalfPicked(next);
                    onChoose(findOption(product.options, next)?.id ?? null);
                  }}
                />
              </div>
            )}
            <ProductFacts
              product={product}
              // 고르는 칸이 오른쪽을 채우면 사진 아래의 좁은 자리로 밀린다.
              className={`content-start gap-x-3 gap-y-2 text-body-14 ${product.options.length > 1 ? "col-span-2" : "max-md:col-span-2"}`}
            />
          </div>
        </section>
        {/* 안내가 바뀌어도 버튼이 움직이지 않게 두 줄 자리를 비워 둔다. */}
        <p
          id="order-guide"
          aria-live="polite"
          className="min-h-14 border-t border-dark-line px-6 pt-3 text-body-14 break-keep text-dark-muted"
        >
          {step === "choose"
            ? `${unpicked(product.options, picked)} 고르면 주문할 수 있어요.`
            : guide(step, product, seenPrice, ordered)}
        </p>
        <div className="mt-3 flex gap-2 px-6">
          <Button
            tone="plain"
            disabled={sending}
            onClick={press(onClose)}
            className={`min-h-14 basis-0 px-3! break-keep ${step === "done" ? "grow-2" : "grow"}`}
          >
            {step === "done" ? "방송 계속 보기" : "닫기"}
          </Button>
          {/* 고를 것이 없는 상품은 목록에서 바로 담는다. */}
          {["choose", "ask", "priceChanged", "optionSoldOut"].includes(step) &&
            product.options.length > 1 && (
              <Button
                tone="plain"
                title="장바구니 담기"
                aria-label="장바구니 담기"
                disabled={!option?.stock}
                onClick={press(() => option && onAddToCart(option.id))}
                className="min-h-14 w-14 px-0!"
              >
                <CartIcon />
              </Button>
            )}
          <Main
            step={step}
            price={price}
            stale={step === "priceChanged" && product.price === seenPrice}
            onConfirm={press(onConfirm)}
            onReload={press(onReload)}
            onRefresh={press(() => location.reload())}
            onOrders={(event) => {
              if (tooSoon()) event.preventDefault();
            }}
            login={
              <LinkButton
                to="/login"
                state={fromHere}
                tone="primary"
                onClick={onLeave}
                className={MAIN}
              >
                로그인
              </LinkButton>
            }
          />
        </div>
      </div>
    </dialog>
  );
}

const MAIN = "min-h-14 grow-2 basis-0 break-keep tabular-nums";

/** 이 단계에서 할 일 하나. 할 일이 없으면 닫기만 남는다. */
function Main({
  step,
  price,
  stale,
  onConfirm,
  onReload,
  onRefresh,
  onOrders,
  login,
}: {
  step: Step;
  price: number;
  /** 가격이 바뀌었다는 답만 받고 새 가격은 읽지 못했다. */
  stale: boolean;
  onConfirm: () => void;
  onReload: () => void;
  /** 화면을 새로 연다. */
  onRefresh: () => void;
  /** 내 주문을 새 탭으로 연다. 방금 바뀐 버튼이면 막는다. */
  onOrders: (event: MouseEvent) => void;
  login: ReactNode;
}) {
  if (
    ["soldOut", "closed", "unavailable", "canceled", "notBuyer"].includes(step)
  ) {
    return null;
  }
  if (step === "done") {
    return (
      <LinkButton
        to="/orders"
        // 보던 방송이 끊기지 않게 새 창으로 연다.
        target="_blank"
        tone="primary"
        onClick={onOrders}
        className={MAIN}
      >
        내 주문 보기
      </LinkButton>
    );
  }
  if (step === "login") return login;
  if (step === "memberChanged") {
    return (
      <Button onClick={onRefresh} className={MAIN}>
        새로 고치기
      </Button>
    );
  }
  if (stale) {
    return (
      <Button onClick={onReload} className={MAIN}>
        가격 다시 불러오기
      </Button>
    );
  }
  const label = {
    sending: "주문하는 중",
    unknown: "다시 시도하기",
    priceChanged: `${won(price)}에 주문하기`,
  }[step as string];
  return (
    <Button
      disabled={["sending", "checking", "choose", "optionSoldOut"].includes(
        step,
      )}
      onClick={onConfirm}
      className={MAIN}
    >
      {label ?? `${won(price)} 주문하기`}
    </Button>
  );
}

function guide(
  step: Step,
  { price }: BroadcastProduct,
  seenPrice: number,
  ordered: Order | undefined,
) {
  switch (step) {
    case "checking":
    case "ask":
      return "누르면 바로 주문돼요. 산 뒤에도 내 주문에서 취소할 수 있어요.";
    case "login":
      return "로그인하면 이 방송과 고른 상품으로 돌아와요.";
    case "notBuyer":
      return "쇼호스트, 기업, 운영자 계정으로는 주문할 수 없어요.";
    case "memberChanged":
      return "다른 탭에서 계정이 바뀌어 주문을 보내지 않았어요. 새로 고치면 지금 계정으로 볼 수 있어요.";
    case "priceChanged":
      return price === seenPrice
        ? "주문하지 않았어요. 새 가격을 불러오지 못했으니 다시 불러와 주세요."
        : `주문하지 않았어요. ${won(seenPrice)}에서 ${won(price)}으로 바뀌었어요.`;
    case "sending":
      return "잠시만 기다려 주세요.";
    case "unknown":
      return "인터넷이 끊겼거나 답이 늦어요. 다시 눌러도 주문은 한 번만 돼요.";
    case "soldOut":
      return "주문하지 않았어요. 이 방송의 다른 상품을 둘러보세요.";
    case "optionSoldOut":
      return "주문하지 않았어요. 다른 것을 골라 주세요.";
    case "closed":
      return "주문하지 않았어요. 방송이 끝나고 5분까지만 주문을 받아요.";
    case "unavailable":
      return "주문하지 않았어요. 상품이나 방송이 그사이 바뀌었어요.";
    case "canceled":
      return "내 주문에서 취소했어요. 다시 사려면 창을 닫고 '구매'를 눌러 주세요.";
    case "done":
      return (
        ordered &&
        `${koreanTime(ordered.orderedAt)}에 주문했어요. 내 주문에서 취소할 수 있어요.`
      );
  }
}
