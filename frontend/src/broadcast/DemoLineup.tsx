import { useState } from "react";
import { Link } from "react-router";
import { comma, won } from "../ui/format";
import { SolidPlay } from "./StageParts";
import { covers } from "./home/covers";
import { FOCUS } from "../ui/parts";
import { demoChannels, previewVideo } from "./demoChannels";
import { demoChapters } from "./demoTimeline";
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
    <section
      aria-labelledby="demo-lineup"
      className="demo-lineup mt-10 md:mt-14"
    >
      <div className="mb-4 flex min-h-11 items-center gap-2">
        <h2
          id="demo-lineup"
          className="flex items-center gap-2 text-heading-24 font-extrabold md:text-heading-28"
        >
          {preview ? "모의 방송" : "상품별 모의 방송"}{" "}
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
      <ul className="grid grid-cols-1 gap-5 sm:grid-cols-3 sm:gap-4 lg:gap-6">
        {channels.map((channel) => {
          const { id, product, headline } = channel;
          const topics = preview
            ? null
            : demoChapters.find((chapter) => chapter.product === product)
                ?.topics;
          const playing = preview && !paused && channel === now;
          return (
            <li key={id} data-palette={demoPalette(product)}>
              <Link
                to={`/demo/live/${id}`}
                aria-label={`${product.name} ${won(product.price)} 모의 방송 보기`}
                onPointerEnter={() => setTurn(channel)}
                onFocus={() => setTurn(channel)}
                className={`lineup-link group ${FOCUS}`}
              >
                <span className="lineup-art relative block shrink-0 overflow-hidden">
                  <img
                    src={covers[id].photo}
                    className="absolute inset-0 size-full object-cover object-[85%_center]"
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
                  <span className="absolute bottom-2 left-2 grid size-8 place-items-center rounded-full bg-white text-gray-900">
                    {playing ? <OnAirBars /> : <SolidPlay />}
                  </span>
                </span>
                <span className="min-w-0">
                  {preview && (
                    <span className="block truncate text-caption-13 font-semibold text-gray-500 lg:text-body-14">
                      {headline}
                    </span>
                  )}
                  <b className="mt-1 block truncate text-title-16 font-bold group-hover:text-brand-600 lg:text-heading-20">
                    {product.name}
                  </b>
                  <span className="block text-title-16 font-extrabold tabular-nums lg:text-heading-20">
                    {won(product.price)}
                  </span>
                  {topics && (
                    <span className="mt-2 block text-body-14 leading-relaxed break-keep text-gray-500">
                      {topics.map(([topic]) => topic).join(" · ")}
                    </span>
                  )}
                </span>
              </Link>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
