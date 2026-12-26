import type { ButtonHTMLAttributes, ReactNode } from "react";
import { Link } from "react-router";

const BUTTON =
  "inline-flex min-h-11 items-center justify-center rounded-lg px-4 font-medium disabled:opacity-40";
const TONE = {
  primary: "bg-neutral-900 text-white",
  danger: "bg-danger text-white",
  plain: "border border-neutral-300 bg-white text-neutral-900",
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

export function LinkButton({ to, children }: { to: string; children: string }) {
  return (
    <Link to={to} className={`${BUTTON} ${TONE.plain}`}>
      {children}
    </Link>
  );
}

export function PageTitle({ children }: { children: ReactNode }) {
  return <h1 className="mb-4 text-xl font-bold">{children}</h1>;
}

/** 불러오는 중, 비어 있음, 실패를 같은 모양으로 알린다. */
export function Notice({
  children,
  onRetry,
}: {
  children: ReactNode;
  onRetry?: () => void;
}) {
  return (
    <div className="flex flex-col items-center gap-3 px-4 py-12 text-center text-neutral-600">
      <p>{children}</p>
      {onRetry && (
        <Button tone="plain" onClick={onRetry}>
          다시 불러오기
        </Button>
      )}
    </div>
  );
}

/** 아직 만들지 않은 자리. 플로우를 잡은 사람이 이것을 지우고 자기 화면을 넣는다. */
export function Todo({
  flow,
  children,
}: {
  flow: string;
  children: ReactNode;
}) {
  return (
    <p className="mb-3 rounded-lg border border-dashed border-neutral-400 p-4 text-sm text-neutral-600">
      <b className="block">{flow}</b>
      {children}
    </p>
  );
}
