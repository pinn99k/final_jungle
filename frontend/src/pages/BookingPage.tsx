import { type FormEvent, useState } from "react";
import { bookBroadcast, fetchHosts, type Host } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { fetchMyProducts, type MyProduct } from "../api/products";
import { navigate } from "../app/router";
import { useMember } from "../auth/member";
import { ProductPicker } from "../studio/ProductPicker";
import { fromKoreanInput, koreanInput } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

/** 기업이 방송을 예약하는 화면. */
export function BookingPage() {
  const member = useMember();

  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (member === null) {
    return (
      <>
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LinkButton to="/login">로그인</LinkButton>
      </>
    );
  }
  if (member.role !== "COMPANY") {
    return <Notice>기업만 볼 수 있는 화면이에요.</Notice>;
  }
  return (
    <div className="mx-auto max-w-lg">
      <PageTitle>방송 예약하기</PageTitle>
      <Booking />
    </div>
  );
}

const loadChoices = () => Promise.all([fetchHosts(), fetchMyProducts()]);

function Booking() {
  const { data, error, reload } = useLoad(loadChoices);

  if (error) return <Notice onRetry={reload}>{error.message}</Notice>;
  if (!data) return <Notice>불러오는 중</Notice>;
  const [hosts, products] = data;
  return <BookingForm hosts={hosts} products={products} />;
}

function BookingForm({
  hosts,
  products,
}: {
  hosts: Host[];
  products: MyProduct[];
}) {
  const [title, setTitle] = useState("");
  const [time, setTime] = useState("");
  const [hostId, setHostId] = useState("");
  const [picked, setPicked] = useState<number[]>([]);
  const [earliest] = useState(() => koreanInput(new Date()));
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<ApiError>();

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setSending(true);
    setError(undefined);
    bookBroadcast({
      title,
      scheduledAt: fromKoreanInput(time),
      hostId: Number(hostId),
      productIds: picked,
    }).then(
      () => navigate("/studio"),
      (failure: ApiError) => {
        setError(failure);
        setSending(false);
      },
    );
  };

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <label className="text-sm font-medium">
        제목
        <input
          name="title"
          required
          maxLength={100}
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          className={INPUT}
        />
      </label>
      <label className="text-sm font-medium">
        시각 (한국 시각)
        <input
          type="datetime-local"
          name="scheduledAt"
          required
          min={earliest}
          value={time}
          onChange={(event) => setTime(event.target.value)}
          className={INPUT}
        />
      </label>
      <label className="text-sm font-medium">
        쇼호스트
        <select
          name="hostId"
          required
          value={hostId}
          onChange={(event) => setHostId(event.target.value)}
          className={INPUT}
        >
          <option value="">고르세요</option>
          {hosts.map(({ id, nickname }) => (
            <option key={id} value={id}>
              {nickname}
            </option>
          ))}
        </select>
      </label>
      <fieldset>
        <legend className="mb-1 text-sm font-medium">
          소개할 상품 (위에 있는 것부터 소개해요)
        </legend>
        <ProductPicker
          products={products}
          picked={picked}
          onChange={setPicked}
        />
      </fieldset>
      {error && (
        <p role="alert" className="text-sm text-red-700">
          {error.message}
        </p>
      )}
      <Button type="submit" disabled={sending}>
        {sending ? "예약하는 중" : "예약하기"}
      </Button>
    </form>
  );
}
