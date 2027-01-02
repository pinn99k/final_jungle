import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router";
import type { ApiError } from "../api/client";
import { RECRUITMENTS_KEY, recruitmentQuery } from "../api/queries";
import { closeRecruitment, type Recruitment } from "../api/recruitments";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { Applicants } from "../recruitments/Applicants";
import { ApplyForm } from "../recruitments/ApplyForm";
import { RecruitmentBadge } from "../ui/Badges";
import { ConfirmButton } from "../ui/ConfirmButton";
import { FieldError } from "../ui/Field";
import { koreanDay, koreanTime, won } from "../ui/format";
import { FOCUS, Missing, Notice, PageTitle } from "../ui/parts";

/** 모집 글 하나. 쇼호스트는 조건을 보고 지원하고, 올린 기업은 지원자를 보고 마감한다. */
export function RecruitmentPage({ id }: { id: number }) {
  const { data, error, refetch } = useQuery(recruitmentQuery(id));

  if (data) return <Detail recruitment={data} />;
  if (error?.code === "UNAUTHORIZED") {
    return (
      <div className="text-center">
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LoginLink />
      </div>
    );
  }
  if (error?.code === "FORBIDDEN") {
    return <Notice>쇼호스트와 기업만 볼 수 있는 화면이에요.</Notice>;
  }
  if (error?.code === "NOT_FOUND")
    return <Missing>없는 모집 글이에요.</Missing>;
  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
  return <Notice>불러오는 중</Notice>;
}

function Detail({ recruitment }: { recruitment: Recruitment }) {
  const member = useMember();
  const {
    companyNickname,
    broadcastOn,
    pay,
    description,
    applyUntil,
    open,
    application,
  } = recruitment;
  return (
    <article className="brief-page">
      <PageTitle>{koreanDay(broadcastOn)} 방송</PageTitle>
      <p className="-mt-3 mb-7 flex flex-wrap items-center gap-2 text-body-15 font-semibold wrap-anywhere text-gray-500">
        <RecruitmentBadge open={open} />
        {companyNickname}
      </p>
      <div className="brief-layout">
        <div className="min-w-0">
          <dl className="brief-terms">
            <dt className="text-gray-500">보수</dt>
            <dd className="font-bold tabular-nums">{won(pay)}</dd>
            <dt className="text-gray-500">지원 마감</dt>
            <dd className="tabular-nums">{koreanTime(applyUntil)}</dd>
          </dl>
          <h2 className="mt-8 mb-2 text-heading-20 font-bold">
            원하는 방송 모습
          </h2>
          <p className="text-body-15 leading-relaxed break-keep wrap-anywhere whitespace-pre-line">
            {description}
          </p>
          <h2 className="mt-8 mb-2 text-heading-20 font-bold">소개할 상품</h2>
          <Products products={recruitment.products} />
        </div>
        <div className="brief-responses">
          {member?.role === "COMPANY" && (
            <Applicants
              id={recruitment.id}
              productIds={recruitment.products.map(({ id }) => id)}
            />
          )}
          {application && <MyApplication {...application} />}
          <div className="grid min-w-0 gap-4">
            {member?.role === "COMPANY" && open && (
              <CloseButton id={recruitment.id} />
            )}
            {member?.role === "SHOWHOST" && !application && (
              <ApplyForm
                showhostId={member.id}
                id={recruitment.id}
                open={open}
              />
            )}
            {!open && (
              <p className="text-center text-body-15 text-gray-500">
                모집이 마감됐어요.
              </p>
            )}
          </div>
        </div>
      </div>
    </article>
  );
}

/** 지원한 뒤에 쇼호스트에게 남는 것. */
function MyApplication({
  message,
  appliedAt,
}: NonNullable<Recruitment["application"]>) {
  return (
    <section className="rounded-xl bg-brand-50 p-5">
      <h2 className="text-title-16 font-bold text-brand-600">지원했어요</h2>
      <p className="mt-1 block text-body-14 text-gray-500 tabular-nums">
        {koreanTime(appliedAt)}
      </p>
      {message && (
        <p className="mt-3 text-body-15 break-keep wrap-anywhere whitespace-pre-line">
          {message}
        </p>
      )}
    </section>
  );
}

function Products({ products }: Pick<Recruitment, "products">) {
  return (
    <ol className="divide-y divide-gray-200 border-y border-gray-200">
      {products.map(({ id, name, imageUrl, price }) => (
        <li key={id}>
          <Link
            to={`/products/${id}`}
            className={`flex items-center gap-4 py-3 hover:bg-gray-50 ${FOCUS}`}
          >
            <span className="work-thumbnail size-16 shrink-0">
              <img src={imageUrl} alt="" className="size-full" />
            </span>
            <span className="min-w-0 flex-1 break-keep wrap-anywhere">
              <span className="line-clamp-2 text-body-15 font-bold">
                {name}
              </span>
              <span className="text-body-14 text-gray-500 tabular-nums">
                {won(price)}
              </span>
            </span>
          </Link>
        </li>
      ))}
    </ol>
  );
}

function CloseButton({ id }: { id: number }) {
  const queries = useQueryClient();
  const close = useMutation<Recruitment, ApiError>({
    mutationFn: () => closeRecruitment(id),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: (closed) => {
      queries.setQueryData(recruitmentQuery(id).queryKey, closed);
      queries.invalidateQueries({ queryKey: RECRUITMENTS_KEY });
    },
  });
  return (
    <>
      <ConfirmButton
        tone="plain"
        isBusy={close.isPending}
        busyLabel="마감하는 중"
        title="모집을 마감할까요?"
        about="쇼호스트의 목록에서 사라지고 더는 지원을 받지 않아요. 마감한 글은 다시 열 수 없어요."
        cancel="계속 모집하기"
        confirm="마감하기"
        confirmTone="danger"
        onConfirm={() => close.mutate()}
      >
        모집 마감하기
      </ConfirmButton>
      {close.error && <FieldError>{close.error.message}</FieldError>}
    </>
  );
}
