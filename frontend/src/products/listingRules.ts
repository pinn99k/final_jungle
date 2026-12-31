import type { ProductForm } from "../api/products";
import { NOTHING, slotOf, type Answer } from "./answers";
import { MOST_STOCK } from "./optionChoice";
import { type OptionDraft, toOptions } from "./options";

const placeholders = new Set([
  "테스트",
  "테스트상품",
  "임시",
  "임시상품",
  "미정",
  "모름",
  "없음",
  "해당없음",
  "상세참조",
  "상세페이지참조",
  "상품상세참조",
  "추후입력",
  "test",
  "asdf",
  "qwer",
  "1234",
  "12345",
  "가나다",
  "가나다라",
  "testproduct",
  "미상",
]);
const core = new Set([
  "name",
  "maker",
  "modelName",
  "country",
  "origin",
  "certification",
  "permit",
  "chemicalNo",
]);
const phone = /(?<![0-9])(?:[0-9][ ().-]{0,3}){7,14}[0-9](?![0-9])/g;
function hasPhone(text: string) {
  return Array.from(text.matchAll(phone)).some(([part]) => {
    const digits = part.replace(/[^0-9]/g, "");
    return !/^(.)\1+$/u.test(digits) && !"01234567890".includes(digits);
  });
}

// 빈칸과 범위는 브라우저가 확인한다. 판매 기준에 따른 입력 오류는 서버 ProductPolicy도 확인한다.
export function inputIssue(key: string, value: string) {
  if (!value) return "";
  const normalized = value.normalize("NFKC");
  if (key === "service" && !hasPhone(normalized)) {
    return "상담 전화번호를 지역번호와 함께 적어 주세요.";
  }
  if (!core.has(key)) return "";
  const text = normalized
    .toLowerCase()
    .replace(/[\p{Z}\p{Cf}\p{P}\p{S}\s]/gu, "");
  if (
    !/[\p{L}\p{N}]/u.test(text) ||
    placeholders.has(text) ||
    /^(.)\1{3,}$/u.test(text) ||
    /^[\u1100-\u11ff]+$/u.test(text)
  ) {
    return key === "name"
      ? "실제 판매하는 물건의 이름을 적어 주세요."
      : "제품이나 포장에 표시된 내용을 적어 주세요.";
  }
  return "";
}

export function validateListingField({ target }: { target: EventTarget }) {
  if (
    target instanceof HTMLInputElement ||
    target instanceof HTMLTextAreaElement
  )
    target.setCustomValidity(
      target.required && target.value && !target.value.trim()
        ? "빈칸 대신 내용을 적어 주세요."
        : inputIssue(target.name, target.value),
    );
}

export function sectionsReady(
  form: ProductForm | undefined,
  name: string,
  price: string,
  hasPhoto: boolean,
  options: OptionDraft,
  stockIssue: string | undefined,
  answers: Record<string, Answer>,
) {
  const amount = Number(price);
  return [
    { id: "category", label: "상품 종류", done: !!form },
    {
      id: "basic",
      label: "기본 정보",
      done:
        hasPhoto &&
        !!name.trim() &&
        !inputIssue("name", name) &&
        Number.isInteger(amount) &&
        amount >= 100 &&
        amount <= 10_000_000,
    },
    {
      id: "stock",
      label: "옵션과 재고",
      done:
        !!form &&
        !stockIssue &&
        toOptions(form, options).every(
          ({ stock }) =>
            Number.isInteger(stock) && stock >= 0 && stock <= MOST_STOCK,
        ),
    },
    {
      id: "notices",
      label: "상품 고시정보",
      done:
        !!form &&
        form.notices.every((q) => {
          const text = answers[slotOf(q)]?.text.trim();
          if (!text) return false;
          if (text === NOTHING) return !!q.none;
          if (q.type === "NUMBER")
            return Number(text) >= 0.1 && Number(text) <= 1_000_000;
          return !inputIssue(q.key, text);
        }),
    },
  ];
}

export function goToGroup(id: string) {
  const section = document.getElementById(id);
  if (!section) return;
  const target =
    section.querySelector<HTMLElement>(
      "input:invalid,textarea:invalid,select:invalid",
    ) ?? section.querySelector<HTMLElement>("h2");
  target?.focus({ preventScroll: true });
  (target?.closest(".form-field") ?? section).scrollIntoView({
    block: "start",
  });
}
