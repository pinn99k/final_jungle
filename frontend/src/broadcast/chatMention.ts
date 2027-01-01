export const MAX_CHAT = 200;

// 닉네임에 큰따옴표는 허용되지 않아 이름 안의 공백과 본문 앞 공백을 구분할 수 있다.
function mentionToken(name: string) {
  return name.includes(" ") ? `@"${name}"` : `@${name}`;
}

export function mention(name: string, text: string) {
  const prefix = mentionToken(name) + " ";
  if (text.startsWith(prefix)) return text;
  const next = prefix + text;
  return next.length <= MAX_CHAT ? next : null;
}
export function mentionParts(text: string, name?: string) {
  if (!name) return [text];
  // 마침표와 내부 공백도 닉네임에 속한다. 홀수 번째 조각만 강조한다.
  const literal = mentionToken(name).replace(/[.*+?^$()|[\]{}\\]/g, "\\$&");
  return text.split(
    new RegExp(
      "(?<!\\S)(" + literal + ")(?=[,!?~:，。！？」)]*(?:\\s|$))",
      "u",
    ),
  );
}
