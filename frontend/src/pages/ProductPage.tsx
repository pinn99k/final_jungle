import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useId } from "react";
import { Link } from "react-router";
import type { ProductDetail } from "../api/products";
import { productQuery } from "../api/queries";
import presenter from "../broadcast/presenter.webp";
import shopper from "../products/shopper.webp";
import { ProductDescription } from "../products/ProductDescription";
import { productName, descriptionParts } from "../products/productCopy";
import { FactTable } from "../products/FactTable";
import { ProductPhotos } from "../products/ProductPhotos";
import { Badges } from "../ui/Badges";
import { usePhotoTone } from "../products/usePhotoTone";
import { won } from "../ui/format";
import { CartIcon, PlayIcon, ProductsIcon, UserIcon } from "../ui/icons";
import { FOCUS, LinkButton, Missing, Notice } from "../ui/parts";
import { Soon } from "../ui/Soon";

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

  const { tone, samplePhoto } = usePhotoTone(product?.imageUrl);
  if (!product) {
    if (error?.code === "NOT_FOUND") {
      return <Missing>없는 상품이에요.</Missing>;
    }
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  const { name, imageUrl, extraImageUrls, price, origin, broadcasts } = product;
  const { intro, body } = descriptionParts(product.description);
  return (
    // 넓은 화면에서는 왼쪽의 사진과 정보를 내려 읽는 동안 오른쪽의 가격과 구매가 남는다.
    <article
      data-palette={tone}
      className="grid grid-cols-1 gap-y-6 md:grid-cols-2 md:grid-rows-[auto_1fr] md:gap-x-8 lg:gap-x-14"
    >
      <ProductPhotos
        onPhoto={samplePhoto}
        name={name}
        urls={[imageUrl, ...extraImageUrls]}
      />
      <div className="min-w-0 md:sticky md:top-22 md:col-start-2 md:row-span-2 md:row-start-1 md:self-start lg:pt-3">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <p className="flex items-center gap-1.5 text-body-14 font-extrabold wrap-anywhere photo-label md:text-body-15">
            <ProductsIcon className="size-4" /> {product.companyNickname}
          </p>
          <Badges onAir={broadcasts.length > 0} soldOut={product.soldOut} />
        </div>
        <h1 className={`mt-2 font-extrabold ${NAME}`}>
          {productName(name, product.companyNickname)}
        </h1>
        {origin && <Origin {...origin} />}
        <p className="mt-3 text-heading-28 font-extrabold tabular-nums lg:text-display-40">
          {won(price)}
        </p>
        {intro && (
          <p className="mt-4 text-body-15 leading-relaxed break-keep wrap-anywhere">
            {intro}
          </p>
        )}
        <Broadcasts broadcasts={broadcasts} outdated={error !== null} />
        {/* 방송을 거치지 않고 사는 자리. 구매 창(OrderSheet)은 방송 안에서만 열린다. */}
        <div className="mt-5 flex flex-wrap gap-3">
          <Soon feature="R-812" className="min-h-12 flex-1 bg-gray-50">
            <CartIcon />
            장바구니
          </Soon>
          <Soon feature="R-803" className="min-h-12 flex-1 bg-gray-50">
            구매
          </Soon>
        </div>
        <p className="mt-2 text-center text-caption-13 text-gray-500">
          장바구니와 바로 구매는 준비 중이에요.
        </p>
      </div>
      <Details product={product} body={body} />
    </article>
  );
}

/** 이름과 원산지의 글자. 원산지는 이름보다 작거나 색이 다르면 안 된다(원산지표시법 시행규칙 별표 3). */
const NAME = "text-heading-24 break-keep wrap-anywhere lg:text-heading-28";
const ORIGIN_ID = "origin";

function Origin({ label, value }: NonNullable<ProductDetail["origin"]>) {
  if (value) return <p className={`mt-1 ${NAME}`}>원산지 {value}</p>;
  return (
    <Link
      to={`#${ORIGIN_ID}`}
      // Link는 화면만 옮긴다. 초점도 옮겨야 화면 낭독기가 그 줄을 읽고, 탭이 거기서 이어진다.
      onClick={() =>
        document.getElementById(ORIGIN_ID)?.focus({ preventScroll: true })
      }
      className={`inline-flex min-h-11 items-center text-body-15 underline underline-offset-4 ${FOCUS}`}
    >
      원산지는 ‘{label}’에 있어요
    </Link>
  );
}

/** 기업이 적은 정보와 설명. 비어 있는 구역은 제목까지 뺀다. */
function Details({ product, body }: { product: ProductDetail; body: string }) {
  const { features, notices, origin } = product;
  return (
    <div className="grid min-w-0 content-start gap-10 empty:hidden">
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
            anchor={origin ? { label: origin.label, id: ORIGIN_ID } : undefined}
          />
        </Section>
      )}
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
      className={
        "mt-6 overflow-hidden rounded-2xl px-4 py-4 lg:px-5 photo-panel"
      }
    >
      <div className="flex items-center gap-3">
        <img
          src={broadcasts.length ? presenter : shopper}
          alt=""
          className={
            broadcasts.length
              ? "size-15 lg:size-20"
              : "h-16 w-20 shrink-0 object-contain lg:h-22 lg:w-26"
          }
        />
        <div>
          <h2
            id="product-broadcasts"
            className="text-body-14 font-bold photo-label"
          >
            이 상품이 나오는 방송
          </h2>
          {broadcasts.length === 0 && (
            <p className="mt-1 text-body-14 font-semibold break-keep">
              지금은 이 상품을 소개하는 방송이 없어요.
            </p>
          )}
          {broadcasts.length > 0 && <Program broadcast={broadcasts[0]} />}
        </div>
      </div>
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
          {index > 0 && <Program broadcast={broadcast} />}
          <LinkButton
            to={`/broadcasts/${broadcast.id}`}
            aria-label={`${broadcast.title} 방송 들어가기`}
            tone={index === 0 ? "primary" : "plain"}
            className="mt-3 w-full min-h-12 gap-2 lg:min-h-14"
          >
            <PlayIcon className="size-4" />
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
    <div className="mt-1 break-keep wrap-anywhere">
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
