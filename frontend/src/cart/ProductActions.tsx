import { useNavigate } from "react-router";
import type { ProductDetail } from "../api/products";
import { comma } from "../ui/format";
import { CartIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import type { useAddToCart } from "./useAddToCart";

type Props = {
  product: ProductDetail;
  cart: ReturnType<typeof useAddToCart>;
};

/** 상품 화면에서 담고 산다(R-803, R-812). 구매도 장바구니를 거친다. 사기 전에 수량과 낼 돈을 거기서 본다. */
export function ProductActions({ product, cart }: Props) {
  const navigate = useNavigate();
  // 색과 크기를 만들기 전에는 상품마다 하나뿐이다.
  const [option] = product.options;
  const put = (onAdded?: () => void) =>
    cart.add({ optionId: option.id, broadcastId: null }, product.name, onAdded);

  return (
    <>
      {!product.soldOut && (
        <p className="mt-1 text-body-14 text-gray-500 tabular-nums">
          {comma(option.stock)}개 남음
        </p>
      )}
      <div className="mt-5 grid grid-cols-2 gap-2">
        <Button
          tone="plain"
          disabled={product.soldOut}
          onClick={() => put()}
          className="min-h-14 gap-1.5 px-2!"
        >
          <CartIcon />
          장바구니 담기
        </Button>
        <Button
          disabled={product.soldOut}
          onClick={() =>
            put(() => navigate("/cart", { state: { only: option.id } }))
          }
          className="min-h-14"
        >
          {product.soldOut ? "품절" : "구매"}
        </Button>
      </div>
    </>
  );
}
