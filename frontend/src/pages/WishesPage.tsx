import { useState } from "react";
import type { WishItem, WishList } from "../api/wishes";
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

/**
 * 이번 방문에서 보여 준 카드와 서버 최신 목록을 합친다.
 * 이미 해제해 둔 카드는 서버 재조회로 사라지지 않게 자리에 남기고, 새로 저장된 상품은 앞에 붙인다.
 */
function mergeWishes(previous: WishItem[], server: WishItem[]): WishItem[] {
  if (previous.length === 0) return server;
  const byId = new Map(server.map((item) => [item.productId, item]));
  const seen = new Set(previous.map((item) => item.productId));
  const added = server.filter((item) => !seen.has(item.productId));
  const kept = previous.map((item) => byId.get(item.productId) ?? item);
  return [...added, ...kept];
}

function Wishes() {
  const buyerId = useMember()!.id;
  const { wishes, error, refetch, lost } = useWishes(buyerId);
  const { isWished } = useWishIds();
  // 이 화면에서 해제했다가 다시 찜한 상품은 새 가격이 기준이므로 이전 인하 문구를 숨긴다.
  const [unwishedOnce, setUnwishedOnce] = useState<Set<number>>(
    () => new Set(),
  );
  const [kept, setKept] = useState<{
    source: WishList | undefined;
    items: WishItem[];
  }>({ source: undefined, items: [] });

  const items =
    wishes && wishes !== kept.source
      ? mergeWishes(kept.items, wishes.items)
      : kept.items;
  if (wishes && wishes !== kept.source) {
    setKept({ source: wishes, items });
  }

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
  if (items.length === 0) {
    return (
      <Notice action={<LinkButton to="/shop">상품 둘러보기</LinkButton>}>
        아직 찜한 상품이 없어요.
      </Notice>
    );
  }

  return (
    <ul className={CARD_GRID}>
      {items.map((item) => {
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
