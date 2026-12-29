import { useRef } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router";
import type { ApiError } from "../api/client";
import { RECRUITMENTS_KEY, recruitmentQuery } from "../api/queries";
import { closeRecruitment, type Recruitment } from "../api/recruitments";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { RecruitmentBadge } from "../ui/Badges";
import { FieldError } from "../ui/Field";
import { koreanDay, koreanTime, won } from "../ui/format";
import { Button, FOCUS, Missing, Notice, PageTitle } from "../ui/parts";
import { Soon } from "../ui/Soon";

/** 모집 글 하나. 쇼호스트는 조건을 보고, 올린 기업은 마감한다. */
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
  const { companyNickname, broadcastOn, pay, description, applyUntil, open } =
    recruitment;
  return (
    <div className="mx-auto max-w-160">
      <PageTitle>{koreanDay(broadcastOn)} 방송</PageTitle>
      <p className="-mt-4 mb-6 flex items-center gap-2 text-body-14 text-gray-500">
        <RecruitmentBadge open={open} />
        {companyNickname}
      </p>
      <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 border-y border-gray-200 py-4 text-body-15">
        <dt className="text-gray-500">보수</dt>
        <dd className="font-bold tabular-nums">{won(pay)}</dd>
        <dt className="text-gray-500">지원 마감</dt>
        <dd className="tabular-nums">{koreanTime(applyUntil)}</dd>
      </dl>
      <h2 className="mt-8 mb-2 text-heading-20 font-bold">원하는 방송 모습</h2>
      <p className="text-body-15 leading-relaxed break-keep wrap-anywhere whitespace-pre-line">
        {description}
      </p>
      <h2 className="mt-8 mb-2 text-heading-20 font-bold">소개할 상품</h2>
      <Products products={recruitment.products} />
      <div className="mt-8 grid gap-3">
        {member?.role === "COMPANY" && open && (
          <CloseButton id={recruitment.id} />
        )}
        {member?.role === "SHOWHOST" && open && (
          <Soon feature="R-903" className="min-h-14">
            지원하기
          </Soon>
        )}
        {!open && (
          <p className="text-center text-body-15 text-gray-500">
            모집이 마감됐어요.
          </p>
        )}
      </div>
    </div>
  );
}

function Products({ products }: Pick<Recruitment, "products">) {
  return (
    <ol className="divide-y divide-gray-200 border-y border-gray-200">
      {products.map(({ id, name, imageUrl, price }) => (
        <li key={id}>
          <Link
            to={`/products/${id}`}
            className={`flex items-center gap-4 py-3 hover:bg-gray-100 ${FOCUS}`}
          >
            <img
              src={imageUrl}
              alt=""
              className="size-14 shrink-0 rounded-lg bg-gray-100 object-cover"
            />
            <span className="min-w-0 flex-1 break-keep wrap-anywhere">
              <span className="line-clamp-2 text-body-15">{name}</span>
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

/** 되돌릴 수 없어 한 번 더 묻는다. */
function CloseButton({ id }: { id: number }) {
  const queries = useQueryClient();
  const dialog = useRef<HTMLDialogElement>(null);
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
      <Button
        tone="plain"
        disabled={close.isPending}
        onClick={() => dialog.current?.showModal()}
        className="min-h-14"
      >
        {close.isPending ? "마감하는 중" : "모집 마감하기"}
      </Button>
      {close.error && <FieldError>{close.error.message}</FieldError>}
      <dialog
        ref={dialog}
        aria-labelledby="close-title"
        onClick={({ target, currentTarget }) =>
          target === currentTarget && currentTarget.close()
        }
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-xl bg-white text-gray-900 shadow-float backdrop:bg-black/45"
      >
        <div className="p-6">
          <h2 id="close-title" className="mb-2 text-heading-20 font-bold">
            모집을 마감할까요?
          </h2>
          <p className="mb-6 text-body-14">
            쇼호스트의 목록에서 사라져요. 마감한 글은 다시 열 수 없어요.
          </p>
          <div className="flex justify-end gap-2">
            <Button tone="plain" onClick={() => dialog.current?.close()}>
              계속 모집하기
            </Button>
            <Button
              tone="danger"
              onClick={() => {
                dialog.current?.close();
                close.mutate();
              }}
            >
              마감하기
            </Button>
          </div>
        </div>
      </dialog>
    </>
  );
}
