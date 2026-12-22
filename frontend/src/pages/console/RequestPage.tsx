import { useParams } from "react-router";
import { hasApplied, sampleHost, useRequest } from "../../api/requests";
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
          {hasApplied(request, sampleHost) && (
            <Badge tone="muted">지원함</Badge>
          )}
        </aside>
      </div>
    </ConsolePage>
  );
}
