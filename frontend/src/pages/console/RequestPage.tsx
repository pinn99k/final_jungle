import { useParams } from "react-router";
import {
  type BroadcastRequest,
  hasApplied,
  useRequest,
} from "../../api/requests";
import { sampleHost } from "../../api/sampleUser";
import { ApplyDialog } from "../../components/ApplyDialog";
import { Badge } from "../../components/Badge";
import { ConsolePage } from "../../components/ConsolePage";
import { RequestInfo } from "../../components/RequestInfo";

export function RequestPage() {
  const { id = "" } = useParams();
  const { data: request, error } = useRequest(id);
  if (error)
    return <ConsolePage title="의뢰 상세">{error.message}</ConsolePage>;
  if (!request) return null;
  return (
    <ConsolePage title={request.title} description={request.company}>
      <div className="grid items-start gap-6 lg:grid-cols-[1fr_320px]">
        <RequestInfo request={request} />
        <aside className="flex flex-col items-start gap-3 border border-gray-200 p-5">
          <h2 className="font-bold">지원 안내</h2>
          <p className="text-sm text-gray-500">
            선정된 뒤 취소하면 이 의뢰는 다시 모집 중이 돼요.
          </p>
          <MyStatus request={request} />
        </aside>
      </div>
    </ConsolePage>
  );
}

// 이 의뢰에서 지금 내가 할 수 있는 것
function MyStatus({ request }: { request: BroadcastRequest }) {
  const { confirmed } = request;
  if (confirmed)
    return confirmed.host === sampleHost ? (
      <Badge>선정됨</Badge>
    ) : (
      <Badge tone="muted">모집 끝</Badge>
    );
  if (!hasApplied(request, sampleHost))
    return <ApplyDialog request={request} />;
  return (
    <>
      <Badge tone="muted">지원함</Badge>
      <p className="text-sm">기업이 선정하면 '내 방송'에 나와요.</p>
    </>
  );
}
