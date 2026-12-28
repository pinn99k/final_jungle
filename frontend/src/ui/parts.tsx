import type { ButtonHTMLAttributes, ReactNode } from "react";
import { Link, type LinkProps } from "react-router";

/** 키보드로 고른 곳에 두르는 테두리. 누르는 것에는 모두 붙인다. */
export const FOCUS =
  "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gray-900 dark:focus-visible:outline-dark-text";

/** 밝은 화면의 본문 폭과 여백. */
export const PAGE =
  "mx-auto w-full max-w-300 px-4 pt-4 pb-16 md:px-8 md:pt-6 md:pb-24";

/** 상품이나 방송 카드를 늘어놓는 격자. */
export const CARD_GRID =
  "grid grid-cols-2 gap-x-3 gap-y-8 md:grid-cols-3 md:gap-x-4 md:gap-y-10 lg:grid-cols-4";

const BUTTON = `inline-flex min-h-11 items-center justify-center rounded-lg px-5 text-body-15 font-bold transition-colors disabled:border-transparent disabled:bg-gray-100 disabled:text-gray-400 dark:disabled:border-transparent dark:disabled:bg-dark-line dark:disabled:text-dark-muted ${FOCUS}`;
const TONE = {
  /** 한 화면에 하나만 쓴다. */
  primary:
    "bg-brand-600 text-white hover:bg-brand-600/90 active:bg-brand-600/80 dark:bg-brand-400 dark:text-dark-bg dark:hover:bg-brand-400/90 dark:active:bg-brand-400/80",
  danger: "bg-danger text-white hover:bg-danger/90 active:bg-danger/80",
  plain:
    "border border-gray-300 bg-white text-gray-900 hover:bg-gray-100 active:bg-gray-200 dark:border-dark-muted dark:bg-transparent dark:text-dark-text dark:hover:bg-dark-line",
  /** 어두운 화면에서 테두리 없이 두는 덜 중요한 버튼. */
  quiet:
    "text-dark-text hover:bg-dark-raised active:bg-dark-line disabled:bg-transparent!",
  /** 영상 위에 얹는 버튼. */
  overlay: "border border-dark-muted bg-black/70 text-white",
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
    <div className="mb-6 flex flex-wrap items-center justify-between gap-3">
      <h1 className="text-heading-24 font-bold break-keep wrap-anywhere md:text-heading-28">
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
    <div className="flex flex-col items-center gap-3 px-4 py-12 text-center text-body-15 text-gray-600 dark:text-dark-text">
      <p className="text-balance break-keep">{children}</p>
      {onRetry && (
        <Button tone="plain" onClick={onRetry}>
          다시 불러오기
        </Button>
      )}
      {action}
    </div>
  );
}

/** 불러오는 동안 들어올 내용과 같은 크기로 자리를 잡아 두는 칸. */
export function Skeleton({ className = "" }: { className?: string }) {
  return (
    <span
      aria-hidden
      className={`block animate-pulse rounded-lg bg-gray-100 motion-reduce:animate-none dark:bg-dark-raised ${className}`}
    />
  );
}

/** 찾는 것이 없는 주소로 왔을 때. 막다른 곳이 되지 않게 나갈 길을 준다. */
export function Missing({ children }: { children: ReactNode }) {
  return (
    <Notice action={<LinkButton to="/">첫 화면으로</LinkButton>}>
      {children}
    </Notice>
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
    <p className="mb-3 border border-dashed border-gray-400 p-4 text-body-14 text-gray-500 dark:border-dark-line dark:text-dark-muted">
      <b className="block">{flow}</b>
      {children}
    </p>
  );
}
