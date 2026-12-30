import { useState } from "react";
import { Link } from "react-router";
import { useQuery } from "@tanstack/react-query";
import type { MyProduct } from "../api/products";
import { myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { ChangeSheet } from "../products/ChangeSheet";
import { Badges } from "../ui/Badges";
import { comma, won } from "../ui/format";
import { ListFilter } from "../ui/ListFilter";
import { NextIcon } from "../ui/icons";
import { Button, FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 기업이 올린 상품을 보고 가격과 재고를 바꾸는 화면. */
export function ProductsPage() {
  return (
    <CompanyOnly>
      <div className="desk-page">
        <PageTitle
          action={
            <LinkButton to="/products/new" tone="primary">
              상품 올리기
            </LinkButton>
          }
        >
          상품
        </PageTitle>
        <MyProducts />
      </div>
    </CompanyOnly>
  );
}

function MyProducts() {
  const { data: products, error, refetch } = useQuery(myProductsQuery);
  const [changing, setChanging] = useState<MyProduct>();

  if (!products && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!products) return <Notice>불러오는 중</Notice>;
  if (products.length === 0) {
    return (
      <Notice>
        올린 상품이 없어요. 상품을 올리면 첫 화면과 방송에서 보여 줄 수 있어요.
      </Notice>
    );
  }
  return (
    <>
      <ListFilter
        items={products}
        label="상품 재고"
        filters={[
          { key: "stocked", name: "재고 있음", accepts: (p) => p.stock > 0 },
          { key: "soldout", name: "품절", accepts: (p) => p.stock === 0 },
        ]}
      >
        {(visible) => (
          <ul className="work-list inventory-list">
            {visible.map((product) => {
              const { id, name, imageUrl, price, stock } = product;
              return (
                <li key={id}>
                  <Link
                    to={`/products/${id}`}
                    className={`inventory-row ${FOCUS}`}
                  >
                    <span className="work-thumbnail">
                      <img loading="lazy" src={imageUrl} alt="" />
                    </span>
                    <b className="inventory-name">{name}</b>
                    <b className="inventory-price">{won(price)}</b>
                    <span className="inventory-stock">
                      {stock > 0 ? (
                        `재고 ${comma(stock)}개`
                      ) : (
                        <Badges soldOut />
                      )}
                    </span>
                    <NextIcon className="size-4 text-gray-500" />
                  </Link>
                  <Button
                    tone="plain"
                    aria-label={`${name} 가격과 재고 바꾸기`}
                    onClick={() => setChanging(product)}
                  >
                    가격·재고 바꾸기
                  </Button>
                </li>
              );
            })}
          </ul>
        )}
      </ListFilter>
      {changing && (
        <ChangeSheet
          product={changing}
          onClose={() => setChanging(undefined)}
        />
      )}
    </>
  );
}
