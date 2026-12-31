import { Link } from "react-router";
import { RecentReplays } from "../broadcast/ReplayList";
import { DemoLineup } from "../broadcast/DemoLineup";
import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { FULL_LIST } from "../broadcast/StageParts";
import { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { CategoryRow } from "../products/CategoryRow";
import { PopularProducts } from "../products/PopularProducts";
import { ProductList } from "../products/ProductList";
import { SearchResults } from "../search/SearchResults";
import { useSentence } from "../search/useSentence";
import { useMember } from "../auth/member";
import { AllIcon, NextIcon, SpeakerIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import scientist from "./scientist.webp";
import "./market.css";

/** 첫 화면. 찾은 문장은 주소에 담아, 방송을 보고 뒤로 와도 결과가 그대로 있다. */
export function HomePage() {
  const sentence = useSentence();
  const member = useMember();

  if (sentence) return <SearchResults key={sentence} sentence={sentence} />;
  return (
    <div className="market-home">
      <h1 className="sr-only">SALGU 첫 화면</h1>
      {member?.role === "ADMIN" && (
        <nav
          aria-label="운영자 바로가기"
          className="mb-5 flex flex-wrap items-center gap-x-4 rounded-xl bg-brand-50 px-3 text-body-14 font-bold text-brand-600 sm:px-5"
        >
          <span className="mr-auto text-gray-900 max-sm:hidden">운영 콘솔</span>
          <Link
            to="/admin?view=ended"
            className={`inline-flex min-h-11 items-center gap-2 hover:underline ${FOCUS}`}
          >
            <AllIcon className="size-5" />
            끝난 방송
          </Link>
          <Link
            to="/admin?view=speech"
            className={`inline-flex min-h-11 items-center gap-2 hover:underline ${FOCUS}`}
          >
            <SpeakerIcon className="size-5" />
            음성 인식(STT) 설정
          </Link>
        </nav>
      )}
      <LiveBroadcasts />
      <RecentReplays />
      <CategoryRow />
      <PopularProducts />
      <Demos />
      <LabsBand />
      <NewProducts />
    </div>
  );
}

export function ShopPage() {
  // 두 상품 목록의 방송 표시를 한 번에 갱신한다.
  useLiveBroadcasts();
  return (
    <div className="market-home">
      <h1 className="sr-only">상품</h1>
      <CategoryRow />
      <PopularProducts />
      <NewProducts />
    </div>
  );
}

function NewProducts() {
  return (
    <section aria-labelledby="new-products" className="mt-10 md:mt-14">
      <h2
        id="new-products"
        className="mb-4 text-heading-24 font-extrabold md:text-heading-28"
      >
        신상품
      </h2>
      <ProductList empty="아직 올라온 상품이 없어요." />
    </section>
  );
}

/** 켜진 방송이 적으면 모의 방송이 맨 위에 있다. 여기서 한 번 더 늘어놓지 않는다. */
function Demos() {
  const { data: broadcasts, error } = useLiveBroadcasts();
  // 한 번도 못 읽었거나, 0개인데 다시 읽기에 실패하면 맨 위가 실패 안내라 여기에 둔다.
  const onTop = broadcasts?.length ? broadcasts.length < FULL_LIST : !error;
  if (onTop) return null;
  return <DemoLineup preview />;
}

function LabsBand() {
  return (
    <Link
      to="/labs"
      className={`group mt-10 flex min-h-20 items-center gap-3 rounded-2xl bg-brand-50 py-1 pr-3 pl-2 hover:bg-brand-100 motion-safe:transition-colors md:mt-14 md:min-h-24 md:gap-5 md:px-6 ${FOCUS}`}
    >
      <img
        src={scientist}
        width="520"
        height="416"
        alt=""
        className="w-20 shrink-0 md:w-28"
      />
      <span className="flex min-w-0 flex-1 flex-col gap-x-4 gap-y-0.5 break-keep md:flex-row md:items-center">
        <b className="text-title-16 font-extrabold text-brand-600 md:text-heading-24">
          실험실
        </b>
        <b className="text-body-15 font-bold md:text-heading-20">
          AI 타임라인 체험
        </b>
        <span className="text-caption-13 font-medium text-gray-500 md:text-body-15">
          궁금한 상품 설명부터 골라 보세요
        </span>
      </span>
      <span className="grid size-10 shrink-0 place-items-center rounded-full bg-gray-900 text-white">
        <NextIcon className="size-5" />
      </span>
    </Link>
  );
}
