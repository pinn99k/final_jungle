import { useQueryClient } from "@tanstack/react-query";
import type { FormEvent } from "react";
import { Link, useNavigate } from "react-router";
import { searchQuery } from "../api/queries";
import { LONGEST_SENTENCE } from "../api/search";
import { Button, FOCUS } from "../ui/parts";
import { searchPath } from "./searchPath";

const EXAMPLES = [
  "너무 두껍지 않은 검은 패딩",
  "출근할 때 입을 니트",
  "15만원 아래 코트",
];

/** 문장으로 찾는 칸. 찾은 뒤에도 문장이 남아 있어 고쳐서 다시 찾을 수 있다. */
export function SearchBox({ sentence }: { sentence: string }) {
  const navigate = useNavigate();
  const queries = useQueryClient();

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const next = String(new FormData(event.currentTarget).get("q")).trim();
    if (!next) return;
    if (next === sentence) {
      // 주소가 그대로라 저절로 다시 읽지 않는다.
      queries.invalidateQueries({ queryKey: searchQuery(next).queryKey });
    } else {
      navigate(searchPath(next));
    }
  };

  return (
    <search className="mb-10 block pt-4">
      <h1 className="mb-4 text-heading-24 font-bold sm:text-heading-28">
        <label htmlFor="sentence">어떤 상품을 찾으세요?</label>
      </h1>
      <form onSubmit={submit} className="flex gap-2">
        {/* 뒤로 가면 앞 문장이 다시 보이게 문장마다 새 칸으로 그린다. */}
        <input
          key={sentence}
          id="sentence"
          name="q"
          type="search"
          enterKeyHint="search"
          autoComplete="off"
          required
          maxLength={LONGEST_SENTENCE}
          defaultValue={sentence}
          placeholder="원하는 상품을 말하듯 적어 보세요"
          className="min-h-14 w-full min-w-0 border border-gray-300 bg-white px-4 text-base placeholder:text-gray-500 focus:border-gray-900"
        />
        {/* 찾은 뒤에는 '방송 들어가기'가 가장 중요한 버튼이다. */}
        <Button
          type="submit"
          tone={sentence ? "plain" : "primary"}
          className="min-h-14 shrink-0"
        >
          찾기
        </Button>
      </form>
      {!sentence && (
        <ul
          aria-label="이렇게 찾아보세요"
          className="mt-3 flex flex-wrap gap-2"
        >
          {EXAMPLES.map((example) => (
            <li key={example}>
              <Link
                to={searchPath(example)}
                className={`inline-flex min-h-11 items-center border border-gray-300 bg-white px-4 text-body-14 hover:bg-gray-100 ${FOCUS}`}
              >
                {example}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </search>
  );
}
