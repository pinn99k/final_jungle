/** 카카오 우편번호 서비스(https://postcode.map.kakao.com/guide). 키가 없고 무료다. 주소를 찾을 때만 받는다. */
const SRC =
  "https://t1.kakaocdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js";
const TIMEOUT_MS = 10_000;

export type Found = { zonecode: string; address: string };

type Options = {
  oncomplete: (found: Found) => void;
  onresize: (size: { height: number }) => void;
  width: string;
  height: string;
};

export type Postcode = new (options: Options) => {
  embed: (box: HTMLElement) => void;
};

const ready = () =>
  (window as unknown as { kakao?: { Postcode?: Postcode } }).kakao?.Postcode;

let loading: Promise<Postcode> | undefined;

/** 10초 안에 오지 않으면 실패한다. 실패한 것은 치워, 다시 부르면 다시 받는다. */
export function loadPostcode(): Promise<Postcode> {
  const loaded = ready();
  if (loaded) return Promise.resolve(loaded);
  return (loading ??= new Promise<Postcode>((done, fail) => {
    const script = document.createElement("script");
    const failed = () => {
      clearTimeout(timer);
      script.remove();
      loading = undefined;
      fail(new Error("주소 찾기를 받지 못했어요."));
    };
    const timer = setTimeout(failed, TIMEOUT_MS);
    script.src = SRC;
    script.onerror = failed;
    script.onload = () => {
      const found = ready();
      if (!found) return failed();
      clearTimeout(timer);
      done(found);
    };
    document.head.append(script);
  }));
}
