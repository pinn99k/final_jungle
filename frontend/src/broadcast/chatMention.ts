export const MAX_CHAT = 200;
export function mention(name: string, text: string) {
  const prefix = "@" + name + " ";
  if (text.startsWith(prefix)) return text;
  const next = prefix + text;
  return next.length <= MAX_CHAT ? next : null;
}
export function mentioned(text: string, name?: string) {
  if (!name) return false;
  return text
    .split(/\s+/u)
    .some((word) => word.replace(/[.,!?~:，。！？」)]*$/u, "") === "@" + name);
}
