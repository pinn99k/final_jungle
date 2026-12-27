/** 추천이 읽는 칸. 하나라도 고치면 앞서 받은 추천은 맞지 않을 수 있다. */
export const READ_FOR_TAGS = ["name", "material", "sizeGuide", "kind"];

/** 태그 칸에 쉼표로 이어 적은 글을 태그 하나하나로 나눈다. */
export const splitTags = (written: string) =>
  written
    .split(/[,#\n]/)
    .map((tag) => tag.trim())
    .filter(Boolean);
