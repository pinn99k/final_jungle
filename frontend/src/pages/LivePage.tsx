import { Check } from "lucide-react";
import { useEffect } from "react";
import { useParams } from "react-router";
import { useProduct } from "../api/products";
import { sampleEvents, sampleProduct } from "../api/sample";
import { BuySheet } from "../components/BuySheet";
import { Price } from "../components/Price";
import { ChatPanel } from "../live/ChatPanel";
import { ViewerNotice } from "../live/ViewerNotice";
import { useLiveStore } from "../live/store";

const isSample = import.meta.env.MODE === "sample";

export function LivePage() {
  const { id = "" } = useParams();
  const markPurchased = useLiveStore((state) => state.markPurchased);
  const purchased = useLiveStore((state) => state.purchased);
  // 지금 소개 중인 상품 번호는 실시간 계약(#59)이 정해지면 서버에서 받는다.
  const product = useProduct(String(sampleProduct.id), isSample).data;

  useEffect(() => {
    const { receive, reset } = useLiveStore.getState();
    if (isSample) sampleEvents.forEach(receive);
    return reset;
  }, [id]);

  return (
    <div className="flex h-full flex-col lg:flex-row">
      <div className="flex shrink-0 flex-col lg:min-w-0 lg:flex-1">
        <div className="flex aspect-video items-center justify-center bg-black text-sm text-dark-muted lg:aspect-auto lg:flex-1">
          영상 자리 (IVS 플레이어)
        </div>
        <ViewerNotice />
        {product && (
          <div className="flex items-center justify-between gap-4 bg-white p-4 text-gray-900">
            <div className="flex min-w-0 flex-col gap-1">
              <p className="truncate text-sm">{product.name}</p>
              <Price product={product} />
            </div>
            {purchased ? (
              <p className="flex shrink-0 items-center gap-1 font-bold text-success">
                <Check size={20} aria-hidden /> 구매함
              </p>
            ) : (
              <BuySheet product={product} onPaid={markPurchased} />
            )}
          </div>
        )}
      </div>
      <div className="flex min-h-0 flex-1 lg:w-[360px] lg:flex-none">
        <ChatPanel />
      </div>
    </div>
  );
}
