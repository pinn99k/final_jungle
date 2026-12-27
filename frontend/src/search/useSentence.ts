import { useLocation, useSearchParams } from "react-router";
import { LONGEST_SENTENCE } from "../api/search";

/** 지금 찾고 있는 문장. 찾지 않고 있으면 빈 글이다. */
export function useSentence() {
  const { pathname } = useLocation();
  const [params] = useSearchParams();
  if (pathname !== "/") return "";
  return (params.get("q") ?? "").trim().slice(0, LONGEST_SENTENCE);
}
