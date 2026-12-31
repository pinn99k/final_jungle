import { Link } from "react-router";
import type { Broadcast } from "../api/broadcasts";
import { NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

export function ProfileLink({
  id,
  name,
  host = false,
}: {
  id?: number | null;
  name: string;
  host?: boolean;
}) {
  if (!id) return <span className="truncate">{name}</span>;
  return (
    <Link
      to={`/profiles/${id}`}
      aria-label={`${host ? "쇼호스트" : "판매자"} ${name} 프로필`}
      title={name}
      className={`inline-flex min-h-11 min-w-11 items-center gap-0.5 rounded font-semibold hover:text-brand-600 hover:underline ${FOCUS}`}
    >
      <span className="truncate">
        {host ? "진행 " : ""}
        {name}
      </span>
      <NextIcon className="size-3.5 shrink-0" />
    </Link>
  );
}

export function ProfileLinks({
  show,
}: {
  show: Pick<
    Broadcast,
    "companyId" | "companyNickname" | "hostId" | "hostNickname"
  >;
}) {
  return (
    <span className="flex min-w-0 items-center gap-2 text-caption-13 text-gray-500 lg:text-body-14">
      <ProfileLink id={show.companyId} name={show.companyNickname} />
      {show.hostNickname && show.hostId !== show.companyId && (
        <>
          <span aria-hidden className="h-3 w-px shrink-0 bg-gray-300" />
          <ProfileLink id={show.hostId} name={show.hostNickname} host />
        </>
      )}
    </span>
  );
}
