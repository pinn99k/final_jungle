import "./onAirBars.css";

/** 소리가 나는 막대. 옆의 글자가 뜻을 전하고, 막대는 재생 중인지만 보인다. */
export function OnAirBars({ moving = true }: { moving?: boolean }) {
  return (
    <span aria-hidden className="demo-bars" data-moving={moving}>
      <i />
      <i />
      <i />
      <i />
    </span>
  );
}
