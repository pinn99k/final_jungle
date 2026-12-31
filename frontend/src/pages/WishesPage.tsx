import { useState } from "react";
import { BuyerOnly } from "../auth/BuyerOnly";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { ProductCard } from "../products/ProductCard";
import { won } from "../ui/format";
import { Button, CARD_GRID, LinkButton, Notice, PageTitle } from "../ui/parts";
import { useWishes, useWishIds } from "../wish/useWish";

/** 찜한 상품을 최근순으로 모아 보고 가격 인하와 품절 상태를 확인한다(R-828). */
export function WishesPage() {
  return (
    <>
      <PageTitle>찜한 상품</PageTitle>
      <BuyerOnly>
        <Wishes />
      </BuyerOnly>
    </>
  );
}

function Wishes() {
  const buyerId = useMember()!.id;
  const { wishes, error, refetch, lost } = useWishes(buyerId);
  const { isWished } = useWishIds();
  // 이 화면에서 해제했다가 다시 찜한 상품은 새 가격이 기준이므로 이전 인하 문구를 숨긴다.
  const [unwishedOnce, setUnwishedOnce] = useState<Set<number>>(
    () => new Set(),
  );

  if (lost === "FORBIDDEN") {
    return (
      <Notice
        action={<Button onClick={() => location.reload()}>새로 고치기</Button>}
      >
        로그인한 계정이 바뀌었어요.
      </Notice>
    );
  }
  if (lost) {
    return <Notice action={<LoginLink />}>다시 로그인해 주세요.</Notice>;
  }
  if (!wishes) {
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  if (wishes.items.length === 0) {
    return (
      <Notice action={<LinkButton to="/shop">상품 둘러보기</LinkButton>}>
        아직 찜한 상품이 없어요.
      </Notice>
    );
  }

  return (
    <ul className={CARD_GRID}>
      {wishes.items.map((item) => {
        const wished = isWished(item.productId, true);
        const drop = unwishedOnce.has(item.productId) ? 0 : item.priceDrop;
        return (
          <li key={item.productId} className="min-w-0">
            <ProductCard
              product={{
                id: item.productId,
                name: item.name,
                imageUrl: item.imageUrl,
                price: item.currentPrice,
                soldOut: item.soldOut,
              }}
              to={`/products/${item.productId}`}
              seller={item.companyNickname}
              highlightNote={
                drop > 0 ? `찜한 뒤 ${won(drop)} 내렸어요` : undefined
              }
              note={item.soldOut ? "품절되어 지금은 살 수 없어요" : undefined}
              dimmed={!wished}
              fallbackWished
              onWishSettled={(next) => {
                if (!next) {
                  setUnwishedOnce((prev) => new Set(prev).add(item.productId));
                }
              }}
            />
          </li>
        );
      })}
    </ul>
  );
}
