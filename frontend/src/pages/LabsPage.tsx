import { demoDuration, demoProducts, scenes } from "../broadcast/demoTimeline";
import { elapsed } from "../ui/format";
import { PlayIcon } from "../ui/icons";
import { LinkButton, PageTitle } from "../ui/parts";

export function LabsPage() {
  return (
    <>
      <PageTitle>실험실</PageTitle>
      <section
        aria-labelledby="timeline-lab"
        className="grid items-center gap-6 md:grid-cols-2 md:gap-8 lg:gap-12"
      >
        <div className="grid aspect-video grid-cols-3 gap-1 overflow-hidden rounded-xl bg-gray-100">
          {demoProducts.map(({ name, image }) => (
            <img
              key={name}
              src={image}
              alt={name}
              className="h-full min-h-0 w-full object-cover"
            />
          ))}
        </div>
        <div className="break-keep">
          <h2
            id="timeline-lab"
            className="text-heading-20 font-bold md:text-heading-24"
          >
            AI 타임라인
          </h2>
          <p className="mt-2 text-body-14 text-gray-500">
            녹화 방송 {elapsed(demoDuration * 1000)} · 상품{" "}
            {demoProducts.length}개 · 장면 {scenes.length}개
          </p>
          <p className="mt-4 max-w-md text-body-15">
            비누의 향이나 치약의 성분이 궁금하다면 AI가 미리 만든 목차에서
            시간을 눌러 보세요. 해당 설명부터 재생돼요.
          </p>
          <p className="mt-2 text-body-14 text-gray-500">
            모의 구매만 가능하며 실제 결제는 없어요.
          </p>
          <LinkButton
            to="/demo/ai-timeline"
            tone="primary"
            className="mt-6 min-h-14 w-full gap-2 md:w-auto"
          >
            <PlayIcon className="size-5" />
            AI 타임라인 체험하기
          </LinkButton>
        </div>
      </section>
    </>
  );
}
