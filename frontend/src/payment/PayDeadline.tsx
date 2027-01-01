import { remaining } from "../order/orderLabels";
import { useNow } from "../ui/useNow";
import { createPortal } from "react-dom";
import { koreanClock } from "../ui/format";

/**
 * 토스 창이 떠 있는 동안 언제까지 결제해야 하는지 알린다(R-813). 토스 창은 화면 가운데 650px 네모라, 화면이 높으면 그
 * 위에, 낮으면 왼쪽에 두어 가리지 않는다. 토스 창(z-index 9999999)이 화면을 덮으므로 그보다 앞에 둔다.
 */
export function PayDeadline({ until }: { until: string }) {
  const left = remaining(until, useNow());
  return createPortal(
    <p
      role="status"
      className="pointer-events-none fixed top-2 left-1/2 z-[10000000] w-max max-w-[calc(100vw-1rem)] -translate-x-1/2 rounded-lg bg-gray-900 px-4 py-2 text-center text-body-14 font-medium break-keep text-white shadow-float [@media(max-height:767px)_and_(min-width:1000px)]:top-4 [@media(max-height:767px)_and_(min-width:1000px)]:left-4 [@media(max-height:767px)_and_(min-width:1000px)]:max-w-[calc((100vw-650px)/2-2rem)] [@media(max-height:767px)_and_(min-width:1000px)]:translate-x-0"
    >
      {left && (
        <span
          className="mr-2 inline-block font-extrabold tabular-nums text-brand-400"
          aria-hidden
        >
          {left} 남음
        </span>
      )}
      {koreanClock(until)}까지 결제하지 않으면 주문이 취소돼요.
    </p>,
    document.body,
  );
}
