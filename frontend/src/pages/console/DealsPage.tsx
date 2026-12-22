import { type Broadcast, useBroadcasts } from "../../api/broadcasts";
import { type Deal, companyDeals } from "../../api/deals";
import { sampleCompany } from "../../api/sampleUser";
import { Badge } from "../../components/Badge";
import { ConsolePage } from "../../components/ConsolePage";
import { DealDialog } from "../../components/DealDialog";
import { Price } from "../../components/Price";
import { ProductImage } from "../../components/ProductImage";

export function DealsPage() {
  const { data: broadcasts = [] } = useBroadcasts();
  const deals = companyDeals(broadcasts, sampleCompany);
  return (
    <ConsolePage
      title="한정 딜"
      action={<DealDialog broadcasts={broadcasts} />}
    >
      {deals.length > 0 ? (
        <table className="w-full text-left text-sm">
          <thead className="border-y border-gray-200 text-[13px] text-gray-500">
            <tr>
              <th className="py-3 font-normal">상품 · 방송</th>
              <th className="hidden px-3 font-normal lg:table-cell">딜 가격</th>
              <th className="px-3 text-right font-normal">남은 수량</th>
              <th className="w-20 text-right font-normal">상태</th>
            </tr>
          </thead>
          <tbody>
            {deals.map((deal) => (
              <Row key={`${deal.broadcast.id}-${deal.product.id}`} {...deal} />
            ))}
          </tbody>
        </table>
      ) : (
        <p className="text-sm text-gray-500">아직 만든 딜이 없어요.</p>
      )}
    </ConsolePage>
  );
}

// 좁은 화면에서는 가격 칸을 숨기고 상품 이름 아래에 둔다.
function Row({ broadcast, product }: Deal) {
  return (
    <tr className="border-b border-gray-200">
      <td className="py-3">
        <div className="flex items-center gap-3">
          <ProductImage product={product} className="size-14" />
          <div className="flex min-w-0 flex-col gap-1">
            <p>{product.name}</p>
            <div className="lg:hidden">
              <Price product={product} />
            </div>
            <p className="text-[13px] text-gray-500">{broadcast.title}</p>
          </div>
        </div>
      </td>
      <td className="hidden px-3 lg:table-cell">
        <Price product={product} />
      </td>
      <td className="px-3 text-right whitespace-nowrap tabular-nums">
        <b>{product.remaining}</b>
        <span className="text-gray-500"> / {product.dealQuantity}</span>
      </td>
      <td className="text-right">
        <DealState status={broadcast.status} remaining={product.remaining} />
      </td>
    </tr>
  );
}

type StateProps = { status: Broadcast["status"]; remaining: number | null };

function DealState({ status, remaining }: StateProps) {
  if (status === "ENDED") return <Badge tone="muted">종료</Badge>;
  if (remaining === 0) return <Badge tone="muted">품절</Badge>;
  if (status === "LIVE") return <Badge>진행 중</Badge>;
  return <Badge tone="muted">예정</Badge>;
}
