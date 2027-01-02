import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { useState } from "react";
import { Link, useLocation } from "react-router";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import type { MyProduct } from "../api/products";
import { myProductsQuery, submissionsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { HoldAppeal } from "../products/HoldAppeal";
import { ChangeSheet } from "../products/ChangeSheet";
import { Badges } from "../ui/Badges";
import { comma, won, toKoreanInput } from "../ui/format";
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
  const member = useMember();
  const { lost, token } = useNotificationSession();
  if (lost || !member)
    return (
      <Notice onRetry={() => location.reload()}>
        로그인 정보가 바뀌었어요. 새로고침해 주세요.
      </Notice>
    );
  return (
    <CompanyProducts key={member.id} companyId={member.id} token={token} />
  );
}

function CompanyProducts({
  companyId,
  token,
}: {
  companyId: number;
  token?: string;
}) {
  const { data: products, error, refetch } = useQuery(myProductsQuery);
  const { state } = useLocation();
  const reviews = useInfiniteQuery(submissionsQuery(companyId, token));
  const submissions = reviews.data?.pages.flatMap((page) => page.submissions);
  const [changing, setChanging] = useState<MyProduct>();

  if (!products && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!products) return <Notice>불러오는 중</Notice>;
  if (products.length === 0 && submissions?.length === 0) {
    return (
      <Notice>
        올린 상품이 없어요. 상품을 올리면 첫 화면과 방송에서 보여 줄 수 있어요.
      </Notice>
    );
  }
  // 방문 기록에는 번호만 남긴다. 제출 직후에도 현재 계정의 목록에 있는 경우에만 결과를 표시한다.
  const published = products.find((p) => p.id === state?.published);
  const received = submissions?.find(
    (p) => p.submissionId === state?.submitted && p.status === "PENDING",
  );
  return (
    <>
      {(published || received) && (
        <p
          role="status"
          className="mb-5 rounded-xl bg-brand-50 px-4 py-4 text-body-15 font-semibold break-keep wrap-anywhere text-brand-900"
        >
          {published
            ? "검수를 통과해 상품이 공개됐어요."
            : received?.originalId
              ? "이의제기를 접수했어요. 재심사 결과는 여기서 확인할 수 있어요."
              : "검수를 요청했어요. 승인 전까지 구매자에게 보이지 않아요."}
        </p>
      )}
      {reviews.error && !reviews.isFetchNextPageError ? (
        <Notice onRetry={reviews.refetch}>
          검수 결과를 불러오지 못했어요.
        </Notice>
      ) : !submissions ? (
        <Notice>검수 결과를 불러오는 중이에요.</Notice>
      ) : (
        submissions.length > 0 && (
          <section aria-label="검수 결과" className="mb-8">
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-title-16 font-bold">검수 결과</h2>
              <Button
                tone="plain"
                disabled={reviews.isFetching}
                onClick={() => {
                  void reviews.refetch();
                  void refetch();
                }}
              >
                새로고침
              </Button>
            </div>
            <ul className="divide-y divide-gray-200">
              {submissions.map((item) => (
                <li
                  key={item.submissionId ?? `product-${item.productId}`}
                  className="grid grid-cols-[4rem_minmax(0,1fr)] gap-x-2 py-4 text-body-15"
                >
                  <strong
                    className={
                      item.status === "APPROVED"
                        ? "text-success"
                        : item.status === "PENDING"
                          ? "text-gray-500"
                          : "text-danger"
                    }
                  >
                    {
                      {
                        APPROVED: item.holdAppealStatus ? "판매 재개" : "승인",
                        PENDING: item.originalId ? "재심사 중" : "검수 중",
                        HELD: "판매 중지",
                        REJECTED: item.originalId ? "반려 유지" : "반려",
                      }[item.status]
                    }
                  </strong>
                  <div className="grid gap-1 wrap-anywhere">
                    <b>{item.name}</b>
                    <span className="text-caption-13 text-gray-500">
                      {toKoreanInput(new Date(item.createdAt)).replace(
                        "T",
                        " ",
                      )}{" "}
                      {item.submissionId === null ? "등록" : "접수"}
                    </span>
                    {item.originalId && (
                      <div className="grid gap-1 text-body-14 whitespace-pre-wrap">
                        <strong>이의제기 · 원래 접수 #{item.originalId}</strong>
                        <p className="text-gray-500">
                          최초 반려 사유 · {item.originalReason}
                        </p>
                        {item.approvalReason && (
                          <p>재심사 승인 사유 · {item.approvalReason}</p>
                        )}
                      </div>
                    )}
                    {item.status === "HELD" || item.holdAppealStatus ? (
                      <HoldAppeal
                        key={item.holdActionId}
                        item={item}
                        companyId={companyId}
                      />
                    ) : item.status === "REJECTED" ? (
                      <>
                        <p className="mt-1 text-body-14 break-keep whitespace-pre-wrap">
                          {item.originalId && "재심사 반려 사유 · "}
                          {item.reason}
                        </p>
                        <p className="text-body-14 break-keep text-gray-500">
                          반려된 상품은 공개되지 않아요. 판매 가능한 상품은
                          안내에 맞춰 사진과 정보를 다시 올려 주세요.
                        </p>
                        {!item.originalId && item.submissionId && (
                          <LinkButton
                            className="mt-2 justify-self-start"
                            to={`/products/new?appeal=${item.submissionId}`}
                          >
                            이의제기
                          </LinkButton>
                        )}
                      </>
                    ) : item.status === "APPROVED" ? null : (
                      <p className="text-body-14 break-keep text-gray-500">
                        운영자가 확인하고 있어요. 승인되면 공개 상품에 표시돼요.
                      </p>
                    )}
                  </div>
                </li>
              ))}
            </ul>
            {reviews.hasNextPage && (
              <Button
                className="w-full"
                tone="plain"
                disabled={reviews.isFetching}
                onClick={() => void reviews.fetchNextPage()}
              >
                {reviews.isFetchingNextPage
                  ? "불러오는 중…"
                  : reviews.isFetchNextPageError
                    ? "이전 검수 내역 다시 불러오기"
                    : "검수 내역 더 보기"}
              </Button>
            )}
          </section>
        )
      )}
      {products.length > 0 && (
        <>
          {!!submissions?.length && (
            <h2 className="mb-3 text-title-16 font-bold">공개 상품</h2>
          )}
          <ListFilter
            items={products}
            label="상품 재고"
            filters={[
              {
                key: "stocked",
                name: "재고 있음",
                accepts: (p) => p.stock > 0,
              },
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
                      <div className="flex flex-wrap items-center justify-end gap-2">
                        {stock > 0 && (
                          <LinkButton
                            to={`/products/${id}/presenter`}
                            className="shrink-0 px-3!"
                            aria-label={`${name} AI 방송`}
                          >
                            AI 방송
                          </LinkButton>
                        )}

                        <Button
                          tone="plain"
                          aria-label={`${name} 가격·재고 바꾸기`}
                          onClick={() => setChanging(product)}
                        >
                          가격·재고 바꾸기
                        </Button>
                      </div>
                    </li>
                  );
                })}
              </ul>
            )}
          </ListFilter>
        </>
      )}
      {changing && (
        <ChangeSheet
          product={changing}
          onClose={() => setChanging(undefined)}
        />
      )}
    </>
  );
}
