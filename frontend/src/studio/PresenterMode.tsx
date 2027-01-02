import { useQuery } from "@tanstack/react-query";
import { aiAvailabilityQuery } from "../api/queries";
import { Button, LinkButton, PageTitle } from "../ui/parts";
import { withProducts } from "./picked";
import { leadText } from "./startTime";

type Props = {
  ids: number[];
  canStart: boolean;
  onChange: () => void;
  onStart: () => void;
};

export function PresenterMode({ ids, canStart, onChange, onStart }: Props) {
  // 준비하는 동안 예약 접수 여부가 바뀔 수 있다. 즉시 방송은 조회를 기다리지 않는다.
  const ai = useQuery({
    ...aiAvailabilityQuery,
    refetchOnMount: "always",
    retry: false,
  });
  const available =
    ai.data?.open && !ai.isFetching && !ai.isError ? ai.data : undefined;
  return (
    <>
      <PageTitle
        action={
          <Button tone="plain" onClick={onChange}>
            상품 변경
          </Button>
        }
      >
        방송 방식 선택
      </PageTitle>
      <div className="mx-auto max-w-2xl break-keep">
        <h2 className="text-heading-20 font-extrabold">
          상품 {ids.length}개를 확인했어요
        </h2>
        <section className="mt-6 grid gap-3">
          <h3 className="text-title-16 font-bold">
            AI가 정해진 시각에 시작해요
          </h3>
          <p className="text-body-15 text-gray-600">
            방송 제목과 시각을 정하면 AI가 대본을 작성해요. 대본을 검토하고
            승인하면 PC를 꺼도 예약한 시각에 방송이 시작돼요.
          </p>
          {available ? (
            <>
              <p className="text-body-14 text-gray-500">
                지금부터 {leadText(available.leadMinutes)} 뒤로 예약할 수
                있어요. 시청자는 상품 사진을 눌러 등록된 3D를 볼 수 있어요.
              </p>
              <LinkButton
                tone="primary"
                to={withProducts("/studio/ai/new", ids)}
              >
                예약 방송
              </LinkButton>
            </>
          ) : (
            <>
              <p role="status" className="text-body-14 text-gray-600">
                {ai.isFetching
                  ? "예약 가능 여부를 확인하고 있어요."
                  : ai.isError
                    ? "예약 가능 여부를 확인하지 못했어요."
                    : "지금은 예약 방송을 받지 않아요."}
              </p>
              <Button disabled>예약 방송</Button>
              {ai.isError && !ai.isFetching && (
                <Button tone="plain" onClick={() => void ai.refetch()}>
                  다시 확인하기
                </Button>
              )}
            </>
          )}
        </section>
        <div className="mt-6 grid gap-3 border-t border-gray-200 pt-6">
          {canStart ? (
            <>
              <h3 className="text-title-16 font-bold">PC에서 직접 시작해요</h3>
              <p className="text-body-15 text-gray-600">
                세 줄 대본을 미리 보고 승인한 뒤 바로 방송할 수 있어요. 방송이
                끝날 때까지 PC와 진행 창을 켜 두세요.
              </p>
              <Button tone="plain" onClick={onStart}>
                즉시 방송
              </Button>
            </>
          ) : (
            <p className="text-body-14 text-gray-500">
              PC에서 바로 방송하려면 재고가 있는 상품 한 개만 골라 주세요.
            </p>
          )}
        </div>
      </div>
    </>
  );
}
