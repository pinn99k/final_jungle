/** 공백만 적은 것도 빈칸으로 본다. 막는 일과 안내는 브라우저가 한다. */
export const notBlank = {
  required: true,
  pattern: ".*\\S.*",
  title: "내용을 적어 주세요.",
};

/** 입력칸의 name으로 값을 꺼낸다. */
export function readForm(form: HTMLFormElement) {
  const data = new FormData(form);
  return (name: string) => String(data.get(name) ?? "").trim();
}
