/** 찾은 화면의 주소. 새로고침하거나 주소를 보내도 같은 것을 찾는다. */
export const searchPath = (sentence: string) =>
  `/?${new URLSearchParams({ q: sentence })}`;
