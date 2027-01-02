import type { Direction } from "../studio/presenterScript";

/** 진행자의 말에는 상품의 방향이 없다. 옆모습이나 뒷모습을 말하는 문장에서만 돌리고, 나머지는 정면이다. */
export function facing(sentence: string): Direction {
  if (/뒷\s?모습|뒷면|뒤태|등판|후면|뒤에서 (?:보|봐|봤)/.test(sentence))
    return "후면";
  if (/옆\s?모습|옆면|옆태|옆선|측면|옆에서 (?:보|봐|봤)/.test(sentence))
    return "측면";
  return "정면";
}
