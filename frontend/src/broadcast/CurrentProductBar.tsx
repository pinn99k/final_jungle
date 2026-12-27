import type { BroadcastProduct } from "../api/broadcasts";
import { won } from "../ui/format";

type Props = {
  product: BroadcastProduct | undefined;
  onOpen: () => void;
};

/** 영상 바로 아래에 늘 보이는, 지금 소개하는 상품. 누르면 영상을 보면서 자세한 정보를 읽는다. */
export function CurrentProductBar({ product, onOpen }: Props) {
  if (!product) {
    // 첫 상품을 소개하는 순간 아래의 채팅이 밀리지 않게 같은 높이를 비워 둔다.
    return (
      <p className="flex h-20 items-center bg-dark-panel px-4 text-body-14 text-dark-muted">
        아직 소개하는 상품이 없어요
      </p>
    );
  }
  return (
    <button
      type="button"
      onClick={onOpen}
      className="flex h-20 w-full items-center gap-3 bg-dark-panel px-4 py-2 text-left focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-dark-text"
    >
      <img
        src={product.imageUrl}
        alt=""
        className="size-14 shrink-0 bg-dark-placeholder object-cover"
      />
      <span className="min-w-0 flex-1">
        <span className="block text-caption-12 text-brand-400">
          지금 소개 중
        </span>
        <span className="block truncate text-body-14">{product.name}</span>
        <b className="block text-body-15 tabular-nums">{won(product.price)}</b>
      </span>
      <span className="shrink-0 text-body-14 underline">상품 정보</span>
    </button>
  );
}
