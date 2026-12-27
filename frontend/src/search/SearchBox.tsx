import { useQueryClient } from "@tanstack/react-query";
import type { FormEvent } from "react";
import { Link, useNavigate } from "react-router";
import { searchQuery } from "../api/queries";
import { LONGEST_SENTENCE } from "../api/search";
import { SearchIcon } from "../ui/icons";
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
    <search className="mb-7 flex flex-col gap-3 md:mb-9 lg:flex-row lg:items-center lg:gap-4">
      <h1 className="sr-only">
        <label htmlFor="sentence">어떤 상품을 찾으세요?</label>
      </h1>
      <form
        onSubmit={submit}
        className="flex min-h-14 min-w-0 flex-1 items-center gap-2 rounded-full border-2 border-brand-600 bg-white pr-2 pl-4 md:gap-3 md:pl-5 focus-within:outline-2 focus-within:outline-offset-2 focus-within:outline-brand-600"
      >
        <SearchIcon className="size-5 shrink-0 text-brand-600" />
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
          className="min-h-11 w-full min-w-0 bg-transparent text-base outline-none placeholder:text-gray-500"
        />
        <Button
          type="submit"
          tone={sentence ? "plain" : "primary"}
          className="shrink-0 rounded-full! px-4! md:px-6!"
        >
          찾기
        </Button>
      </form>
      {!sentence && (
        <ul
          aria-label="이렇게 찾아보세요"
          className="-mx-4 -my-1 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:-m-1 md:p-1"
        >
          {EXAMPLES.map((example) => (
            <li key={example} className="shrink-0">
              <Link
                to={searchPath(example)}
                className={`inline-flex min-h-11 items-center rounded-full bg-gray-100 px-4 text-body-14 hover:bg-gray-200 ${FOCUS}`}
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
