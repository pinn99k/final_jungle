import type { WheelEvent } from "react";

/** 글자를 적거나 고르는 칸의 모양. 글자가 16px보다 작으면 아이폰이 화면을 저절로 확대한다. */
export const INPUT =
  "salgu-input mt-2 block min-h-12 w-full min-w-0 rounded-xl border border-gray-300 bg-white px-4 text-base placeholder:text-gray-500 focus:border-gray-900 focus:outline-2 focus:-outline-offset-2 focus:outline-gray-900 user-invalid:border-danger aria-invalid:border-danger motion-safe:transition-colors";

/** 여럿 가운데 고르는 둥근 버튼. 안에 보이지 않는 체크박스를 둔다. */
export const CHOICE =
  "relative flex min-h-11 cursor-pointer items-center max-w-full rounded-xl border border-gray-200 px-4 text-body-14 font-semibold wrap-anywhere hover:bg-gray-100 has-checked:border-apricot has-checked:bg-brand-50 has-checked:font-bold has-checked:text-brand-600 has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-gray-900";

/** 폼에 단다. 숫자를 적은 칸 위에서 바퀴를 굴려 화면을 내리면 브라우저가 적은 수를 바꿔서, 굴리는 순간 칸을 떠난다. */
export function keepNumber({ target }: WheelEvent) {
  if (target instanceof HTMLInputElement && target.type === "number") {
    target.blur();
  }
}
