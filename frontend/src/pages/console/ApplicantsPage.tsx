import { useParams } from "react-router";
import { isBusy, useBroadcasts } from "../../api/broadcasts";
import {
  type Applicant,
  type BroadcastRequest,
  useRequest,
  useSelectHost,
} from "../../api/requests";
import { Badge } from "../../components/Badge";
import { Button } from "../../components/Button";
import { ConfirmDialog } from "../../components/ConfirmDialog";
import { ConsolePage } from "../../components/ConsolePage";
import { RequestInfo } from "../../components/RequestInfo";
import { dateTime } from "../../components/dateTime";

// 기업이 자기 의뢰의 지원자를 보고 한 명을 선정한다.
export function ApplicantsPage() {
  const { id = "" } = useParams();
  const { data: request, error } = useRequest(id);
  if (error) return <ConsolePage title="지원자">{error.message}</ConsolePage>;
  if (!request) return null;
  const { title, applicants, confirmed } = request;
  return (
    <ConsolePage
      title={title}
      description={confirmed ? "모집이 끝났어요." : "모집 중이에요."}
    >
      <div className="grid items-start gap-6 lg:grid-cols-[1fr_400px]">
        <section className="flex min-w-0 flex-col gap-3">
          <h2 className="font-bold">지원자 {applicants.length}명</h2>
          {applicants.length === 0 && (
            <p className="text-sm text-gray-500">
              아직 지원한 쇼호스트가 없어요.
            </p>
          )}
          <ul className="flex flex-col gap-3">
            {applicants.map((applicant) => (
              <ApplicantCard
                key={applicant.host}
                applicant={applicant}
                request={request}
              />
            ))}
          </ul>
        </section>
        <RequestInfo request={request} />
      </div>
    </ConsolePage>
  );
}

type CardProps = { applicant: Applicant; request: BroadcastRequest };

function ApplicantCard({ applicant, request }: CardProps) {
  const { host, intro } = applicant;
  const { confirmed } = request;
  const { data: broadcasts = [] } = useBroadcasts();
  const { mutate: select, error } = useSelectHost(request);
  const busy = !confirmed && isBusy(broadcasts, host, request);
  return (
    <li className="flex flex-col gap-4 border border-gray-200 p-5 md:flex-row md:items-center md:justify-between">
      <div className="flex min-w-0 flex-col gap-1">
        <h3 className="font-bold">{host}</h3>
        <p className="text-sm break-words">{intro}</p>
        {busy && (
          <p className="text-[13px] text-gray-500">
            이 시간에 확정된 다른 방송이 있어 선정할 수 없어요.
          </p>
        )}
        {error && (
          <p role="alert" className="text-[13px] text-danger">
            {error.message}
          </p>
        )}
      </div>
      {confirmed?.host === host && <Badge>선정됨</Badge>}
      {!confirmed && (
        <ConfirmDialog
          trigger={
            <Button
              disabled={busy}
              aria-label={`${host} 선정하기`}
              className="shrink-0"
            >
              선정하기
            </Button>
          }
          title={`${host} 쇼호스트를 선정할까요?`}
          description={`${dateTime(request.startsAt)} 방송이 확정되고 모집이 끝나요.`}
          confirmLabel="선정"
          onConfirm={() => select(host)}
        />
      )}
    </li>
  );
}
