import type { BroadcastProduct } from "../api/broadcasts";
import { FOCUS } from "../ui/parts";
import type { SellerAnswer } from "./useQuestionLines";

export function SellerAnswerLine({
  item,
  unread,
  products,
}: {
  item: SellerAnswer;
  unread: boolean;
  products: BroadcastProduct[];
}) {
  const product = products.find((p) => p.id === item.productId);
  return (
    <li
      data-unread={unread || undefined}
      data-chat-id={"answer-" + item.id}
      className="min-w-0"
    >
      <div className="min-w-0 rounded-xl bg-brand-50 px-3 py-2 leading-6 wrap-anywhere text-gray-900 text-shadow-none">
        <strong className="text-caption-13 text-brand-600">
          판매자 답변{product && " · " + product.name}
        </strong>
        <p className="text-body-14 text-gray-600">{item.question}</p>
        <p className="font-semibold whitespace-pre-wrap">{item.answer}</p>
      </div>
    </li>
  );
}

export function QuestionChoice({
  products,
  current,
  value,
  disabled,
  select,
}: {
  products: BroadcastProduct[];
  current?: number;
  value?: number | null;
  disabled: boolean;
  select: (id: number | null) => void;
}) {
  const checked = value != null;
  return (
    <div className="live-question-choice flex min-h-11 min-w-0 shrink-0 items-center gap-2 text-body-14">
      <label
        className="flex min-h-11 shrink-0 cursor-pointer items-center gap-2 font-bold"
        // 입력 안내가 사라지면서 누른 위치에서 체크 상자가 벗어나지 않게 한다.
        onMouseDown={(event) => {
          if (
            document.activeElement instanceof HTMLInputElement &&
            document.activeElement.type === "text"
          )
            event.preventDefault();
        }}
      >
        <input
          type="checkbox"
          aria-label="공개 질문하기"
          className="size-4 accent-brand-600"
          checked={checked}
          disabled={disabled}
          onChange={(e) => select(e.target.checked ? (current ?? 0) : null)}
        />
        공개 질문
      </label>
      {checked && (
        <select
          className={`min-h-11 min-w-0 flex-1 truncate rounded-lg px-2 font-semibold text-brand-600 ${FOCUS}`}
          aria-label="질문할 상품"
          value={value}
          disabled={disabled}
          onChange={(e) => select(Number(e.target.value))}
        >
          <option value={0} disabled>
            {products.length
              ? "상품을 선택하세요"
              : "질문 가능한 상품이 없어요"}
          </option>
          {products.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </select>
      )}
    </div>
  );
}
