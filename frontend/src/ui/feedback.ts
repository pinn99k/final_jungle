export function allowsMotion() {
  return (
    typeof window !== "undefined" &&
    !window.matchMedia?.("(prefers-reduced-motion: reduce)").matches
  );
}
export function tapFeedback() {
  if (allowsMotion() && document.visibilityState === "visible")
    navigator.vibrate?.(12);
}
