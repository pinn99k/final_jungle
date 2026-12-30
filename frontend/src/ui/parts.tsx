import type { ButtonHTMLAttributes, ReactNode } from "react";
import { Link, type LinkProps } from "react-router";
import storefront from "../broadcast/salgu.webp";

/** 키보드로 고른 곳에 두르는 테두리. 누르는 것에는 모두 붙인다. */
export const FOCUS =
  "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--focus)";

/** 상품이나 방송 카드를 늘어놓는 격자. */
export const CARD_GRID =
  "product-grid grid grid-cols-2 gap-x-3 gap-y-8 sm:grid-cols-3 md:gap-x-5 md:gap-y-10 lg:grid-cols-4 xl:grid-cols-5";

const BUTTON = `salgu-button inline-flex min-h-11 items-center justify-center rounded-xl px-5 text-center text-body-15 font-bold break-keep motion-safe:transition-colors disabled:cursor-not-allowed disabled:border-transparent disabled:bg-gray-100 disabled:text-gray-500 ${FOCUS}`;
const TONE = {
  /** 한 화면에 하나만 쓴다. */
  primary:
    "salgu-action bg-action text-action-ink hover:not-disabled:bg-action-strong",
  danger: "bg-danger text-white hover:bg-danger/90",
  plain: "border border-gray-300 bg-white text-gray-900 hover:bg-gray-100",
  /** 영상 위에 얹는 버튼. */
  overlay:
    "border border-white/80 bg-white/95 text-brand-600 hover:bg-brand-50",
};

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & {
  tone?: keyof typeof TONE;
};

export function Button({ tone = "primary", className, ...rest }: ButtonProps) {
  return (
    <button
      type="button"
      className={`${BUTTON} ${TONE[tone]} ${className ?? ""}`}
      {...rest}
    />
  );
}

type LinkButtonProps = LinkProps & { tone?: keyof typeof TONE };

/** 눌러서 주소가 바뀌면 Button이 아니라 이것을 쓴다. */
export function LinkButton({
  tone = "plain",
  className,
  ...rest
}: LinkButtonProps) {
  return (
    <Link className={`${BUTTON} ${TONE[tone]} ${className ?? ""}`} {...rest} />
  );
}

export function PageTitle({
  children,
  action,
}: {
  children: ReactNode;
  /** 제목 오른쪽에 두는, 이 화면에서 가장 중요한 버튼. */
  action?: ReactNode;
}) {
  return (
    <div className="page-heading mb-6 flex flex-wrap items-center justify-between gap-3">
      <h1
        // 버튼이 옆에 있든, 아랫줄로 내려가든, 없든 제목의 높이가 같게 버튼 높이에 맞춘다.
        className="flex min-h-11 items-center text-heading-24 font-extrabold break-keep wrap-anywhere md:text-heading-28"
      >
        {children}
      </h1>
      {action}
    </div>
  );
}

/** 불러오는 중, 비어 있음, 실패를 같은 모양으로 알린다. */
export function Notice({
  children,
  onRetry,
  action,
}: {
  children: ReactNode;
  onRetry?: () => void;
  /** 다음에 할 일 하나. */
  action?: ReactNode;
}) {
  return (
    <div className="page-notice flex flex-col items-center gap-4 px-4 py-12 text-center text-body-15 font-medium break-keep wrap-anywhere text-gray-500">
      <p role="status">{children}</p>
      {onRetry && (
        <Button tone="plain" onClick={onRetry}>
          다시 불러오기
        </Button>
      )}
      {action}
    </div>
  );
}

/** 찾는 것이 없는 주소로 왔을 때. 막다른 곳이 되지 않게 나갈 길을 준다. */
export function Missing({ children }: { children: ReactNode }) {
  return (
    <section className="missing-page mx-auto flex flex-col items-center justify-center gap-5 px-5 py-12 text-center break-keep">
      <img src={storefront} width="200" alt="" className="max-w-[52vw]" />
      <h1 className="text-heading-20 font-extrabold md:text-heading-24">
        {children}
      </h1>
      <LinkButton
        to="/"
        tone="primary"
        className="min-h-12 rounded-full! px-7!"
      >
        첫 화면으로
      </LinkButton>
    </section>
  );
}

/**
 * 아직 만들지 않은 자리. 플로우를 잡은 사람이 이것을 지우고 자기 화면을 넣는다. 만드는 사람끼리 보는 표시라
 * 배포한 화면에는 나오지 않는다.
 */
export function Todo({
  flow,
  children,
}: {
  flow: string;
  children: ReactNode;
}) {
  if (import.meta.env.PROD) return null;
  return (
    <p className="mb-3 border border-dashed border-gray-400 p-4 text-body-14 text-gray-500">
      <b className="block">{flow}</b>
      {children}
    </p>
  );
}
