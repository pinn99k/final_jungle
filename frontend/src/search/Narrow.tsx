import type { FormEvent } from "react";
import { useSearchParams } from "react-router";
import { LONGEST_SENTENCE } from "../api/search";
import { CloseIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { MOST_MORE, withMore } from "./searchPath";

/** 찾은 것을 말로 더 좁히는 칸. 더한 말은 적은 그대로 앞에 남고, 하나씩 지울 수 있다. */
export function Narrow({ more }: { more: string[] }) {
  const [, setParams] = useSearchParams();
  // 새로 찾은 것이라 뒤로 가면 더하기 전으로 돌아간다. 화면은 보던 자리에 둔다.
  const change = (words: string[]) =>
    setParams((before) => withMore(before, words), {
      preventScrollReset: true,
    });
  const add = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const words = String(new FormData(event.currentTarget).get("more")).trim();
    event.currentTarget.reset();
    if (words && !more.includes(words)) change([...more, words]);
  };

  return (
    <div className="mt-4 flex flex-wrap items-center gap-2">
      {more.length > 0 && (
        <ul aria-label="더한 말" className="contents">
          {more.map((words) => (
            <li
              key={words}
              className="inline-flex min-h-11 max-w-full items-center rounded-full border border-gray-900 pl-4 text-body-15 font-semibold"
            >
              <span className="truncate">{words}</span>
              <button
                type="button"
                aria-label={`'${words}' 지우기`}
                onClick={() => change(more.filter((each) => each !== words))}
                className={`grid size-11 shrink-0 place-items-center rounded-full text-gray-500 hover:text-gray-900 ${FOCUS}`}
              >
                <CloseIcon className="size-4" />
              </button>
            </li>
          ))}
        </ul>
      )}
      {more.length < MOST_MORE && (
        <form onSubmit={add} className="min-w-48 max-md:flex-1">
          <input
            name="more"
            aria-label="더 좁히기"
            enterKeyHint="search"
            autoComplete="off"
            maxLength={LONGEST_SENTENCE}
            placeholder="더 좁히기. 예: 10만원 아래"
            // 글자가 16px보다 작으면 아이폰이 화면을 저절로 확대한다.
            className="min-h-11 w-full rounded-full border border-gray-300 bg-white px-4 text-base placeholder:text-gray-500 focus:border-gray-900 focus:outline-2 focus:-outline-offset-2 focus:outline-gray-900 md:w-72"
          />
        </form>
      )}
    </div>
  );
}
