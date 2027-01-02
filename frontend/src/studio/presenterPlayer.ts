import type { Line } from "./presenterScript";
import { currentLine, mouth, validScript } from "./presenterScript";
import type { presenterStage } from "./presenterStage";
import { speechCursor } from "./presenterMotion";

type Stage = Awaited<ReturnType<typeof presenterStage>>;
type Clip = Line & { audio: string };

// 카메라나 마이크를 열지 않는다. 재생과 송출에 같은 오디오 시계를 쓴다.
export async function preparePresentation(
  canvas: HTMLCanvasElement,
  stage: Stage,
  lines: Clip[],
  audio: AudioContext,
) {
  if (!validScript(lines)) throw new Error("대사와 방향을 확인해 주세요.");
  const clips = await Promise.all(
    lines.map(({ audio: bytes }) =>
      audio.decodeAudioData(
        Uint8Array.from(atob(bytes), (c) => c.charCodeAt(0)).buffer,
      ),
    ),
  );
  const rate = audio.sampleRate;
  const cursors = stage.hasRig
    ? clips.map((clip, i) =>
        speechCursor(lines[i].text, clip.getChannelData(0), rate),
      )
    : undefined;
  let length = Math.round(rate * 0.2);
  const starts = clips.map((clip) => {
    const at = length;
    length += clip.length + Math.round(rate * 0.16);
    return at / rate;
  });
  const track = audio.createBuffer(1, length, rate);
  clips.forEach((clip, i) =>
    track.copyToChannel(
      clip.getChannelData(0),
      0,
      Math.round(rate * starts[i]),
    ),
  );
  const samples = track.getChannelData(0);
  const destination = audio.createMediaStreamDestination();
  const stream = canvas.captureStream(25);
  stream.addTrack(destination.stream.getAudioTracks()[0]);
  let player: AudioBufferSourceNode | undefined;
  let frame = 0;
  let active = true;
  let primed = false;
  function stop() {
    cancelAnimationFrame(frame);
    if (player) {
      player.onended = null;
      if (primed) player.stop();
      player.disconnect();
      player = undefined;
    }
  }
  function dispose() {
    if (!active) return;
    active = false;
    stop();
    stream.getTracks().forEach((track) => track.stop());
    void audio.close();
  }
  async function play(
    repeat: boolean,
    onLine: (i: number) => void,
    onFinish: () => void,
    onError: () => void,
  ) {
    if (player || !active) return;
    await audio.resume();
    if (player || !active) return;
    const node = audio.createBufferSource();
    player = node;
    node.buffer = track;
    node.loop = repeat;
    node.connect(destination);
    node.connect(audio.destination);
    // 캔버스 캡처의 첫 프레임을 준비하는 동안 첫 음절이 먼저 나가지 않게 한다.
    if (!primed) {
      stage.draw(lines[0], 0, 0, false);
      await new Promise<void>((resolve) =>
        requestAnimationFrame(() => requestAnimationFrame(() => resolve())),
      );
      if (player !== node || !active) return;
      primed = true;
    }
    const base = audio.currentTime;
    let last = -1;
    function paint() {
      if (player !== node) return;
      try {
        const elapsed = audio.currentTime - base;
        const t = elapsed % track.duration;
        const i = currentLine(starts, t);
        if (i !== last) {
          last = i;
          onLine(i);
        }
        const speaking = t >= starts[i] && t < starts[i] + clips[i].duration;
        stage.draw(
          lines[i],
          mouth(samples, rate, t),
          elapsed,
          speaking,
          undefined,
          cursors?.[i](t - starts[i]),
        );
        frame = requestAnimationFrame(paint);
      } catch {
        stop();
        onError();
      }
    }
    node.onended = () => {
      if (player !== node) return;
      stop();
      onFinish();
    };
    node.start(base);
    paint();
  }
  return { stream, play, stop, dispose };
}
export type PresenterPlayer = Awaited<ReturnType<typeof preparePresentation>>;
