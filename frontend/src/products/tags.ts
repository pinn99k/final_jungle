/** 추천이 읽는 칸. 하나라도 고치면 앞서 받은 추천은 맞지 않을 수 있다. */
export const READ_FOR_TAGS = ["name", "material", "sizeGuide", "kind"];

/** 쉼표나 #으로 나눠 적은 말들. */
export const splitWritten = (written: string) =>
  written
    .split(/[,#]/)
    .map((name) => name.trim())
    .filter(Boolean);
