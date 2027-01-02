import {
  drawStageDirection,
  stageFont as FONT,
} from "../broadcast/stageDirection";
import { isLoopback, stageProduct } from "../broadcast/localPresentation";
import type { HostRig } from "./presenterRig";
import { openRenderer } from "../products/openRenderer";
import { initialView, stageModelSize } from "../products/modelView";
import type { ProductModel } from "../products/model";
import { won } from "../ui/format";
import { drawPresenter } from "./drawPresenter";
import {
  directions,
  expression,
  presenterCards,
  type Direction,
  type Line,
} from "./presenterScript";

// 발표 PC에만 놓인 파일은 운영 빌드와 기존 두 카드에서 불러오지 않는다.
const localAsset =
  import.meta.env.DEV && isLoopback(location.hostname)
    ? Object.values(
        import.meta.glob<string>("./SALGU-Face.glb", {
          query: "?url",
          import: "default",
        }),
      )[0]
    : undefined;
export const availableCards = localAsset
  ? [...presenterCards, { id: "rig", label: "3D · 레드 재킷" } as const]
  : presenterCards;
export type StageCard = (typeof availableCards)[number]["id"];

async function openHost(signal: AbortSignal) {
  if (!localAsset) return;
  try {
    const url = await localAsset();
    const response = await fetch(url, { signal });
    if (!response.ok) throw new Error("진행자 파일을 열지 못했어요.");
    const bytes = await response.arrayBuffer();
    signal.throwIfAborted();
    const { createHostRig } = await import("./presenterRig");
    return await createHostRig(bytes, signal);
  } catch (error) {
    signal.throwIfAborted();
    console.warn("3D 진행자를 열지 못해 기본 진행자를 사용합니다.", error);
  }
}

export type ProductArt = {
  name: string;
  price: number;
  model?: ProductModel;
  photos: string[];
};

function buffer(width: number, height: number) {
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  return canvas;
}

function pen(canvas: HTMLCanvasElement) {
  const context = canvas.getContext("2d");
  if (!context) throw new Error("방송 화면을 그릴 수 없어요.");
  return context;
}

async function productViews(item: ProductArt, signal: AbortSignal) {
  if (item.model) {
    try {
      const source = buffer(600, 600);
      const renderer = await openRenderer(source, item.model, signal, 600);
      try {
        const views = directions.map((_, index) => {
          renderer.draw(initialView(index * 90));
          const canvas = buffer(600, 600);
          pen(canvas).drawImage(source, 0, 0);
          return canvas;
        });
        return { views, photo: false, heightRatio: renderer.heightRatio };
      } finally {
        renderer.dispose();
      }
    } catch {
      signal.throwIfAborted();
      // 한 방향이라도 그리지 못하면 세 장면 모두 같은 종류의 원본을 사용한다.
    }
  }
  const views = await Promise.all(
    item.photos.map(async (url) => {
      const image = new Image();
      if (new URL(url, location.href).origin !== location.origin) return null;
      image.crossOrigin = "anonymous";
      image.src = url;
      return image.decode().then(
        () => image,
        () => null,
      );
    }),
  );
  if (!views[0]) throw new Error("상품 사진이 없어요.");
  return { views, photo: true, heightRatio: 1 };
}

function words(
  ctx: CanvasRenderingContext2D,
  text: string,
  x: number,
  y: number,
  size: number,
  max: number,
  color: string,
  weight = 800,
) {
  ctx.fillStyle = color;
  ctx.font = `${weight} ${size}px ${FONT}`;
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(text, x, y, max);
}

function caption(ctx: CanvasRenderingContext2D, text: string) {
  const lines: string[] = [];
  let row = "";
  const size = text.length > 56 ? 34 : 39;
  ctx.font = `700 ${size}px ${FONT}`;
  for (const char of text) {
    if (ctx.measureText(row + char).width > 1150) {
      lines.push(row);
      row = "";
    }
    row += row.length ? char : char.trimStart();
  }
  if (row) lines.push(row);
  const height = lines.length * (size + 9) + 22;
  const y = 704 - height;
  ctx.fillStyle = "rgba(43,29,23,0.94)";
  ctx.beginPath();
  ctx.roundRect(24, y, 1232, height, 16);
  ctx.fill();
  lines.forEach((line, i) =>
    words(
      ctx,
      line,
      640,
      y + height / 2 + (i - (lines.length - 1) / 2) * (size + 9),
      size,
      1160,
      "white",
      700,
    ),
  );
}

// 한마디의 배경과 상품은 한 번만 그려 두고 진행자의 표정만 음성에 맞춰 갱신한다.
export async function presenterStage(
  target: HTMLCanvasElement,
  item: ProductArt,
  signal: AbortSignal,
  card?: StageCard,
) {
  const ctx = pen(target);
  target.width = 1280;
  target.height = 720;
  const style = getComputedStyle(document.documentElement);
  const color = (name: string) =>
    style.getPropertyValue("--color-" + name).trim();
  const ink = color("gray-900");
  const brand = color("brand-600");
  await document.fonts.load(`800 40px ${FONT}`, "살구");
  signal.throwIfAborted();
  const { views, photo, heightRatio } = await productViews(item, signal);
  let host: HostRig | undefined =
    card === "rig" ? await openHost(signal) : undefined;
  signal.throwIfAborted();
  const product =
    !photo && item.model ? stageProduct(item.name, item.model) : undefined;
  // 판매자가 이름이나 가격을 고쳐도 이미 그려 둔 세 방향의 모델은 다시 열지 않는다.
  let info: { name: string; price?: number } = item;
  const backdrops = new Map<Direction, HTMLCanvasElement>();
  function backdrop(direction: Direction) {
    const panel = buffer(1280, 720);
    const p = pen(panel);
    const bg = p.createLinearGradient(0, 0, 1180, 660);
    const tech = card === "appliance";
    bg.addColorStop(0, tech ? "#bbd7e2" : color("brand-100"));
    bg.addColorStop(0.6, color("gray-50"));
    bg.addColorStop(1, tech ? "#dce8f3" : color("brand-50"));
    p.fillStyle = bg;
    p.fillRect(0, 0, 1280, 720);
    p.fillStyle = "rgba(255,255,255,0.5)";
    p.beginPath();
    if (tech) {
      for (let x = 38; x < 490; x += 118) p.roundRect(x, 32, 104, 620, 16);
    } else p.roundRect(78, 66, 374, 726, [190, 190, 0, 0]);
    p.fill();
    p.fillStyle = tech ? "#c7deea" : color("brand-100");
    p.fillRect(0, 552, 1280, 168);
    p.fillStyle = ink;
    p.beginPath();
    p.roundRect(30, 24, 196, 54, 27);
    p.fill();
    words(p, "AI 쇼호스트", 128, 52, 29, 164, "white");
    const n = directions.indexOf(direction);
    const image = views[n] ?? views[0]!;
    drawStageDirection(
      p,
      photo && (views.length === 1 || !views[n]) ? undefined : direction,
      photo,
      brand,
    );
    words(p, info.name, 865, 129, 48, 700, ink);
    const w = image.width,
      h = image.height;
    const scale = photo
      ? Math.min(654 / w, 325 / h)
      : stageModelSize(heightRatio) / h;
    const sw = w * scale,
      sh = h * scale;
    const floor = 505;
    p.fillStyle = "rgba(58,32,25,0.11)";
    p.beginPath();
    p.ellipse(865, floor + 1, Math.min(265, sw * 0.4), 16, 0, 0, 2 * Math.PI);
    p.fill();
    p.drawImage(
      image,
      865 - sw / 2,
      floor - sh * (0.5 + heightRatio / 2),
      sw,
      sh,
    );
    words(
      p,
      info.price === undefined ? "판매가" : won(info.price),
      865,
      572,
      55,
      640,
      ink,
      900,
    );
    return panel;
  }
  return {
    photo,
    product,
    get hasRig() {
      return !!host;
    },
    draw(
      line: Line,
      level: number,
      elapsed: number,
      speaking: boolean,
      details: typeof info = item,
      progress = 0,
    ) {
      if (details.name !== info.name || details.price !== info.price) {
        info = details;
        backdrops.clear();
      }
      let scene = backdrops.get(line.direction);
      if (!scene) {
        scene = backdrop(line.direction);
        backdrops.set(line.direction, scene);
      }
      ctx.drawImage(scene, 0, 0);
      if (host) {
        try {
          host.draw(ctx, line, elapsed, progress, speaking ? level : 0);
        } catch (error) {
          host.dispose();
          host = undefined;
          console.warn(
            "3D 진행자를 그리지 못해 기본 진행자를 사용합니다.",
            error,
          );
        }
      }
      if (!host) {
        ctx.save();
        ctx.translate(9, 65);
        ctx.scale(1.21, 1.21);
        drawPresenter(
          ctx,
          level,
          elapsed,
          speaking,
          card === "rig" ? "fashion" : card,
          card && speaking ? expression(line.text) : "calm",
        );
        ctx.restore();
      }
      caption(ctx, line.text);
      product?.present(line);
    },
  };
}
