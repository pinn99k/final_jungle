import type { ProductForm } from "../api/products";
import { type Answer, NOTHING, slotOf } from "./answers";

const food = {
  key: "food",
  label: "건강기능식품 판매업 신고증",
  existing: "DEMO-F-001",
  sample: "DEMO-F-002",
  hint: "일반 식품이라면 상품 고시정보에 식품 유형을 입력해 주세요.",
};
const medical = {
  key: "medical",
  label: "의료기기 판매업 신고증",
  existing: null,
  sample: "DEMO-M-001",
  hint: "의료기기나 의약외품이 아니라면 상품 고시정보에서 해당 항목을 선택해 주세요.",
};

// 같은 종류에 일반 식품이나 일반 전기용품도 있어, 판매자가 적은 고시 답을 함께 본다.
export function demoRequirement(
  form: ProductForm,
  answers: Record<string, Answer>,
) {
  const answer = (key: string) => {
    const question = form.notices.find((q) => q.key === key);
    return question && answers[slotOf(question)]?.text.trim();
  };
  if (form.name === "건강기능식품") {
    const type = answer("foodType");
    if (!type || type === NOTHING) return food;
  }
  if (form.name === "건강용품" && answer("permit") !== NOTHING) return medical;
}

export type DemoProof = { number: string; temporary: boolean };

export type Requirement = typeof food | typeof medical;
