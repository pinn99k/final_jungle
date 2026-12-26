import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { PageTitle, Todo } from "../ui/parts";

export function HomePage() {
  return (
    <>
      <PageTitle>첫 화면</PageTitle>
      <Todo flow="플로우 9. 문장으로 방송 찾기">찾는 칸과 결과</Todo>
      <LiveBroadcasts />
    </>
  );
}
