import { useState } from "react";
import { Link } from "react-router";
import { comma, won } from "../ui/format";
import { NextIcon, PlayIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { demoChannels, previewVideo } from "./demoChannels";
import { demoPalette } from "./demoPalette";
import { OnAirBars } from "./OnAirBars";
import { PreviewToggle } from "./PreviewToggle";
import { QuietVideo } from "./QuietVideo";
import { usePreviewPaused } from "./usePreviewPaused";

/** 한 상품만 다루는 세 편. 따로 찍은 방송은 첫 화면의 큰 자리와 방송 목록에 둔다. */
const channels = demoChannels.filter(({ own }) => !own);

/** 홈에는 짧은 무음 예고편을 하나씩 돌아가며 튼다. 실험실에서는 정지 사진만 받아 시연 본편을 미리 내려받지 않는다. */
export function DemoLineup({ preview = false }: { preview?: boolean }) {
  const [paused, setPaused] = usePreviewPaused();
  const [turn, setTurn] = useState(channels[0]);
  const [broken, setBroken] = useState<typeof channels>([]);
  // 못 튼 예고편은 차례에서 뺀다.
  const playable = channels.filter((channel) => !broken.includes(channel));
  const now = playable.includes(turn) ? turn : playable[0];

  return (
    <section aria-labelledby="demo-lineup" className="mt-10 md:mt-14">
      <div className="mb-2 flex min-h-11 items-center gap-2">
        <h2
          id="demo-lineup"
          className="flex items-center gap-2 text-heading-24 font-extrabold md:text-heading-28"
        >
          모의 방송{" "}
          <span className="text-brand-600 tabular-nums">
            {comma(channels.length)}
          </span>
        </h2>
        <span className="hidden text-body-14 font-medium text-gray-500 sm:inline">
          녹화 영상으로 진행해요
        </span>
        {preview && (
          <PreviewToggle
            paused={paused}
            setPaused={setPaused}
            className="ml-auto hover:bg-brand-50"
          />
        )}
      </div>
      <ul className="grid grid-cols-3 gap-2 sm:gap-3 lg:gap-4">
        {channels.map((channel) => {
          const { id, product, headline, name } = channel;
          const playing = preview && !paused && channel === now;
          return (
            <li key={id} data-palette={demoPalette(product)}>
              <Link
                to={`/demo/live/${id}`}
                aria-label={`${product.name} ${won(product.price)} 모의 방송 보기`}
                onPointerEnter={() => setTurn(channel)}
                onFocus={() => setTurn(channel)}
                className={`group flex h-full overflow-hidden rounded-xl bg-(--bloom) text-gray-900 max-sm:flex-col md:rounded-2xl ${FOCUS}`}
              >
                <span className="relative block aspect-4/5 shrink-0 overflow-hidden sm:w-[38%]">
                  <img
                    src={product.image}
                    className="absolute inset-0 size-full object-cover"
                    alt=""
                  />
                  {playing && (
                    <QuietVideo
                      src={previewVideo(channel)}
                      paused={false}
                      setPaused={setPaused}
                      onEnded={
                        playable.length > 1
                          ? () =>
                              setTurn(
                                playable[
                                  (playable.indexOf(channel) + 1) %
                                    playable.length
                                ],
                              )
                          : undefined
                      }
                      onFailed={() => setBroken((all) => [...all, channel])}
                      className="object-cover"
                    />
                  )}
                  <span className="absolute bottom-2 left-2 grid size-7 place-items-center rounded-full bg-white/95 text-brand-600">
                    {playing ? <OnAirBars /> : <PlayIcon className="size-4" />}
                  </span>
                </span>
                <span className="flex min-w-0 flex-1 flex-col justify-center p-3 lg:p-5">
                  <span className="hidden text-caption-13 font-semibold min-[860px]:block lg:text-body-14">
                    {headline}
                  </span>
                  <b className="flex items-center justify-between text-body-15 font-extrabold underline-offset-4 group-hover:underline sm:text-title-16 lg:mt-1 lg:text-heading-20">
                    <span className="lg:hidden">{name}</span>
                    <span className="max-lg:hidden">{product.name}</span>
                    <NextIcon className="size-4 shrink-0 max-[350px]:hidden" />
                  </b>
                  <span className="mt-1 text-caption-13 font-bold tabular-nums sm:text-body-14 lg:mt-2 lg:text-title-16">
                    {won(product.price)}
                  </span>
                </span>
              </Link>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
