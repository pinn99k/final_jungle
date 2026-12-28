import type { ProductChoices } from "../api/products";

export type Kind = ProductChoices["kinds"][number];

const FIRST = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
const LAST =
  " ㄱ ㄲ ㄱㅅ ㄴ ㄴㅈ ㄴㅎ ㄷ ㄹ ㄹㄱ ㄹㅁ ㄹㅂ ㄹㅅ ㄹㅌ ㄹㅍ ㄹㅎ ㅁ ㅂ ㅂㅅ ㅅ ㅆ ㅇ ㅈ ㅊ ㅋ ㅌ ㅍ ㅎ".split(
    " ",
  );

/** 적은 말에 맞는 종류. 이름이나 다른 말이 똑같은 것, 그 말로 시작하는 것, 그 말이 들어간 것, 분야가 그 말인 것의 순서다. */
export function findKinds(kinds: Kind[], sought: string) {
  const word = letters(sought.replace(/\s/g, "").toLowerCase());
  if (!word) return [];
  const isCalled = (test: (other: string) => boolean) => [
    ({ name }: Kind) => test(letters(name)),
    ({ words }: Kind) => words.some((other) => test(letters(other))),
  ];
  const tests = [
    ...isCalled((other) => other === word),
    ...isCalled((other) => other.startsWith(word)),
    ...isCalled((other) => other.includes(word)),
    ({ domain }: Kind) => letters(domain).startsWith(word),
  ];
  return [...new Set(tests.flatMap((test) => kinds.filter(test)))];
}

/** 글자를 자음과 모음으로 푼다. "소파"를 적는 동안 잠깐 "솦"이 되는데, 그때도 찾은 것이 사라지지 않게 한다. */
function letters(text: string) {
  return [...text]
    .map((letter) => {
      const order = letter.charCodeAt(0) - "가".charCodeAt(0);
      if (order < 0 || letter > "힣") return letter;
      const vowel = "ㅏ".charCodeAt(0) + Math.floor((order % 588) / 28);
      return (
        FIRST[Math.floor(order / 588)] +
        String.fromCharCode(vowel) +
        LAST[order % 28]
      );
    })
    .join("");
}
