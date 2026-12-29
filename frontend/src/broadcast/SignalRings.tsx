/** 홈의 살구 TV와 영상이 없는 방송 화면에서 함께 쓰는 전파 무늬. */
export function SignalRings({ className }: { className: string }) {
  return (
    <svg
      className={className}
      viewBox="0 0 760 760"
      fill="none"
      aria-hidden="true"
    >
      <circle cx="380" cy="380" r="267" fill="currentColor" opacity=".38" />
      <circle
        cx="380"
        cy="380"
        r="302"
        stroke="currentColor"
        strokeWidth="2"
        opacity=".65"
      />
      <circle
        cx="380"
        cy="380"
        r="345"
        stroke="currentColor"
        strokeWidth="1.5"
        opacity=".45"
      />
    </svg>
  );
}
