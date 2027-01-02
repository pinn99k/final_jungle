import workletUrl from "../studio/speechWorklet.js?url&no-inline";

// 방송의 스트림과 섞지 않는다. 0.1초 단위로 30초까지만 이 창의 메모리에 둔다.
export async function recordAnswer(
  signal: AbortSignal,
  started: (finish: () => void) => void,
  elapsed: (s: number) => void,
) {
  const stream = await navigator.mediaDevices.getUserMedia({
    audio: true,
    video: false,
  });
  const deadline = performance.now() + 30_000;
  const stop = () => {
    for (const track of stream.getTracks()) {
      if (track.readyState !== "ended") track.stop();
    }
  };
  let audio: AudioContext | undefined;
  let timer: number | undefined;
  let pieces: AudioWorkletNode | undefined;
  signal.addEventListener("abort", stop, { once: true });
  try {
    signal.throwIfAborted();
    audio = new AudioContext({ sampleRate: 16_000 });
    // 마이크를 연 시점부터 시간을 센다. 모듈을 못 불러오거나 오디오가 멈춰도 장치를 닫는다.
    await Promise.race([
      Promise.all([audio.resume(), audio.audioWorklet.addModule(workletUrl)]),
      new Promise<never>((_, reject) => {
        timer = window.setTimeout(
          () => reject(new Error("microphone")),
          Math.max(0, deadline - performance.now()),
        );
        signal.addEventListener("abort", () => reject(signal.reason), {
          once: true,
        });
      }),
    ]);
    window.clearTimeout(timer);
    if (performance.now() >= deadline) throw new Error("microphone");
    signal.throwIfAborted();
    const track = stream.getAudioTracks()[0];
    if (!track || track.readyState === "ended" || audio.sampleRate !== 16_000)
      throw new Error("microphone");
    const node = (pieces = new AudioWorkletNode(audio, "pieces", {
      channelCount: 1,
      channelCountMode: "explicit",
    }));
    audio.createMediaStreamSource(stream).connect(node);
    node.connect(audio.destination);
    return await new Promise<Blob>((resolve, reject) => {
      const chunks: ArrayBuffer[] = [];
      const finish = () =>
        chunks.length ? resolve(new Blob(chunks)) : reject(new Error("empty"));
      signal.addEventListener("abort", () => reject(signal.reason), {
        once: true,
      });
      track.onended = () => reject(new Error("ended"));
      node.onprocessorerror = () => reject(new Error("processor"));
      node.port.onmessage = ({ data }: { data: ArrayBuffer }) => {
        if (chunks.length >= 300) return;
        chunks.push(data);
        if (chunks.length % 10 === 0) elapsed(chunks.length / 10);
        if (chunks.length === 300) finish();
      };
      timer = window.setTimeout(
        finish,
        Math.max(0, deadline - performance.now()),
      );
      started(finish);
    });
  } finally {
    window.clearTimeout(timer);
    signal.removeEventListener("abort", stop);
    stop();
    pieces?.port.close();
    pieces?.disconnect();
    if (audio && audio.state !== "closed") await audio.close();
  }
}
