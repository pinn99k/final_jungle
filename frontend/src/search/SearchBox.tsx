import { useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useRef, useState } from "react";
import { Link, useNavigate } from "react-router";
import { searchQuery } from "../api/queries";
import { LONGEST_SENTENCE } from "../api/search";
import { useTabMemory } from "../ui/tabMemory";
import { CloseIcon, SearchIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { searchPath } from "./searchPath";
import { useSentence } from "./useSentence";

const EXAMPLES = [
  "너무 두껍지 않은 검은 패딩",
  "출근할 때 입을 니트",
  "15만원 아래 코트",
];

/** 최근 검색과 예시는 초점이 있는 동안만 펼친다. */
function close() {
  if (document.activeElement instanceof HTMLElement) {
    document.activeElement.blur();
  }
}

/** 상단 바의 문장으로 찾는 칸. 찾은 뒤에도 문장이 남아 있어 고쳐서 다시 찾을 수 있다. */
export function SearchBox({ className = "" }: { className?: string }) {
  const sentence = useSentence();
  const navigate = useNavigate();
  const queries = useQueryClient();
  const [pressed, setPressed] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const composing = useRef(false);
  const { entries, save } = useTabMemory("searches");
  function remember(value: string) {
    save([value, ...entries.filter((v) => v !== value)].slice(0, 5));
  }
  function search(next: string) {
    if (!next) return;
    remember(next);
    if (input.current) input.current.value = next;
    if (next === sentence) {
      // 주소가 같아도 결과를 다시 확인한다.
      void queries.invalidateQueries({ queryKey: searchQuery(next).queryKey });
    } else {
      // 연달아 검색하면 주소만 먼저 바뀐 사이에 이전 입력칸이 마지막 문장을 덮을 수 있다.
      void navigate(searchPath(next), { flushSync: true });
    }
    close();
  }

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (composing.current) return;
    search(String(new FormData(event.currentTarget).get("q")).trim());
  };

  return (
    <search
      onKeyDown={(event) => {
        if (event.key === "Escape" && !event.nativeEvent.isComposing) {
          event.preventDefault();
          close();
        }
      }}
      className={`group relative ${className}`}
    >
      <form
        onSubmit={submit}
        // 글을 쓰는 칸은 마우스로 눌러도 focus-visible이 된다. 테두리가 이미 있어 키보드로 왔을 때만 한 겹 더 두른다.
        className={`flex items-center rounded-full border-2 border-brand-600 bg-white pl-5 outline-offset-2 outline-brand-600 transition-colors duration-150 focus-within:bg-white motion-reduce:transition-none ${pressed ? "" : "has-[input:focus]:outline-2"}`}
      >
        {/* 뒤로 가면 앞 문장이 다시 보이게 문장마다 새 칸으로 그린다. */}
        <input
          ref={input}
          key={sentence}
          onCompositionStart={() => {
            composing.current = true;
          }}
          onCompositionEnd={() => {
            composing.current = false;
          }}
          onKeyDown={(event) => {
            if (
              event.key === "Enter" &&
              (composing.current ||
                event.nativeEvent.isComposing ||
                event.nativeEvent.keyCode === 229)
            )
              event.preventDefault();
          }}
          name="q"
          onPointerDown={() => setPressed(true)}
          onBlur={({ currentTarget }) => {
            // 다른 창에 다녀오는 동안에는 초점이 칸에 남아 있다.
            composing.current = false;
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
          className="peer min-h-11 w-full min-w-0 bg-transparent text-base outline-none placeholder:text-gray-500 [&::-webkit-search-cancel-button]:hidden"
        />
        <button
          type="button"
          aria-label="검색어 지우기"
          className={`flex size-11 shrink-0 items-center justify-center rounded-full hover:bg-gray-100 peer-placeholder-shown:hidden ${FOCUS}`}
          onMouseDown={(event) => event.preventDefault()}
          onClick={() => {
            if (!input.current) return;
            input.current.value = "";
            input.current.focus();
          }}
        >
          <CloseIcon className="size-5" />
        </button>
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
        className="absolute inset-x-0 top-full z-10 mt-2 hidden max-h-[min(60dvh,26rem)] overflow-y-auto overscroll-contain rounded-xl border border-gray-100 bg-white p-2 shadow-float group-focus-within:block"
      >
        {entries.length > 0 && (
          <div className="mb-1 border-b border-gray-100 pb-2">
            <p className="px-3 py-2 text-caption-13 font-bold text-gray-500">
              최근 검색어
            </p>
            <ul aria-label="최근 검색어">
              {entries.map((entry) => (
                <li key={entry} className="flex items-center gap-1">
                  <button
                    type="button"
                    className={`flex min-h-11 min-w-0 grow items-center gap-2.5 rounded-lg px-3 text-left text-body-15 font-medium hover:bg-gray-100 ${FOCUS}`}
                    title={entry}
                    onClick={() => search(entry)}
                  >
                    <SearchIcon className="size-4 text-gray-500" />
                    <span className="truncate">{entry}</span>
                  </button>
                  <button
                    type="button"
                    aria-label={entry + " 검색 기록 삭제"}
                    className={`grid size-11 shrink-0 place-items-center rounded-full hover:bg-gray-100 ${FOCUS}`}
                    onClick={() => {
                      save(entries.filter((v) => v !== entry));
                      input.current?.focus();
                    }}
                  >
                    <CloseIcon className="size-4 text-gray-500" />
                  </button>
                </li>
              ))}
            </ul>
          </div>
        )}
        <p className="px-3 py-2 text-caption-13 font-bold text-gray-500">
          이렇게 찾아보세요
        </p>
        <ul>
          {EXAMPLES.map((example) => (
            <li key={example}>
              <Link
                to={searchPath(example)}
                onClick={(e) => {
                  if (!e.ctrlKey && !e.metaKey && !e.shiftKey && !e.altKey) {
                    e.preventDefault();
                    search(example);
                  }
                }}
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
