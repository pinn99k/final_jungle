const outline = {
  viewBox: "0 0 24 24",
  fill: "none",
  stroke: "currentColor",
  strokeWidth: 1.8,
  strokeLinecap: "round",
  strokeLinejoin: "round",
  "aria-hidden": true,
} as const;

export function ChatIcon({ className = "size-5" }: { className?: string }) {
  return (
    <svg {...outline} className={className}>
      <path d="M6.5 18H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-7l-5.5 3.5V18Z" />
      <path d="M7.5 9h9m-9 4H13" />
    </svg>
  );
}

export function TestIcon() {
  return (
    <svg {...outline} className="size-5">
      <path d="M13 3 5 13.5h6L10.5 21 19 10.5h-6z" />
    </svg>
  );
}

export function ChaptersIcon() {
  return (
    <svg {...outline} className="size-5">
      <path d="M4 5h16M4 11h8M4 17h6M16 10l6 4.5-6 4.5z" />
    </svg>
  );
}
