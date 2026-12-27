import { useQuery } from "@tanstack/react-query";
import type { ProductDetail } from "../api/products";
import { productQuery } from "../api/queries";
import { ProductFacts } from "../products/ProductFacts";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { CartIcon } from "../ui/icons";
import { LinkButton, Missing, Notice } from "../ui/parts";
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

  if (!product) {
    if (error?.code === "NOT_FOUND") {
      return <Missing>없는 상품이에요.</Missing>;
    }
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  const { name, imageUrl, price, companyNickname, soldOut, broadcasts } =
    product;
  return (
    <article className="grid gap-6 md:grid-cols-2 md:gap-10">
      <img
        src={imageUrl}
        alt={name}
        // 휴대폰에서는 사진이 화면 폭을 다 쓴다. 상품을 끝까지 볼 수 있는 곳은 여기뿐이라 자르지 않는다.
        className="-mx-4 -mt-4 aspect-square w-[calc(100%+2rem)] max-w-none bg-gray-100 object-contain md:m-0 md:w-full md:rounded-xl"
      />
      <div className="min-w-0">
        <p className="text-body-14 text-gray-500">{companyNickname}</p>
        <h1 className="mt-1 text-heading-20 font-bold break-keep wrap-anywhere md:text-heading-24">
          {name}
        </h1>
        <p className="my-3 text-heading-28 font-extrabold tabular-nums">
          {won(price)}
        </p>
        <Badges onAir={broadcasts.length > 0} soldOut={soldOut} />
        {/* 방송을 거치지 않고 사는 자리. 구매 창(OrderSheet)은 방송 안에서만 열린다. */}
        <div className="mt-5 grid grid-cols-2 gap-2">
          <Soon feature="R-812" className="min-h-14">
            <CartIcon />
            장바구니
          </Soon>
          <Soon feature="R-803" className="min-h-14">
            구매
          </Soon>
        </div>
        <Broadcasts broadcasts={broadcasts} outdated={error !== null} />
        <Facts product={product} />
      </div>
    </article>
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
      className="mt-6 rounded-xl bg-gray-100 p-4 md:p-6"
    >
      <h2 id="product-broadcasts" className="mb-3 text-title-16 font-bold">
        이 상품이 나오는 방송
      </h2>
      {outdated && (
        <p role="status" className="mb-3 text-body-14 text-warning">
          새로 불러오지 못했어요. 방송이 끝났을 수 있어요.
        </p>
      )}
      {broadcasts.length === 0 ? (
        <p className="text-body-14">지금은 이 상품이 나오는 방송이 없어요.</p>
      ) : (
        <ul className="grid gap-4">
          {broadcasts.map(({ id, title, hostNickname }, index) => (
            <li key={id} className="grid gap-3">
              <div className="wrap-anywhere">
                <b className="block text-body-15">{title}</b>
                <span className="text-body-14">{hostNickname}</span>
              </div>
              <LinkButton
                to={`/broadcasts/${id}`}
                aria-label={`${title} 방송 들어가기`}
                // 딥 틸 버튼은 한 화면에 하나다. 가장 최근에 켠 방송에만 쓴다.
                tone={index === 0 ? "primary" : "plain"}
                className="min-h-14"
              >
                방송 들어가기
              </LinkButton>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function Facts({ product }: { product: ProductDetail }) {
  if (!product.material && !product.care && !product.sizeGuide) return null;

  return (
    <section
      aria-labelledby="product-facts"
      className="mt-8 border-t border-gray-200 pt-6"
    >
      <h2 id="product-facts" className="mb-3 text-title-16 font-bold">
        상품 정보
      </h2>
      <ProductFacts
        product={product}
        className="gap-x-4 gap-y-3 text-body-15 leading-relaxed"
      />
    </section>
  );
}
