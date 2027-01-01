export const MAX_CHAT = 200;
export function mention(name: string, text: string) {
  const prefix = "@" + name + " ";
  if (text.startsWith(prefix)) return text;
  const next = prefix + text;
  return next.length <= MAX_CHAT ? next : null;
}
export function mentionParts(text: string, name?: string) {
  if (!name) return [text];
  // 마침표와 내부 공백도 닉네임에 속한다. 홀수 번째 조각만 강조한다.
  const literal = name.replace(/[.*+?^$()|[\]{}\\]/g, "\\$&");
  return text.split(
    new RegExp(
      "(?<!\\S)(@" + literal + ")(?=[,!?~:，。！？」)]*(?:\\s|$))",
      "u",
    ),
  );
}
