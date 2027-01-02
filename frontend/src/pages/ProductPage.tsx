import { DetailLoading } from "../ui/Loading";
import { usePageTitle } from "../app/usePageTitle";
import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useId, useState } from "react";
import { flushSync } from "react-dom";
import { Link } from "react-router";
import type { ProductDetail } from "../api/products";
import { StoreIcon } from "../ui/StoreIcon";
import { koreanTime } from "../ui/format";
import type { PublicShow } from "../api/showcase";
import { replaysQuery, productQuery, productQaQuery } from "../api/queries";
import { AiManager } from "../broadcast/AiManager";
import { AskButton, ProductQa } from "../products/ProductQa";
import { AddedBar } from "../cart/AddedBar";
import { ProductActions } from "../cart/ProductActions";
import { useAddToCart } from "../cart/useAddToCart";
import { ProductDescription } from "../products/ProductDescription";
import { productName, descriptionParts } from "../products/productCopy";
import { FactTable } from "../products/FactTable";
import { AskSeller } from "../inquiry/AskSeller";
import { InquiryList } from "../inquiry/InquiryList";
import { ProductQas } from "../inquiry/ProductQas";
import { ProductPhotos } from "../products/ProductPhotos";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { SolidPlay } from "../broadcast/StageParts";
import { NextIcon, UserIcon } from "../ui/icons";
import { FOCUS, LinkButton, Missing, Notice } from "../ui/parts";

const CHECK_MS = 10_000;

/** 상품 상세. 로그인하지 않아도 본다. */
export function ProductPage({ id }: { id: number }) {
  const {
    data: product,
    error,
    refetch,
  } = useQuery({
    ...productQuery(id),
    // 끝난 방송으로 들어가지 않게, 방송 중이면 열어 둔 동안 다시 읽는다.
    refetchInterval: ({ state }) =>
      state.data?.broadcasts.length ? CHECK_MS : false,
    // 다른 창에 있다가 돌아오면 그사이 켜지거나 끝난 방송을 맞춘다.
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
  });

  usePageTitle(product?.name ?? "상품 상세");
  const replays = useQuery(replaysQuery(id));
  const cart = useAddToCart();
  const qa = useQuery(productQaQuery);
  const [askingId, ask] = useState<number>();
  const [tab, setTab] = useState({ id, index: 0 });
  const select = (index: number) => setTab({ id, index });
  if (!product) {
    if (error?.code === "NOT_FOUND") {
      return <Missing>없는 상품이에요.</Missing>;
    }
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <DetailLoading />;
  }
  const { name, imageUrl, extraImageUrls, price, origin, broadcasts } = product;
  const { intro, body } = descriptionParts(product.description);
  return (
    // 넓은 화면에서는 왼쪽의 사진과 정보를 내려 읽는 동안 오른쪽의 가격과 구매가 남는다.
    <article className="product-detail">
      <ProductPhotos
        key={id}
        name={name}
        urls={[imageUrl, ...extraImageUrls]}
      />
      <div className="detail-summary min-w-0">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
          {product.companyId ? (
            <Link
              to={`/profiles/${product.companyId}`}
              title={product.companyNickname}
              className={`group inline-flex min-h-11 min-w-0 max-w-full items-center gap-2 rounded-xl bg-brand-50 px-3 text-body-14 font-bold text-brand-600 hover:bg-brand-100 motion-safe:transition-colors sm:px-4 ${FOCUS}`}
            >
              <StoreIcon />
              <span className="truncate font-extrabold text-gray-900 md:text-body-15">
                {product.companyNickname}
              </span>
              <span aria-hidden className="h-3.5 w-px shrink-0 bg-brand-400" />
              <span className="inline-flex shrink-0 items-center gap-1 group-hover:underline">
                판매자 페이지로 가기
                <NextIcon className="size-4" />
              </span>
            </Link>
          ) : (
            <span className="text-body-14 font-bold wrap-anywhere text-gray-500 md:text-body-15">
              {product.companyNickname}
            </span>
          )}
          <Badges onAir={broadcasts.length > 0} soldOut={product.soldOut} />
        </div>
        <h1 className={`mt-3 font-extrabold ${NAME}`}>
          {productName(name, product.companyNickname)}
        </h1>
        {origin && <Origin {...origin} openInfo={() => select(0)} />}
        <p className="detail-price mt-4 font-extrabold tabular-nums">
          {won(price)}
        </p>
        {qa.data === true ? (
          <AskButton product={product} onAsk={() => ask(id)} />
        ) : (
          qa.data === undefined && qa.isError && <AiManager />
        )}
        {intro && (
          <p className="detail-intro mt-5 text-body-15 leading-relaxed break-keep wrap-anywhere md:text-title-16 md:leading-relaxed">
            {intro}
          </p>
        )}
        {(broadcasts.length > 0 || !replays.data?.length) && (
          <Broadcasts broadcasts={broadcasts} outdated={error !== null} />
        )}
        {replays.data?.length ? (
          <ProductReplays key={`replays-${id}`} shows={replays.data} />
        ) : (
          replays.error && (
            <button
              className={`min-h-11 text-body-14 text-gray-500 hover:underline ${FOCUS}`}
              onClick={() => void replays.refetch()}
            >
              다시보기 목록 다시 불러오기
            </button>
          )
        )}
        <ProductActions key={id} product={product} cart={cart} />
        <AddedBar added={cart} />
      </div>
      <Details
        key={`details-${id}`}
        product={product}
        body={body}
        active={tab.id === id ? tab.index : 0}
        select={select}
      />
      {askingId === id && (
        <ProductQa product={product} onClose={() => ask(undefined)} />
      )}
    </article>
  );
}

/** 이름과 원산지의 글자. 원산지는 이름보다 작거나 색이 다르면 안 된다(원산지표시법 시행규칙 별표 3). */
const NAME = "detail-name break-keep wrap-anywhere";
const ORIGIN_ID = "origin";

function Origin({
  label,
  value,
  openInfo,
}: NonNullable<ProductDetail["origin"]> & { openInfo: () => void }) {
  if (value) return <p className={`mt-1 ${NAME}`}>원산지 {value}</p>;
  return (
    <Link
      to={`#${ORIGIN_ID}`}
      // Link는 화면만 옮긴다. 초점도 옮겨야 화면 낭독기가 그 줄을 읽고, 탭이 거기서 이어진다.
      onClick={() => {
        flushSync(openInfo);
        document.getElementById(ORIGIN_ID)?.focus({ preventScroll: true });
      }}
      className={`inline-flex min-h-11 items-center text-body-15 underline underline-offset-4 ${FOCUS}`}
    >
      원산지는 ‘{label}’에 있어요
    </Link>
  );
}

/** 기업이 적은 정보와 설명. 비어 있는 구역은 제목까지 뺀다. */
function Details({
  product,
  body,
  active,
  select,
}: {
  product: ProductDetail;
  body: string;
  active: number;
  select: (index: number) => void;
}) {
  const group = useId();
  const tabs = ["상품 정보", "구매자 후기", "문의"];
  const { features, notices, origin } = product;
  return (
    <div className="detail-content min-w-0">
      <div
        role="tablist"
        aria-label="상품 상세"
        className="flex border-b border-gray-200"
      >
        {tabs.map((label, index) => (
          <button
            key={label}
            type="button"
            role="tab"
            id={group + "-tab-" + index}
            aria-controls={group + "-panel-" + index}
            aria-selected={index === active}
            tabIndex={index === active ? 0 : -1}
            className={`min-h-13 flex-1 cursor-pointer border-b-2 text-body-15 font-bold whitespace-nowrap ${index === active ? "border-gray-900 text-gray-900" : "border-transparent text-gray-500 hover:text-gray-900"} ${FOCUS}`}
            onClick={() => select(index)}
            onKeyDown={(event) => {
              const next = (
                {
                  ArrowRight: (index + 1) % tabs.length,
                  ArrowLeft: (index + tabs.length - 1) % tabs.length,
                  Home: 0,
                  End: tabs.length - 1,
                } as Record<string, number>
              )[event.key];
              if (next === undefined) return;
              event.preventDefault();
              select(next);
              document.getElementById(group + "-tab-" + next)?.focus();
            }}
          >
            {label}
          </button>
        ))}
      </div>
      {tabs.map((label, index) => (
        <div
          key={label}
          id={group + "-panel-" + index}
          role="tabpanel"
          aria-labelledby={group + "-tab-" + index}
          hidden={index !== active}
          tabIndex={0}
          className={"pt-7 " + FOCUS}
        >
          {index === 0 ? (
            <div className="grid min-w-0 gap-9">
              {features.length > 0 && (
                <Section title="상품 정보">
                  <FactTable facts={features} />
                </Section>
              )}
              {body && (
                <Section title="상품 설명">
                  <ProductDescription text={body} />
                </Section>
              )}
              {notices.length > 0 && (
                <Section title="필수 표기 정보">
                  <FactTable
                    facts={notices}
                    anchor={
                      origin
                        ? { label: origin.label, id: ORIGIN_ID }
                        : undefined
                    }
                  />
                </Section>
              )}
              <ProductQas product={product} />
            </div>
          ) : index === 1 ? (
            <p className="py-10 text-center text-body-15 text-gray-500">
              후기 기능을 준비하고 있어요.
            </p>
          ) : (
            active === index && (
              <div className="grid min-w-0 gap-5">
                <AskSeller product={product} />
                <InquiryList scope={product.id} />
              </div>
            )
          )}
        </div>
      ))}
    </div>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  const id = useId();
  return (
    <section aria-labelledby={id}>
      <h2 id={id} className="mb-4 text-heading-20 font-extrabold">
        {title}
      </h2>
      {children}
    </section>
  );
}

function Broadcasts({
  broadcasts,
  outdated,
}: Pick<ProductDetail, "broadcasts"> & {
  /** 새로 읽지 못해 방송이 이미 끝났을 수 있다. */
  outdated: boolean;
}) {
  return (
    <section
      aria-labelledby="product-broadcasts"
      className="product-airtime"
      data-live={broadcasts.length > 0}
    >
      <h2 id="product-broadcasts" className="text-body-14 font-bold">
        {broadcasts.length ? "이 상품이 나오는 방송" : "방송 안내"}
      </h2>
      {broadcasts.length === 0 && (
        <div className="mt-1 flex flex-wrap items-center justify-between gap-x-2">
          <p className="text-body-14 break-keep text-gray-500">
            지금은 이 상품을 소개하는 방송이 없어요.
          </p>
          <Link
            to="/"
            className={`inline-flex min-h-11 items-center gap-1 text-body-14 font-bold hover:text-brand-600 ${FOCUS}`}
          >
            라이브 둘러보기
            <NextIcon className="size-4" />
          </Link>
        </div>
      )}
      {outdated && (
        <p
          role="status"
          className="mt-3 rounded-md bg-warning-soft px-2 py-1 text-body-14 text-warning"
        >
          새로 불러오지 못했어요. 방송이 끝났을 수 있어요.
        </p>
      )}
      {broadcasts.map((broadcast, index) => (
        <div
          key={broadcast.id}
          className={index ? "mt-5 border-t border-brand-600/15 pt-4" : ""}
        >
          <Program broadcast={broadcast} />
          <LinkButton
            to={`/broadcasts/${broadcast.id}`}
            aria-label={`${broadcast.title} 방송 들어가기`}
            tone={index === 0 ? "primary" : "plain"}
            className="mt-5 w-full min-h-12 gap-2 lg:min-h-14"
          >
            <SolidPlay />
            방송 들어가기
          </LinkButton>
        </div>
      ))}
    </section>
  );
}

function Program({
  broadcast,
}: {
  broadcast: ProductDetail["broadcasts"][number];
}) {
  return (
    <div className="mt-2 break-keep wrap-anywhere">
      <b className="block text-title-16 font-extrabold lg:text-heading-20">
        {broadcast.title}
      </b>
      <span className="mt-1 flex items-center gap-1 text-caption-13">
        <UserIcon className="size-4" />
        {broadcast.hostNickname}
      </span>
    </div>
  );
}

function ProductReplays({ shows }: { shows: PublicShow[] }) {
  function row(show: PublicShow) {
    return (
      <Link
        key={show.id}
        to={`/broadcasts/${show.id}`}
        className={`group flex min-h-14 items-center gap-3 rounded-lg py-2 ${FOCUS}`}
      >
        <span className="grid size-10 shrink-0 place-items-center rounded-full bg-brand-50 text-brand-600 group-hover:bg-brand-100">
          <SolidPlay />
        </span>
        <span className="min-w-0 flex-1">
          <b className="block truncate text-body-15 group-hover:underline">
            {show.title}
          </b>
          <span className="block truncate text-caption-13 text-gray-500">
            {show.hostNickname} · {koreanTime(show.startedAt)}
          </span>
        </span>
        <NextIcon className="size-4 shrink-0" />
      </Link>
    );
  }
  return (
    <section aria-label="이 상품 방송 다시보기" className="product-airtime">
      <h2 className="mb-1 text-title-16 font-extrabold">
        이 상품 방송 다시보기
      </h2>
      {row(shows[0])}
      {shows.length > 1 && (
        <details className="group/replays">
          <summary
            className={`flex min-h-11 cursor-pointer items-center justify-center rounded-lg bg-gray-100 text-body-14 font-bold hover:bg-gray-200 ${FOCUS}`}
          >
            <span className="group-open/replays:hidden">
              지난 방송 {shows.length - 1}개 더 보기
            </span>
            <span className="hidden group-open/replays:inline">
              지난 방송 접기
            </span>
          </summary>
          <div className="max-h-56 overflow-y-auto px-1 py-1">
            {shows.slice(1).map(row)}
          </div>
        </details>
      )}
    </section>
  );
}
