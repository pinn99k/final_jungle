/** 한 번에 하는 말의 길이. 서버가 받는 만큼이다. */
export const LONGEST_SENTENCE = 100;

/** 이어서 더할 수 있는 말의 수. 서버가 받는 만큼이다. */
export const MOST_MORE = 5;

/** 찾은 화면의 주소. 새로고침하거나 주소를 보내도 같은 것을 찾는다. */
export const searchPath = (sentence: string) =>
  `/?${new URLSearchParams({ q: sentence })}`;

/** 처음 찾은 뒤에 이어서 더한 말. 적은 차례대로다. */
export const readMore = (params: URLSearchParams) =>
  [
    ...new Set(
      params
        .getAll("more")
        .map((words) => words.trim().slice(0, LONGEST_SENTENCE)),
    ),
  ]
    .filter(Boolean)
    .slice(0, MOST_MORE);

/** 더한 말을 바꾼다. 고른 순서와 가격, 보던 종류는 그대로 둔다. */
export function withMore(params: URLSearchParams, more: string[]) {
  const next = new URLSearchParams(params);
  next.delete("more");
  more.forEach((words) => next.append("more", words));
  return next;
}
