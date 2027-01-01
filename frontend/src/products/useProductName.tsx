import { useLayoutEffect, useRef, useState } from "react";
import { FOCUS } from "../ui/parts";

export function useProductName(name: string) {
  const ref = useRef<HTMLSpanElement>(null);
  const [expanded, setExpanded] = useState(false);
  const [clipped, setClipped] = useState(false);
  useLayoutEffect(() => {
    const element = ref.current!;
    if (expanded) return;
    const measure = () =>
      setClipped(element.scrollHeight > element.clientHeight + 1);
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, [expanded, name]);
  const toggle = clipped && (
    <button
      type="button"
      aria-expanded={expanded}
      className={`min-h-11 text-caption-13 font-semibold text-gray-500 underline ${FOCUS}`}
      onClick={() => setExpanded(!expanded)}
    >
      상품명 {expanded ? "접기" : "펼치기"}
    </button>
  );
  return { ref, expanded, toggle };
}
