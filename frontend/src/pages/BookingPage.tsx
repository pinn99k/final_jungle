import { type FormEvent, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import { bookBroadcast, type Host } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import type { MyProduct } from "../api/products";
import { hostsQuery, myBroadcastsQuery, myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { useMember } from "../auth/member";
import { ProductPicker } from "../studio/ProductPicker";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 기업이 자기 상품으로 직접 방송하는 화면. 고르고 나면 카메라를 확인하고 켜는 화면으로 간다. */
export function GoLivePage() {
  const member = useMember();
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-160">
        <PageTitle>지금 방송하기</PageTitle>
        {member && <GoLive me={member.id} />}
      </div>
    </CompanyOnly>
  );
}

function GoLive({ me }: { me: number }) {
  const products = useQuery(myProductsQuery);
  if (products.data) return <BookingForm me={me} products={products.data} />;
  if (products.error) {
    return <Notice onRetry={products.refetch}>{products.error.message}</Notice>;
  }
  return <Notice>불러오는 중</Notice>;
}

/** 기업이 쇼호스트에게 방송을 맡기는 화면. */
export function BookingPage() {
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-160">
        <PageTitle
          action={
            <LinkButton to="/recruitments/new">모집 글 올리기</LinkButton>
          }
        >
          쇼호스트에게 맡기기
        </PageTitle>
        <Booking />
      </div>
    </CompanyOnly>
  );
}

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

/** 직접 켤 때는 자기 번호(me)를, 맡길 때는 고를 쇼호스트(hosts)를 받는다. */
type FormProps = { products: MyProduct[] } & (
  { me: number; hosts?: undefined } | { me?: undefined; hosts: Host[] }
);

function BookingForm({ me, hosts, products }: FormProps) {
  const navigate = useNavigate();
  const queries = useQueryClient();
  const [title, setTitle] = useState("");
  const [hostId, setHostId] = useState("");
  const [picked, setPicked] = useState<number[]>([]);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<ApiError>();

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setSending(true);
    setError(undefined);
    bookBroadcast({
      title,
      hostId: me ?? Number(hostId),
      productIds: picked,
    }).then(
      ({ id }) => {
        queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey });
        // 뒤로 가기로 돌아와 같은 방송을 또 만들지 않게 이 화면을 기록에서 바꾼다.
        if (me) navigate(`/studio/${id}`, { replace: true });
        else navigate("/studio");
      },
      (failure: ApiError) => {
        setError(failure);
        setSending(false);
      },
    );
  };

  return (
    <form onSubmit={submit} className="grid gap-6">
      <Field label="방송 제목">
        <input
          name="title"
          required
          maxLength={100}
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          className={INPUT}
        />
      </Field>
      {hosts && (
        <Field label="쇼호스트">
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
        </Field>
      )}
      <fieldset>
        <legend className="text-caption-13 font-bold">
          소개할 상품 <span className="font-normal text-gray-500">(선택)</span>
        </legend>
        <p className="mb-3 text-caption-13 text-gray-500">
          위에 있는 것부터 소개해요.
        </p>
        <ProductPicker
          products={products}
          picked={picked}
          onChange={setPicked}
        />
      </fieldset>
      <div className="grid gap-3">
        <Button type="submit" disabled={sending} className="min-h-14">
          {sending ? "준비하는 중" : me ? "다음: 카메라 확인" : "맡기기"}
        </Button>
        {error && <FieldError>{error.message}</FieldError>}
      </div>
    </form>
  );
}
