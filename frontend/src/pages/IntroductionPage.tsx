import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { introductionQuery } from "../api/queries";
import { saveIntroduction, type Introduction } from "../api/showhosts";
import { useMember } from "../auth/member";
import { LoginLink } from "../auth/LoginLink";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

export function IntroductionPage() {
  const member = useMember();
  return (
    <div className="desk-page">
      <PageTitle action={<LinkButton to="/recruitments">모집 글</LinkButton>}>
        내 소개 관리
      </PageTitle>
      {member === undefined ? (
        <Notice>불러오는 중</Notice>
      ) : !member ? (
        <Notice action={<LoginLink />}>로그인해야 볼 수 있어요.</Notice>
      ) : member.role !== "SHOWHOST" ? (
        <Notice>쇼호스트만 소개를 관리할 수 있어요.</Notice>
      ) : (
        <Editor key={member.id} member={member.id} />
      )}
    </div>
  );
}

function Editor({ member }: { member: number }) {
  const [confirmed, setConfirmed] = useState(false);
  const { data, error, refetch, isFetchedAfterMount } = useQuery(
    introductionQuery(member),
  );
  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
  if (!data || !isFetchedAfterMount)
    return <Notice>내 소개를 불러오는 중</Notice>;
  return (
    <EditForm
      confirmed={confirmed}
      confirm={setConfirmed}
      member={member}
      saved={data}
      reload={refetch}
      key={data.version}
    />
  );
}

function EditForm({
  member,
  saved,
  reload,
  confirmed,
  confirm,
}: {
  confirmed: boolean;
  confirm: (v: boolean) => void;
  member: number;
  saved: Introduction;
  reload: () => void;
}) {
  const queries = useQueryClient();
  const [career, setCareer] = useState(saved.career ?? "");
  const [url, setUrl] = useState(saved.videoUrl ?? "");
  const [message, setMessage] = useState("");
  const save = useMutation({
    mutationFn: () =>
      saveIntroduction(member, {
        career,
        videoUrl: url,
        version: saved.version,
      }),
    networkMode: "always",
    onSuccess: (next) => {
      confirm(true);
      queries.setQueryData(introductionQuery(member).queryKey, next);
    },
  });
  return (
    <form
      className="max-w-2xl space-y-6"
      onSubmit={(e) => {
        e.preventDefault();
        if (!save.isPending) {
          if (
            career.trim() === (saved.career ?? "") &&
            url.trim() === (saved.videoUrl ?? "")
          ) {
            setMessage("변경한 내용이 없어요.");
            return;
          }
          save.mutate();
        }
      }}
      onChange={() => {
        confirm(false);
        setMessage("");
        if (save.isError) save.reset();
      }}
    >
      <p className="text-body-15 break-keep text-gray-600">
        모든 기업 회원이 볼 수 있어요. 연락처 등 개인정보는 적지 마세요.
      </p>
      <Field
        label="경력"
        optional
        hint="진행한 방송의 분야와 경험을 500자 이내로 적어 주세요."
      >
        <textarea
          className={INPUT + " py-3"}
          rows={6}
          maxLength={500}
          value={career}
          readOnly={save.isPending}
          onChange={(e) => setCareer(e.target.value)}
        />
      </Field>
      <Field
        label="대표 영상 주소"
        optional
        hint="유튜브 영상의 https 주소를 넣어 주세요. 링크가 있는 사람은 일부 공개 영상도 볼 수 있어요."
      >
        <input
          className={INPUT}
          type="url"
          placeholder="https://www.youtube.com/watch?v=…"
          value={url}
          readOnly={save.isPending}
          onChange={(e) => setUrl(e.target.value)}
        />
      </Field>
      {save.error && <FieldError>{save.error.message}</FieldError>}
      {save.error?.code === "INVALID_STATE" && (
        <Button tone="plain" onClick={reload}>
          입력한 내용 대신 최신 소개 불러오기
        </Button>
      )}
      <div className="flex flex-wrap items-center gap-4">
        <Button type="submit" disabled={save.isPending}>
          {save.isPending ? "저장하는 중" : "소개 저장"}
        </Button>
        <span role="status" className="text-body-14 text-gray-600">
          {message || (confirmed ? "소개를 저장했어요." : "")}
        </span>
      </div>
    </form>
  );
}
