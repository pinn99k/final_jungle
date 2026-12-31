const shapes = {
  full: "M4 9V4h5m6 0h5v5M4 15v5h5m6 0h5v-5",
  shrink: "M9 4v5H4m16 0h-5V4M4 15h5v5m6 0v-5h5",
  wide: "M3 5h18v14H3z",
  normal: "M3 5h18v14H3zM15 5v14",

  backward: "M4 9a9 9 0 1 1 0 7M4 3v6h6",
  forward: "M20 9a9 9 0 1 0 0 7M20 3v6h-6",
  pip: "M21 9V5H3v14h6m3-7h9v7h-9z",
  lock: "M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3M12 14v3",
  unlock: "M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0M12 14v3",
  share: "M12 15V3m-5 5 5-5 5 5M5 12H3v9h18v-9h-2",
  refresh: "M20 10a8 8 0 1 0-.7 6M20 4v6h-6",
  settings: "M4 6h10m4 0h2M4 12h3m4 0h9M4 18h8m4 0h4M14 4v4M10 10v4M15 16v4",
  mirror: "M12 3v18M8 5v14H2L8 5Zm8 0v14h6L16 5Z",
  mic: "M9 6a3 3 0 0 1 6 0v5a3 3 0 0 1-6 0zM5 10v1a7 7 0 0 0 14 0v-1m-7 8v3m-3 0h6",
  muted:
    "M3 3l18 18M9 5a3 3 0 0 1 6 1v4M5 10v1a7 7 0 0 0 11 5.7M19 10v1q0 1.5-.6 2.6M12 18v3m-3 0h6",
  close: "m6 6 12 12M6 18 18 6",
};
export function PlayerIcon({ name }: { name: keyof typeof shapes }) {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      className="size-[22px]"
      fill="none"
      stroke="currentColor"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d={shapes[name]} />
      {(name === "backward" || name === "forward") && (
        <path
          strokeWidth={1.5}
          d="m8 12 1.5-1v5m3-3.3a1.7 1.7 0 0 1 3.4 0v1.7a1.7 1.7 0 0 1-3.4 0Z"
        />
      )}
    </svg>
  );
}
