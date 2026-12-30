import { DemoLineup } from "../broadcast/DemoLineup";
import { demoDuration, demoProducts, scenes } from "../broadcast/demoTimeline";
import { covers } from "../broadcast/home/covers";
import { SolidPlay } from "../broadcast/StageParts";
import { elapsed } from "../ui/format";
import { LinkButton, PageTitle } from "../ui/parts";
import "./labs.css";

/** 본편의 영상을 내려받지 않고 먼저 볼 수 있는 장면을 소개한다. */
export function LabsPage() {
  return (
    <div className="labs-page">
      <PageTitle>실험실</PageTitle>
      <section className="lab-feature" aria-labelledby="timeline-lab">
        <img src={covers.set.photo} alt="" fetchPriority="high" />
        <div className="lab-copy">
          <span className="lab-length tabular-nums">
            녹화 방송 {elapsed(demoDuration * 1000)} <span>·</span> 상품{" "}
            {demoProducts.length}개 <span>·</span> 장면 {scenes.length}개
          </span>
          <h2 id="timeline-lab">AI 타임라인</h2>
          <p>
            비누 향이나 치약 성분이 궁금하세요?
            <br />
            목차에서 시간을 누르면 해당 설명부터 볼 수 있어요.
          </p>
          <LinkButton tone="primary" to="/demo/ai-timeline">
            <SolidPlay /> 타임라인 체험하기
          </LinkButton>
          <small>체험 중에는 실제 결제가 이뤄지지 않아요.</small>
        </div>
      </section>
      <DemoLineup />
    </div>
  );
}
