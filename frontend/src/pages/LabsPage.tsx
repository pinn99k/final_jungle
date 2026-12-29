import { DemoLineup } from "../broadcast/DemoLineup";
import {
  demoChapters,
  demoDuration,
  demoProducts,
  scenes,
} from "../broadcast/demoTimeline";
import { elapsed } from "../ui/format";
import { PlayIcon } from "../ui/icons";
import { LinkButton } from "../ui/parts";
import scientist from "./scientist.webp";
import "./labs.css";

/** 시연에 들어가기 전에는 정지 사진과 목차만 보인다. */
export function LabsPage() {
  return (
    <div>
      <h1 className="mb-4 flex min-h-11 items-center text-heading-24 font-extrabold md:text-heading-28">
        실험실
      </h1>
      <section
        aria-labelledby="timeline-lab"
        className="lab-feature relative isolate grid overflow-hidden rounded-2xl md:grid-cols-2 md:items-center"
      >
        <div
          className="lab-photos relative mx-auto w-full max-w-128"
          aria-hidden="true"
        >
          {demoProducts.map((product) => (
            <img
              key={product.name}
              className="lab-print"
              src={product.image}
              alt=""
              width="320"
              height="570"
            />
          ))}
          <img
            src={scientist}
            alt=""
            width="520"
            height="416"
            className="lab-scientist absolute"
          />
        </div>
        <div className="relative px-6 pb-7 break-keep md:col-start-1 md:row-start-1 md:py-10 md:pr-2 md:pl-8 lg:py-14 lg:pl-14">
          <h2
            id="timeline-lab"
            className="text-display-40 font-black lg:text-display-48"
          >
            AI <span className="text-brand-600">타임라인</span>
          </h2>
          <p className="mt-2 text-caption-13 font-bold text-brand-600 tabular-nums lg:text-body-15">
            녹화 방송 {elapsed(demoDuration * 1000)} · 상품{" "}
            {demoProducts.length}개 · 장면 {scenes.length}개
          </p>
          <p className="mt-4 max-w-100 text-body-15 leading-relaxed font-medium lg:mt-6 lg:text-title-16 lg:leading-relaxed">
            비누 향이나 치약 성분이 궁금하세요?
            <br />
            AI가 미리 만든 목차에서 시간을 누르면
            <br className="hidden md:block" /> 그 설명부터 볼 수 있어요.
          </p>
          <LinkButton
            to="/demo/ai-timeline"
            tone="primary"
            className="mt-5 min-h-14 w-full gap-2 md:w-auto md:min-w-58 lg:mt-7"
          >
            <PlayIcon className="size-5" /> AI 타임라인 체험하기
          </LinkButton>
          <p className="mt-3 text-caption-13 font-medium md:text-body-14">
            모의 구매만 가능하며 실제 결제는 없어요.
          </p>
        </div>
      </section>
      <section aria-labelledby="lab-topics" className="mt-8 md:mt-10">
        <h2
          id="lab-topics"
          className="text-heading-20 font-extrabold md:text-heading-24"
        >
          상품별 주제 미리보기
        </h2>
        <ul className="mt-3 grid divide-y divide-gray-200 border-y border-gray-200 md:grid-cols-3 md:divide-x md:divide-y-0 md:py-5">
          {demoChapters.map(({ product, topics }, i) => (
            <li
              key={product.name}
              className="flex items-start gap-3 py-4 md:flex-col md:px-5 md:py-0 md:first:pl-0 md:last:pr-0 lg:flex-row lg:gap-4 lg:px-6"
            >
              <span
                aria-hidden="true"
                className={`grid size-10 shrink-0 place-items-center rounded-full text-title-16 font-black tabular-nums ${["bg-peach text-fruit-ink", "bg-brand-50 text-brand-600", "bg-mint text-leaf"][i]}`}
              >
                {String(i + 1).padStart(2, "0")}
              </span>
              <div>
                <h3 className="text-title-16 font-extrabold">{product.name}</h3>
                <p className="mt-1.5 text-body-14 leading-relaxed break-keep text-gray-500">
                  {topics.map(([topic]) => topic).join(" · ")}
                </p>
              </div>
            </li>
          ))}
        </ul>
      </section>
      <DemoLineup />
    </div>
  );
}
