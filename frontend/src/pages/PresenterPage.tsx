import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useRef, useState } from "react";
import { bookBroadcast } from "../api/broadcasts";
import { presenterVoice, type ProductDetail } from "../api/products";
import {
  myBroadcastsQuery,
  myProductsQuery,
  productModelQuery,
  productQuery,
} from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { useMember } from "../auth/member";
import { PresenterBroadcast } from "../studio/PresenterBroadcast";
import { PresenterMode } from "../studio/PresenterMode";
import { PresenterPhotos } from "../studio/PresenterPhotos";
import {
  preparePresentation,
  type PresenterPlayer,
} from "../studio/presenterPlayer";
import {
  directions,
  presenterCards,
  type PresenterCard,
  sampleScript,
  scriptPhotos,
  validScript,
  type Direction,
  type Line,
} from "../studio/presenterScript";
import { presenterStage, type ProductArt } from "../studio/presenterStage";
import { won } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

type PresenterProps = {
  id: number;
  reservation?: number;
  group?: {
    ids: number[];
    index: number;
    onAdvance: () => void;
    onChange: () => void;
    onRetry: () => void;
  };
};

export function PresenterPage({ id, reservation, group }: PresenterProps) {
  return (
    <CompanyOnly>
      <MyShow key={id} id={id} reservation={reservation} group={group} />
    </CompanyOnly>
  );
}

function MyShow({ id, reservation, group }: PresenterProps) {
  const me = useMember();
  const mine = useQuery(myProductsQuery);
  const [instant, setInstant] = useState(false);
  const [selection, setSelection] = useState<{ model?: ProductArt["model"] }>();
  // 먼저 받은 가격으로 예시 대사와 영상을 고정하지 않도록 새 조회를 기다린다.
  const owned = mine.isFetchedAfterMount
    ? mine.data?.find((item) => item.id === id)
    : undefined;
  const product = useQuery({ ...productQuery(id), enabled: !!owned });
  const model = useQuery(
    productModelQuery(selection ? undefined : owned?.modelUrl),
  );
  if (
    (mine.isFetchedAfterMount && mine.isError) ||
    (owned && product.isFetchedAfterMount && product.isError)
  )
    return (
      <Notice
        onRetry={() => {
          void mine.refetch();
          if (owned) void product.refetch();
        }}
      >
        상품을 읽지 못했어요.
      </Notice>
    );
  if (
    group &&
    mine.isFetchedAfterMount &&
    group.ids.some((p) => !mine.data?.some((item) => item.id === p))
  )
    return (
      <Notice action={<Button onClick={group.onChange}>상품 변경</Button>}>
        공개 상태가 바뀐 상품이 있어요. 상품을 다시 골라 주세요.
      </Notice>
    );
  if (mine.isFetchedAfterMount && (!owned || (!group && !owned.stock)))
    return (
      <Notice action={<LinkButton to="/products">내 상품으로</LinkButton>}>
        재고가 있는 내 상품만 소개할 수 있어요.
      </Notice>
    );
  if (
    !me ||
    !owned ||
    !product.isFetchedAfterMount ||
    !product.data ||
    model.isLoading
  )
    return <Notice>상품을 불러오는 중</Notice>;
  if (!selection)
    return (
      <PresenterPhotos
        key={owned.modelUrl ?? id}
        product={product.data}
        registered={!!owned.modelUrl}
        model={model.data}
        step={
          group && {
            number: group.index + 1,
            total: group.ids.length,
            onChange: group.onChange,
            onRetry: group.onRetry,
          }
        }
        onNext={(mesh) => {
          if (group && group.index + 1 < group.ids.length) group.onAdvance();
          else setSelection({ model: mesh });
        }}
      />
    );
  if (group && !instant)
    return (
      <PresenterMode
        ids={group.ids}
        canStart={group.ids.length === 1 && owned.stock > 0}
        onChange={group.onChange}
        onStart={() => setInstant(true)}
      />
    );
  return (
    <Show
      reservation={reservation}
      hostId={me.id}
      product={product.data}
      model={selection.model}
    />
  );
}

type Phase =
  "edit" | "voice" | "preview" | "ready" | "booking" | "live" | "ended";
type Stage = Awaited<ReturnType<typeof presenterStage>>;

function Show({
  reservation,
  hostId,
  product,
  model,
}: {
  reservation?: number;
  hostId: number;
  product: ProductDetail;
  model: ProductArt["model"];
}) {
  const queries = useQueryClient();
  const original = useMemo(
    () => [product.imageUrl, ...product.extraImageUrls].slice(0, 4),
    [product],
  );
  const [art] = useState<ProductArt>(() => ({
    name: product.name,
    price: product.price,
    // 3D가 없는 상품의 추가 사진은 사용 예시나 세부 사진일 수 있다.
    photos: model ? scriptPhotos(original) : [original[0]],
    model,
  }));
  const [card, setCard] = useState<PresenterCard>("fashion");
  const [lines, setLines] = useState<Line[]>(() => sampleScript(art));
  const [focus, setFocus] = useState(0);
  const [phase, setPhase] = useState<Phase>("edit");
  const [stage, setStage] = useState<Stage>();
  const [error, setError] = useState("");
  const [approved, setApproved] = useState(false);
  const [booking, setBooking] = useState(reservation);
  const [stream, setStream] = useState<MediaStream>();
  const [failedStage, setFailedStage] = useState(false);
  const [progress, setProgress] = useState(0);
  const canvas = useRef<HTMLCanvasElement>(null);
  const player = useRef<PresenterPlayer | undefined>(undefined);
  const request = useRef<AbortController | undefined>(undefined);
  const canEdit = phase === "edit" || phase === "ready";
  const busy = !canEdit;

  useEffect(() => {
    let left = false;
    const controller = new AbortController();
    presenterStage(canvas.current!, art, controller.signal, card).then(
      (next) => {
        if (left) return;
        if (art.model && next.photo) setFailedStage(true);
        else setStage(next);
      },
      () => {
        if (!left) setFailedStage(true);
      },
    );
    return () => {
      left = true;
      controller.abort();
      request.current?.abort();
      player.current?.dispose();
    };
  }, [art, card]);

  useEffect(() => {
    if (stage && canEdit) stage.draw(lines[focus], 0, 0, false);
  }, [focus, stage, lines, canEdit]);

  function invalidate() {
    request.current?.abort();
    request.current = undefined;
    player.current?.dispose();
    player.current = undefined;
    setStream(undefined);
    setError("");
    setApproved(false);
    setPhase("edit");
  }
  function edit(index: number, change: Partial<Line>) {
    invalidate();
    setFocus(index);
    setLines(
      lines.map((line, i) => (i === index ? { ...line, ...change } : line)),
    );
  }
  function failure() {
    invalidate();
    setError(
      "음성과 화면을 재생하지 못했어요. AI 엔진의 한국어 음성 설정을 확인해 주세요.",
    );
  }
  async function preview() {
    if (busy || !stage || !validScript(lines)) return;
    setApproved(false);
    setError("");
    setFocus(0);
    if (!player.current) {
      setPhase("voice");
      setProgress(1);
      const controller = new AbortController();
      request.current = controller;
      let audio: AudioContext | undefined;
      try {
        audio = new AudioContext({ sampleRate: 48000 });
        await audio.resume();
        const clips = [];
        for (const line of lines) {
          setProgress(clips.length + 1);
          const voice = await presenterVoice(
            line.text.trim(),
            controller.signal,
          );
          clips.push({ ...line, audio: voice.audio });
        }
        const ready = await preparePresentation(
          canvas.current!,
          stage,
          clips,
          audio,
        );
        if (controller.signal.aborted) {
          ready.dispose();
          return;
        }
        player.current = ready;
        setStream(ready.stream);
      } catch {
        if (audio && audio.state !== "closed") void audio.close();
        if (!controller.signal.aborted) failure();
        return;
      }
    }
    setPhase("preview");
    void player.current
      .play(false, setFocus, () => setPhase("ready"), failure)
      .catch(failure);
  }

  async function start() {
    if (!approved || phase !== "ready" || !player.current) return;
    setError("");
    setPhase("booking");
    try {
      // 다른 창에서 모델을 연결하거나 가격을 바꿨다면 이전 화면으로 송출하지 않는다.
      const latest = await queries.fetchQuery({
        ...myProductsQuery,
        staleTime: 0,
      });
      const current = latest.find((p) => p.id === product.id);
      if (
        !current?.stock ||
        current.price !== art.price ||
        !!current.modelUrl !== !!art.model
      ) {
        invalidate();
        setError(
          "상품 정보가 바뀌었어요. 상품을 다시 선택한 뒤 대본을 확인해 주세요.",
        );
        return;
      }
      const id =
        booking ??
        (
          await bookBroadcast({
            title: (art.name + " · AI 쇼호스트").slice(0, 100),
            hostId,
            productIds: [product.id],
            aiHosted: true,
          })
        ).id;
      setBooking(id);
      setPhase("live");
      void queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey });
    } catch {
      setPhase("ready");
      setError(
        "방송을 준비하지 못했어요. 내 방송에서 개설 여부를 확인해 주세요.",
      );
    }
  }
  function exit(ended: boolean) {
    player.current?.stop();
    if (ended) {
      invalidate();
      setPhase("ended");
    } else setPhase("ready");
    void queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey });
  }
  function playLive() {
    const fail = () =>
      setError("송출 영상 재생이 멈췄어요. 방송을 종료해 주세요.");
    void player.current?.play(true, setFocus, () => {}, fail).catch(fail);
  }
  if (failedStage)
    return (
      <Notice
        onRetry={() => window.location.reload()}
        action={<LinkButton to="/studio/presenter">상품 변경</LinkButton>}
      >
        방송 화면을 그리지 못했어요. 다시 시도하거나 다른 상품을 골라 주세요.
      </Notice>
    );
  if (phase === "ended")
    return (
      <Notice
        action={
          <LinkButton to={`/broadcasts/${booking}/report`}>
            방송 리포트 보기
          </LinkButton>
        }
      >
        방송이 끝났어요.
      </Notice>
    );
  return (
    <>
      <PageTitle
        action={
          phase !== "live" && (
            <LinkButton to="/products" className="shrink-0 px-3!">
              내 상품
            </LinkButton>
          )
        }
      >
        AI 쇼호스트 방송
      </PageTitle>
      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1.7fr)_minmax(21rem,1fr)] lg:gap-8">
        <div className="min-w-0">
          <div className="relative aspect-video overflow-hidden rounded-xl bg-brand-50">
            <canvas
              width="1280"
              height="720"
              ref={canvas}
              className="block size-full"
              aria-label={`${art.name} · ${lines[focus].direction} · ${won(art.price)}`}
            />
            {!stage && (
              <p
                role="status"
                className="absolute inset-0 grid place-items-center text-body-14"
              >
                {error ? "화면을 준비하지 못했어요." : "화면을 준비하는 중"}
              </p>
            )}
          </div>
          <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0 flex-1 break-keep wrap-anywhere">
              <h2 className="text-title-16 font-bold">{art.name}</h2>
              <p className="font-extrabold tabular-nums">{won(art.price)}</p>
            </div>
            {phase === "voice" || phase === "preview" ? (
              <Button tone="plain" onClick={invalidate}>
                {phase === "voice" ? "준비 취소" : "미리보기 중지"}
              </Button>
            ) : (
              canEdit && (
                <Button
                  tone={phase === "ready" ? "plain" : "primary"}
                  disabled={!stage || !validScript(lines)}
                  onClick={preview}
                >
                  {phase === "ready" ? "다시 보기" : "대본 미리보기"}
                </Button>
              )
            )}
          </div>
          <p className="mt-2 text-body-14 text-gray-500" role="status">
            {phase === "voice"
              ? `한국어 음성을 준비하고 있어요. ${progress} / 3`
              : phase === "preview"
                ? `미리보기 중 · ${focus + 1}번째 대사`
                : phase === "live"
                  ? "방송 중에는 이 탭을 화면 앞에 띄워 두세요. 다른 탭으로 옮기면 영상이 멈출 수 있어요."
                  : phase === "ready"
                    ? "미리보기가 끝났어요. 대사와 상품 방향을 확인해 주세요."
                    : "대본을 미리 봐도 방송은 시작되지 않아요."}
          </p>
          {stage?.photo && (
            <p className="mt-2 text-body-14 text-warning">
              사진 방송은 모든 대사에서 대표 사진을 보여 줘요.
            </p>
          )}
          {error && (
            <p role="alert" className="mt-2 text-body-14 text-danger">
              {error}
            </p>
          )}
          {phase === "live" && booking && stream && (
            <PresenterBroadcast
              key={booking}
              id={booking}
              productId={product.id}
              product={stage?.product}
              stream={stream}
              onPlay={playLive}
              onHalt={() => player.current?.dispose()}
              onExit={exit}
            />
          )}
        </div>
        <section aria-labelledby="script-heading" className="min-w-0">
          <label className="mb-5 block text-body-14 font-semibold">
            진행자 카드{" "}
            <span className="font-normal text-gray-500">(시연용)</span>
            <select
              className={`${INPUT} mt-2 min-h-11 w-full`}
              value={card}
              disabled={busy}
              onChange={(event) => {
                const choice = presenterCards.find(
                  (option) => option.id === event.currentTarget.value,
                );
                if (!choice || choice.id === card) return;
                invalidate();
                setStage(undefined);
                setCard(choice.id);
              }}
            >
              {presenterCards.map((option) => (
                <option key={option.id} value={option.id}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          <h2 id="script-heading" className="text-heading-20 font-extrabold">
            상품 소개 대본
          </h2>
          <p className="mt-1 text-body-14 text-gray-500">
            각 대사를 시작할 때 선택한 방향을 보여 줘요.
          </p>
          <ol className="mt-4 space-y-4">
            {lines.map((line, i) => (
              <li key={i} aria-current={focus === i ? "step" : undefined}>
                <div className="flex items-center justify-between gap-2">
                  <label
                    htmlFor={`line-${i}`}
                    className={`text-body-15 font-bold ${focus === i ? "text-brand-600" : ""}`}
                  >
                    {i + 1}번째 대사
                  </label>
                  <select
                    className="min-h-11 rounded-lg border border-gray-300 bg-white px-3 text-body-14 font-bold"
                    aria-label={`${i + 1}번째 상품 방향`}
                    disabled={busy}
                    value={line.direction}
                    onFocus={() => setFocus(i)}
                    onChange={(e) =>
                      edit(i, { direction: e.target.value as Direction })
                    }
                  >
                    {directions.map((name) => (
                      <option key={name}>{name}</option>
                    ))}
                  </select>
                </div>
                <textarea
                  id={`line-${i}`}
                  className={`${INPUT} resize-none py-2`}
                  rows={2}
                  value={line.text}
                  maxLength={80}
                  required
                  disabled={busy}
                  onFocus={() => setFocus(i)}
                  onChange={(e) =>
                    edit(i, { text: e.target.value.replace(/[\r\n]+/g, " ") })
                  }
                />
              </li>
            ))}
          </ol>
          {!validScript(lines) && (
            <p role="alert" className="mt-2 text-body-14 text-danger">
              각 대사를 줄바꿈이나 특수 공백 없이 1~80자로 적어 주세요.
            </p>
          )}
          {phase !== "live" && (
            <div className="mt-4 border-t border-gray-200 pt-3">
              <label className="flex min-h-11 items-center gap-2 text-body-14 font-semibold">
                <input
                  type="checkbox"
                  disabled={phase !== "ready"}
                  checked={approved}
                  onChange={(e) => setApproved(e.target.checked)}
                  className="size-5 accent-brand-600"
                />
                대본과 상품 방향을 확인하고 승인합니다
              </label>
              <p className="mb-3 text-caption-13 text-gray-500">
                미리보기를 끝까지 보면 승인할 수 있어요. 방송 중에는 세 대사를
                반복해요.
              </p>
              <Button
                className="min-h-14 w-full"
                tone={approved ? "primary" : "plain"}
                disabled={!approved || phase !== "ready"}
                onClick={start}
              >
                {phase === "booking" ? "준비 중" : "AI 방송 켜기"}
              </Button>
            </div>
          )}
        </section>
      </div>
    </>
  );
}
