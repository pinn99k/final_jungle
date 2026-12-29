import type { HostLine } from "../../api/hostLines";
import mascot from "../presenter.webp";

export function AiHost({ line }: { line: HostLine | null; muted: boolean }) {
  return (
    <img
      src={mascot}
      alt=""
      data-emotion={line?.emotion}
      className="size-full object-contain"
    />
  );
}
