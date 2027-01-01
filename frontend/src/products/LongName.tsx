import { useRef, useState, useLayoutEffect } from "react";
import { Link } from "react-router";
import { FOCUS } from "../ui/parts";

export function LongName({
  text,
  className,
  to,
}: {
  text: string;
  className: string;
  to: string;
}) {
  const box = useRef<HTMLSpanElement>(null);
  const [clipped, setClipped] = useState(false);
  const [open, expand] = useState(false);
  useLayoutEffect(() => {
    const label = box.current;
    if (!label || open) return;
    const measure = () =>
      setClipped(label.scrollHeight > label.clientHeight + 1);
    measure();
    if (typeof ResizeObserver === "undefined") {
      window.addEventListener("resize", measure);
      return () => window.removeEventListener("resize", measure);
    }
    const observer = new ResizeObserver(measure);
    observer.observe(label);
    return () => observer.disconnect();
  }, [text, open]);
  return (
    <span className="block min-w-0">
      <Link to={to} className={"block hover:underline " + FOCUS}>
        <span
          ref={box}
          className={className + (open ? " block" : " line-clamp-2")}
          title={text}
        >
          {text}
        </span>
      </Link>
      {clipped && (
        <button
          type="button"
          aria-expanded={open}
          onClick={() => expand(!open)}
          className={
            "relative z-[1] min-h-11 text-caption-13 font-bold text-brand-600 hover:underline " +
            FOCUS
          }
        >
          {open ? "이름 접기" : "상품명 전체 보기"}
        </button>
      )}
    </span>
  );
}
