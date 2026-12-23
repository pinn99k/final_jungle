import type { BroadcastRequest } from "../api/requests";
import { Price } from "./Price";
import { ProductImage } from "./ProductImage";
import { dateTime } from "./dateTime";

// 의뢰 조건, 방송할 상품, 지켜야 할 것. 쇼호스트와 기업 화면이 같이 쓴다.
export function RequestInfo({ request }: { request: BroadcastRequest }) {
  const rows = [
    ["일시", `${dateTime(request.startsAt)} · ${request.minutes}분`],
    ["보수", request.pay],
    ["모집 마감", dateTime(request.deadline)],
    ["지원", `${request.applicants.length}명`],
  ];
  return (
    <div className="flex min-w-0 flex-col gap-6">
      <section className="flex flex-col gap-3 border border-gray-200 p-5">
        <h2 className="font-bold">방송 조건</h2>
        <dl className="grid grid-cols-[96px_1fr] gap-y-3 text-sm">
          {rows.map(([name, value]) => (
            <div key={name} className="contents">
              <dt className="text-gray-500">{name}</dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
      </section>
      <section className="flex flex-col gap-3 border border-gray-200 p-5">
        <h2 className="font-bold">방송할 상품</h2>
        <ul className="flex flex-col gap-3">
          {request.products.map((product) => (
            <li key={product.id} className="flex items-center gap-4 text-sm">
              <ProductImage product={product} className="size-14" />
              <div className="flex min-w-0 flex-col gap-1">
                <p>{product.name}</p>
                <Price product={product} />
              </div>
            </li>
          ))}
        </ul>
      </section>
      <section className="flex flex-col gap-3 border border-gray-200 p-5">
        <h2 className="font-bold">방송에서 지켜 주세요</h2>
        <p className="text-sm leading-relaxed">{request.guide}</p>
      </section>
    </div>
  );
}
