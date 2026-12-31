import { Link } from "react-router";
import type { PublicShow } from "../api/showcase";
import { NextIcon, UserIcon } from "../ui/icons";
import { StoreIcon } from "../ui/StoreIcon";
import { FOCUS } from "../ui/parts";

/** 대표 방송과 지난 방송에서 이름과 이동 안내 전체가 하나의 링크다. */
export function ChannelProfileLink({
  show,
  seller,
  featured = false,
}: {
  show: PublicShow;
  /** 판매자 페이지에서는 같이 방송한 쇼호스트를 연결한다. */
  seller: boolean;
  featured?: boolean;
}) {
  if (show.companyId === show.hostId) return null;
  const name = seller ? show.hostNickname : show.companyNickname;
  const id = seller ? show.hostId : show.companyId;
  return (
    <Link
      to={`/profiles/${id}`}
      title={name}
      className={`@container/profile relative flex min-h-11 min-w-0 items-center gap-2 font-bold motion-safe:transition-colors ${FOCUS} ${featured ? "w-full rounded-3xl border border-white/35 bg-white/10 px-3 text-caption-13 min-[360px]:px-4 min-[360px]:text-body-14 hover:bg-white/20 focus-visible:outline-white! @min-[26rem]:w-68 @min-[26rem]:max-w-[calc(100%-10rem)]" : "mt-2 rounded-xl bg-gray-100 px-3 text-caption-13 text-gray-900 hover:bg-brand-50"}`}
    >
      {seller ? <UserIcon className="size-5 shrink-0" /> : <StoreIcon />}
      <span className="flex min-w-0 flex-1 flex-col justify-center py-1.5 @min-[14rem]/profile:flex-row @min-[14rem]/profile:items-center @min-[14rem]/profile:justify-between @min-[14rem]/profile:gap-3">
        <span className="truncate">{name}</span>
        <span
          className={
            featured ? "shrink-0 text-white" : "shrink-0 text-brand-600"
          }
        >
          {seller ? "쇼호스트 프로필 보기" : "판매자 프로필 보기"}
        </span>
      </span>
      <NextIcon
        className={
          featured ? "size-4 shrink-0" : "size-4 shrink-0 text-brand-600"
        }
      />
    </Link>
  );
}
