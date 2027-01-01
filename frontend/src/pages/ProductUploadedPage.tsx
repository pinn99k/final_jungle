import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router";
import { aiAvailabilityQuery, myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { withProducts } from "../studio/picked";
import { won } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { FOCUS, LinkButton, Missing, Notice, PageTitle } from "../ui/parts";

/** 상품을 올린 바로 뒤. 쇼호스트를 구할지 AI에게 맡길지 나란히 놓고 고른다(R-1001). */
export function ProductUploadedPage({ id }: { id: number }) {
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-160">
        <Uploaded id={id} />
      </div>
    </CompanyOnly>
  );
}

const TO_HOST = {
  path: "/recruitments/new",
  name: "쇼호스트 구하기",
  about: "모집 글을 올리고 지원한 사람을 봐요.",
};
const TO_AI = {
  path: "/studio/ai/new",
  name: "AI에게 맡기기",
  about: "정한 시각에 AI가 방송해요. 대본은 먼저 보여 드려요.",
};

function Uploaded({ id }: { id: number }) {
  const { data, error, isFetching, refetch } = useQuery(myProductsQuery);
  const { data: ai, isPending } = useQuery(aiAvailabilityQuery);
  const product = data?.find((each) => each.id === id);
  if (!product) {
    // 방금 올린 상품은 앞서 읽어 둔 목록에 없다. 다시 읽을 때까지 기다린다.
    if (isFetching) return <Notice>불러오는 중</Notice>;
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Missing>없는 상품이에요.</Missing>;
  }
  // 맡기는 길이 뒤늦게 끼어들면 누르려던 버튼이 아래로 옮겨 간다.
  if (isPending) return <Notice>불러오는 중</Notice>;
  return (
    <>
      <PageTitle>상품을 올렸어요</PageTitle>
      <p className="mb-4 text-body-14 text-gray-500" role="status">
        검수를 통과해 상품이 공개됐어요.
      </p>
      <div className="mb-8 flex items-center gap-4">
        <img
          src={product.imageUrl}
          alt=""
          className="size-16 shrink-0 rounded-lg bg-gray-100 object-cover"
        />
        <span className="min-w-0 break-keep wrap-anywhere">
          <b className="line-clamp-2 text-body-15">{product.name}</b>
          <span className="text-body-14 text-gray-500 tabular-nums">
            {won(product.price)}
          </span>
        </span>
      </div>
      <h2 className="mb-3 text-title-16 font-extrabold">
        이 상품을 방송에서 팔아 볼까요?
      </h2>
      <ul className="mb-6 grid gap-3 sm:grid-cols-2">
        {[TO_HOST, ...(ai?.open ? [TO_AI] : [])].map(
          ({ path, name, about }) => (
            <li key={path}>
              <Link
                to={withProducts(path, [id])}
                className={`flex h-full items-center gap-3 rounded-xl border border-gray-300 p-4 hover:bg-gray-50 ${FOCUS}`}
              >
                <span className="min-w-0 flex-1 break-keep">
                  <b className="block text-title-16">{name}</b>
                  <span className="mt-1 block text-body-14 text-gray-500">
                    {about}
                  </span>
                </span>
                <NextIcon className="size-4 shrink-0 text-gray-500" />
              </Link>
            </li>
          ),
        )}
      </ul>
      <LinkButton to="/products">나중에 하기</LinkButton>
    </>
  );
}
