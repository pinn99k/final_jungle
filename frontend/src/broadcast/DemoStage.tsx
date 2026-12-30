import { useState } from "react";
import { type DemoChannel, demoChannels, previewVideo } from "./demoChannels";
import { FeaturedShows } from "./home/FeaturedShows";
import { QuietVideo } from "./QuietVideo";
import { usePreviewPaused } from "./usePreviewPaused";

/** 들어갔다 뒤로 오거나 방송이 켜졌다 꺼져도 고른 것이 그대로 크게 있게 한다. */
let lastBig: DemoChannel | undefined;
const order: DemoChannel["id"][] = ["soap", "desk", "set", "toothpaste"];
const featured = demoChannels.toSorted(
  (a, b) => order.indexOf(a.id) - order.indexOf(b.id),
);

/** 켜진 방송이 없을 때의 큰 자리. 실제 방송과 같은 틀에서 모의 방송을 고른다. */
export function DemoStage() {
  const channels = featured;
  const [big, setBig] = useState(lastBig ?? channels[0]);
  const [paused, setPaused] = usePreviewPaused();
  const [broken, setBroken] = useState(false);
  const pick = (channel: DemoChannel) => {
    lastBig = channel;
    setBig(channel);
    setBroken(false);
  };
  const step = (by: number) => {
    const next = channels.indexOf(big) + by + channels.length;
    pick(channels[next % channels.length]);
  };
  return (
    <FeaturedShows
      mode="demo"
      channel={big}
      channels={channels}
      onPick={pick}
      onStep={step}
      paused={paused}
      toggle={() => setPaused(!paused)}
      broken={broken}
    >
      <img
        src={big.own?.still ?? big.product.image}
        alt=""
        className="absolute inset-0 size-full object-cover"
      />
      <QuietVideo
        key={big.id}
        src={previewVideo(big)}
        paused={paused}
        setPaused={setPaused}
        onFailed={() => setBroken(true)}
        className="object-cover"
      />
    </FeaturedShows>
  );
}
