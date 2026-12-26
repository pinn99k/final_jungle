import { type FormEvent, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import { bookBroadcast, type Host } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import type { MyProduct } from "../api/products";
import { hostsQuery, myBroadcastsQuery, myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { ProductPicker } from "../studio/ProductPicker";
import { fromKoreanInput, koreanInput } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, Notice, PageTitle } from "../ui/parts";

/** 기업이 방송을 예약하는 화면. */
export function BookingPage() {
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-lg">
        <PageTitle>방송 예약하기</PageTitle>
        <Booking />
      </div>
    </CompanyOnly>
  );
}

const YEAR_MS = 365 * 24 * 60 * 60 * 1000;

function Booking() {
  const hosts = useQuery(hostsQuery);
  const products = useQuery(myProductsQuery);

  if (hosts.data && products.data) {
    return <BookingForm hosts={hosts.data} products={products.data} />;
  }
  const error = hosts.error ?? products.error;
  if (error) {
    const again = () => {
      hosts.refetch();
      products.refetch();
    };
    return <Notice onRetry={again}>{error.message}</Notice>;
  }
  return <Notice>불러오는 중</Notice>;
}

function BookingForm({
  hosts,
  products,
}: {
  hosts: Host[];
  products: MyProduct[];
}) {
  const navigate = useNavigate();
  const queries = useQueryClient();
  const [title, setTitle] = useState("");
  const [time, setTime] = useState("");
  const [hostId, setHostId] = useState("");
  const [picked, setPicked] = useState<number[]>([]);
  // 서버와 같이 1년 안만 고르게 한다. 연도를 다섯 자리로 적는 것도 여기서 막힌다.
  const [[earliest, latest]] = useState(() => {
    const now = Date.now();
    return [koreanInput(new Date(now)), koreanInput(new Date(now + YEAR_MS))];
  });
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
      () => {
        queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey });
        navigate("/studio");
      },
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
          max={latest}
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
