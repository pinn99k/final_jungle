import { useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router";
import { SEARCH_KEY } from "../api/queries";
import { LONGEST_SENTENCE } from "../api/search";
import { SearchIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { searchPath } from "./searchPath";
import { useSentence } from "./useSentence";

const EXAMPLES = [
  "너무 두껍지 않은 검은 패딩",
  "출근할 때 입을 니트",
  "15만원 아래 코트",
];

/** 예시는 칸이나 예시에 초점이 있는 동안만 펼쳐진다. */
function close() {
  if (document.activeElement instanceof HTMLElement) {
    document.activeElement.blur();
  }
}

/** 상단 바의 문장으로 찾는 칸. 찾은 뒤에도 문장이 남아 있어 고쳐서 다시 찾을 수 있다. */
export function SearchBox({ className = "" }: { className?: string }) {
  const sentence = useSentence();
  const navigate = useNavigate();
  const { pathname, search } = useLocation();
  const queries = useQueryClient();
  const [pressed, setPressed] = useState(false);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const next = String(new FormData(event.currentTarget).get("q")).trim();
    if (!next) return;
    // 다시 찾으면 더한 말, 가격, 순서를 비우고 처음부터 찾는다.
    if (searchPath(next) === pathname + search) {
      // 주소가 그대로라 저절로 다시 읽지 않는다.
      queries.invalidateQueries({ queryKey: SEARCH_KEY });
    } else {
      navigate(searchPath(next));
    }
    close();
  };

  return (
    <search
      onKeyDown={(event) => event.key === "Escape" && close()}
      className={`group relative ${className}`}
    >
      <form
        onSubmit={submit}
        // 글을 쓰는 칸은 마우스로 눌러도 focus-visible이 된다. 테두리가 이미 있어 키보드로 왔을 때만 한 겹 더 두른다.
        className={`flex items-center rounded-full border-2 border-brand-600 bg-white pl-5 outline-offset-2 outline-brand-600 transition-colors duration-150 focus-within:bg-white motion-reduce:transition-none ${pressed ? "" : "has-[input:focus]:outline-2"}`}
      >
        {/* 뒤로 가면 앞 문장이 다시 보이게 문장마다 새 칸으로 그린다. */}
        <input
          key={sentence}
          name="q"
          onPointerDown={() => setPressed(true)}
          onBlur={({ currentTarget }) => {
            // 다른 창에 다녀오는 동안에는 초점이 칸에 남아 있다.
            if (document.activeElement !== currentTarget) setPressed(false);
          }}
          type="search"
          aria-label="어떤 상품을 찾으세요?"
          enterKeyHint="search"
          autoComplete="off"
          required
          maxLength={LONGEST_SENTENCE}
          defaultValue={sentence}
          placeholder="원하는 상품을 말하듯 적어 보세요"
          className="min-h-11 w-full min-w-0 bg-transparent text-base outline-none placeholder:text-gray-500"
        />
        <button
          type="submit"
          aria-label="찾기"
          className={`flex size-11 shrink-0 items-center justify-center rounded-full text-brand-600 hover:bg-brand-50 ${FOCUS}`}
        >
          <SearchIcon />
        </button>
      </form>
      <div
        // 누르는 순간 칸에서 벗어나 닫히면 예시가 눌리지 않는다.
        onMouseDown={(event) => event.preventDefault()}
        className="absolute inset-x-0 top-full mt-2 hidden rounded-xl border border-gray-100 bg-white p-2 shadow-float group-focus-within:block"
      >
        <p className="px-3 py-2 text-caption-13 font-bold text-gray-500">
          이렇게 찾아보세요
        </p>
        <ul>
          {EXAMPLES.map((example) => (
            <li key={example}>
              <Link
                to={searchPath(example)}
                onClick={close}
                className={`flex min-h-11 items-center gap-2.5 rounded-lg px-3 text-body-15 font-medium hover:bg-gray-100 ${FOCUS}`}
              >
                <SearchIcon className="size-4 text-gray-500" />
                {example}
              </Link>
            </li>
          ))}
        </ul>
      </div>
    </search>
  );
}
