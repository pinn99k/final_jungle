import { ChangeSignal } from "../ui/ChangeSignal";
import {
  type MouseEvent,
  type ReactNode,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import {
  AddressText,
  DeliveryLoading,
  DeliveryPicker,
} from "../address/DeliveryPicker";
import { useAddresses } from "../address/useAddresses";
import { deliveryOf, useChoice } from "../address/useChoice";
import type { Address, Delivery } from "../api/addresses";
import type { BroadcastProduct } from "../api/broadcasts";
import type { Order } from "../api/orders";
import { GuestDialog } from "../auth/GuestDialog";
import { useMember } from "../auth/member";
import { useFromHere } from "../auth/useFromHere";
import { payGuide } from "../payment/payGuide";
import { OptionPicker } from "../products/OptionPicker";
import {
  findOption,
  optionName,
  pickedAtFirst,
  unpicked,
} from "../products/optionChoice";
import { productName } from "../products/productCopy";
import {
  SheetHeader,
  SHEET,
  SHEET_BESIDE_VIDEO,
  SHEET_BODY,
  SHEET_SCROLL,
} from "../products/SheetHeader";
import { ProductFacts } from "../products/ProductFacts";
import { koreanTime, won } from "../ui/format";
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
  /** 거절된 까닭. */
  problem: string | undefined;
  /** 고른 배송지와 확인한 버전. 아직 고른 적이 없으면 undefined. */
  chosen: Delivery | undefined;
  /** 보낸 받는 곳. 보내지 않았으면 undefined. */
  sentDelivery: Delivery | undefined;
  onChoose: (optionId: number | null) => void;
  onChooseAddress: (delivery: Delivery) => void;
  onConfirm: (delivery?: Delivery) => void;
  /** 로그인하거나 임시 계정을 시작하느라 화면을 새로 열기 직전. */
  onLeave: () => void;
  onReload: () => void;
  onClose: () => void;
};

const TITLE: Record<Step, string> = {
  checking: "이 상품을 주문할까요?",
  choose: "어떤 것으로 주문할까요?",
  ask: "이 상품을 주문할까요?",
  login: "시작하면 주문할 수 있어요",
  notBuyer: "소비자 계정으로만 살 수 있어요",
  memberChanged: "로그인한 계정이 바뀌었어요",
  priceChanged: "그사이 가격이 바뀌었어요",
  addressChanged: "받는 곳이 바뀌었어요",
  already: "이미 보낸 주문이 있어요",
  sending: "주문하는 중이에요",
  unknown: "주문됐는지 확인하지 못했어요",
  soldOut: "품절됐어요",
  optionSoldOut: "고른 것이 품절됐어요",
  closed: "이 방송에서는 이제 살 수 없어요",
  unavailable: "지금은 살 수 없어요",
  unpaid: "결제하지 않았어요",
  cannotPay: "지금은 결제할 수 없어요",
  canceled: "이미 취소한 주문이에요",
  done: "결제했어요",
};

/** 보내기 전이면 색과 크기를 바꿀 수 있는 단계. */
const CHOOSING: Step[] = [
  "checking",
  "login",
  "choose",
  "ask",
  "priceChanged",
  "optionSoldOut",
  "unpaid",
  "addressChanged",
];

/** 받는 곳을 보이고 고를 수 있는 단계. */
const DELIVERING: Step[] = [
  "choose",
  "ask",
  "priceChanged",
  "optionSoldOut",
  "unpaid",
  "addressChanged",
  "cannotPay",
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
  problem,
  chosen,
  sentDelivery,
  onChoose,
  onChooseAddress,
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
  const member = useMember();
  const buyerId = member?.role === "BUYER" ? member.id : null;
  const delivery = useAddresses(buyerId);
  const { selected, isGone, isChanged } = useChoice(
    delivery.addresses,
    chosen,
    onChooseAddress,
  );
  const [form, setForm] = useState<"add" | Address>();
  const [starting, setStarting] = useState(false);
  const fromHere = useFromHere();
  /**
   * 이 화면이 아는 사람이 보통 회원이다. 로그인이 풀렸으면 로그인으로 보낸다. 임시 계정을 권하면 모르고 자기 계정 대신 그것으로 산다(#485).
   */
  const signedUp = !!member && !member.expiresAt;
  /**
   * 창이 보이는 단계. 임시 계정은 받는 곳을 읽다가 로그인이 풀린 것을 먼저 알 수 있는데, 다시 로그인할 방법이 없어 로그인하지 않은 단계로 보인다. 답을 모르는
   * 주문은 새 주문으로 바꾸지 않는다.
   */
  const view: Step =
    !!member?.expiresAt &&
    delivery.lost === "UNAUTHORIZED" &&
    DELIVERING.includes(step) &&
    !asked
      ? "login"
      : step;
  const choosing =
    CHOOSING.includes(view) && !asked && product.options.length > 1;
  const delivering = DELIVERING.includes(view) && !asked && buyerId !== null;
  /** 받는 곳이 있어야 보낼 수 있다. 답을 모르는 주문은 처음 보낸 곳으로 다시 묻는다. */
  const needsAddress =
    delivering &&
    (!selected || !!form || isChanged || delivery.lost !== undefined);
  /** 받는 곳이 화면 밖이어도 까닭을 알 수 있게 버튼 위에 적는다. */
  const unconfirmed = delivering && !form && isChanged;
  const sentTo = delivery.addresses?.find(
    ({ id, version }) =>
      id === sentDelivery?.addressId && version === sentDelivery.version,
  );
  // 눈앞에서 받는 곳이 바뀌면 이어 누른 것을 막는다.
  useLayoutEffect(changed, [changed, selected?.id, selected?.version]);

  useLayoutEffect(() => {
    const box = dialog.current;
    box?.showModal();
    // 닫고 나서 사라져야 초점이 '구매'로 돌아간다.
    return () => box?.close();
  }, []);

  const press = (act: () => void) => () => {
    if (!tooSoon()) act();
  };
  const sending = view === "sending";
  const price = ordered?.totalAmount ?? (asked ? seenPrice : product.price);

  // 다 그려진 뒤에 재면 그 사이에 누른 것이 지나간다. 그래서 화면에 나타나기 전에 잰다.
  useLayoutEffect(() => {
    // 색과 크기를 다 골라서 켜진 버튼은 바로 눌리게 둔다. 손님이 보고 고른 것이라 잘못 이어 누른 것이 아니다.
    const last = before.current;
    const justPicked =
      ["choose", "optionSoldOut"].includes(last.step) && last.price === price;
    if (!justPicked) changed();
    before.current = { step: view, price };
    // 바뀐 것을 읽어 주고, 누르던 Enter가 새 버튼에 이어지지 않게 한다. 색과 크기를 고르는 중이면 이어서 고르게 둔다.
    // 고른 것이 그사이 팔려 막힌 칸에서는 키보드로 옮겨 갈 수 없다.
    const at = document.activeElement;
    if (!(at instanceof HTMLInputElement) || at.disabled)
      title.current?.focus();
  }, [view, price, changed]);

  return (
    <dialog
      ref={dialog}
      data-step={view}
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
      className={`${SHEET} md:max-w-144 ${SHEET_BESIDE_VIDEO}`}
    >
      <div className={`${SHEET_BODY} xl:h-full xl:max-h-none`}>
        <SheetHeader
          id="order-title"
          title={
            view === "login" && signedUp
              ? "로그인하면 주문할 수 있어요"
              : TITLE[view]
          }
          heading={title}
          onClose={press(onClose)}
          busy={sending}
        />
        <section aria-label="상품 상세" tabIndex={0} className={SHEET_SCROLL}>
          <div className="grid gap-4 md:gap-5">
            <div className="order-product flex items-center gap-4 md:gap-5">
              <img
                src={product.imageUrl}
                alt={product.name}
                className="size-22 shrink-0 rounded-xl bg-gray-50 object-contain min-[370px]:size-26 md:size-32 xl:size-26"
              />
              <div className="min-w-0">
                <p className="text-caption-13 font-bold wrap-anywhere photo-label md:text-body-14">
                  {seller}
                </p>
                <p className="mt-1 text-title-16 font-extrabold break-keep wrap-anywhere md:text-heading-20">
                  {productName(product.name, seller)}
                </p>
                {!choosing && option && optionName(option) && (
                  <p className="mt-1 text-body-14 font-bold wrap-anywhere photo-label">
                    {optionName(option)}
                  </p>
                )}
                <b className="mt-1 block text-heading-24 font-extrabold tabular-nums md:text-heading-28">
                  <ChangeSignal value={price}>{won(price)}</ChangeSignal>
                </b>
              </div>
            </div>
            {choosing && (
              <div className="grid gap-5 border-t border-gray-200 pt-5">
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
            {delivering && (
              <div className="border-t border-gray-200 pt-5">
                {delivery.lost ? (
                  <Lost lost={delivery.lost} onLeave={onLeave} />
                ) : delivery.addresses ? (
                  <DeliveryPicker
                    memberId={buyerId}
                    addresses={delivery.addresses}
                    selected={selected}
                    isGone={isGone}
                    isChanged={isChanged}
                    form={form}
                    onForm={setForm}
                    onChoose={onChooseAddress}
                  />
                ) : (
                  <DeliveryLoading
                    error={delivery.error}
                    onRetry={delivery.refetch}
                  />
                )}
              </div>
            )}
            {view === "unknown" && (
              <div className="border-t border-gray-200 pt-5">
                {sentTo ? (
                  <AddressText address={sentTo} />
                ) : (
                  <p className="text-body-14 break-keep text-gray-500">
                    처음 보낸 받는 곳으로 확인해요.
                  </p>
                )}
              </div>
            )}
            <ProductFacts
              product={product}
              className="gap-x-3 gap-y-2 rounded-xl bg-gray-50 p-4 text-body-14"
            />
          </div>
        </section>
        {/* 안내가 바뀌어도 버튼이 움직이지 않게 두 줄 자리를 비워 둔다. */}
        <p
          id="order-guide"
          aria-live="polite"
          className={`min-h-13 shrink-0 border-t border-gray-200 px-4 pt-3 text-body-14 font-medium break-keep md:px-6 ${unconfirmed || ["unknown", "priceChanged", "soldOut", "optionSoldOut", "memberChanged", "closed", "unavailable", "unpaid", "cannotPay", "addressChanged"].includes(view) ? "text-danger" : view === "done" ? "text-success" : "text-gray-500"}`}
        >
          {view === "ask" && option && optionName(option) && (
            <b className="block truncate text-gray-900">
              {optionName(option)} · {won(price)}
            </b>
          )}
          {view === "choose"
            ? `${unpicked(product.options, picked)} 고르면 주문할 수 있어요.`
            : unconfirmed
              ? "받는 곳이 바뀌었어요. 확인해야 주문할 수 있어요."
              : needsAddress && view === "ask"
                ? "받는 곳을 저장하거나 고르면 주문할 수 있어요."
                : view === "login" && signedUp
                  ? "로그인하면 이 방송과 고른 상품으로 돌아와요."
                  : guide(view, product, seenPrice, ordered, problem)}
        </p>
        <div className="mt-3 flex shrink-0 gap-2 px-4 md:px-6">
          <Button
            tone="plain"
            disabled={sending}
            onClick={press(onClose)}
            className={`min-h-12 basis-0 px-3! break-keep md:min-h-14 ${view === "done" ? "grow-2" : "grow"}`}
          >
            {view === "done" ? "방송 계속 보기" : "닫기"}
          </Button>
          <Main
            step={view}
            price={price}
            stale={view === "priceChanged" && product.price === seenPrice}
            blocked={needsAddress}
            onConfirm={press(() => onConfirm(selected && deliveryOf(selected)))}
            onReload={press(onReload)}
            onRefresh={press(() => location.reload())}
            onOrders={(event) => {
              if (tooSoon()) event.preventDefault();
            }}
            login={
              signedUp ? (
                <LinkButton
                  to="/login"
                  state={fromHere}
                  tone="primary"
                  onClick={onLeave}
                  className={MAIN}
                >
                  로그인
                </LinkButton>
              ) : (
                <Button
                  onClick={press(() => {
                    // 로그인 링크처럼 고르던 것을 먼저 남긴다. 새로 연 화면에서 이 창이 이어서 열린다.
                    onLeave();
                    setStarting(true);
                  })}
                  className={MAIN}
                >
                  바로 구매하기
                </Button>
              )
            }
          />
        </div>
      </div>
      {starting && view === "login" && !signedUp && (
        <GuestDialog onClose={() => setStarting(false)} />
      )}
    </dialog>
  );
}

const MAIN =
  "min-h-12 grow-2 basis-0 px-3! md:min-h-14 break-keep tabular-nums";

/** 이 단계에서 할 일 하나. 할 일이 없으면 닫기만 남는다. */
function Main({
  step,
  price,
  stale,
  blocked,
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
  /** 받는 곳이 없어 보낼 수 없다. */
  blocked: boolean;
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
  if (step === "done" || step === "already") {
    return (
      <LinkButton
        to="/orders"
        // 보던 방송이 끊기지 않게 새 창으로 연다.
        target="_blank"
        rel="noopener"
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
    priceChanged: `${won(price)}에 결제하기`,
  }[step as string];
  return (
    <Button
      disabled={
        blocked ||
        ["sending", "checking", "choose", "optionSoldOut"].includes(step)
      }
      onClick={onConfirm}
      className={MAIN}
    >
      {label ?? `${won(price)} 결제하기`}
    </Button>
  );
}

function guide(
  step: Step,
  { price }: BroadcastProduct,
  seenPrice: number,
  ordered: Order | undefined,
  problem: string | undefined,
) {
  switch (step) {
    case "checking":
    case "ask":
      return payGuide();
    case "login":
      return "가입 없이 살 수 있어요. 이 방송과 고른 상품으로 돌아와요.";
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
    case "addressChanged":
      return "주문하지 않았어요. 받는 곳을 확인하고 다시 눌러 주세요.";
    case "already":
      return "다른 창에서 같은 주문을 보냈어요. 내 주문에서 확인해 주세요.";
    case "soldOut":
      return "주문하지 않았어요. 이 방송의 다른 상품을 둘러보세요.";
    case "optionSoldOut":
      return "주문하지 않았어요. 다른 것을 골라 주세요.";
    case "closed":
      return "주문하지 않았어요. 방송이 끝나고 5분까지만 주문을 받아요.";
    case "unavailable":
      return "주문하지 않았어요. 상품이나 방송이 그사이 바뀌었어요.";
    case "unpaid":
      return `주문하지 않았어요. ${problem}`;
    case "cannotPay":
      return "주문하지 않았어요. 잠시 뒤 다시 눌러 주세요.";
    case "canceled":
      return "내 주문에서 취소했어요. 다시 사려면 창을 닫고 '구매'를 눌러 주세요.";
    case "done":
      return (
        ordered &&
        `${koreanTime(ordered.orderedAt)}에 주문했어요. 내 주문에서 취소할 수 있어요.`
      );
  }
}

/** 다른 탭에서 계정이 바뀌었거나 로그인이 풀려 받는 곳을 숨겼다. */
function Lost({
  lost,
  onLeave,
}: {
  lost: "UNAUTHORIZED" | "FORBIDDEN";
  onLeave: () => void;
}) {
  const fromHere = useFromHere();
  return (
    <div role="alert" className="grid gap-2 text-body-14 break-keep">
      {lost === "UNAUTHORIZED" ? (
        <>
          <p>로그인이 풀렸어요.</p>
          <LinkButton to="/login" state={fromHere} onClick={onLeave}>
            다시 로그인
          </LinkButton>
        </>
      ) : (
        <>
          <p>로그인한 계정이 바뀌었어요.</p>
          <Button tone="plain" onClick={() => location.reload()}>
            새로 고치기
          </Button>
        </>
      )}
    </div>
  );
}
