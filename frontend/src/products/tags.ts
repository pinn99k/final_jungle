/** 태그 칸에 쉼표로 이어 적은 글을 태그 하나하나로 나눈다. */
export const splitTags = (written: string) =>
  written
    .split(/[,#\n]/)
    .map((tag) => tag.trim())
    .filter(Boolean);
