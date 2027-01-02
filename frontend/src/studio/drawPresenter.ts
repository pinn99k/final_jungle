// 말풍선과 상품에는 영향을 주지 않도록 진행자만 400×550의 투명한 좌표계에 그린다.
import type { PresenterCard, expression } from "./presenterScript";

type Paint = string | CanvasGradient;

export function drawPresenter(
  ctx: CanvasRenderingContext2D,
  openness: number,
  elapsed: number,
  speaking: boolean,
  card?: PresenterCard,
  mood: ReturnType<typeof expression> = "calm",
): void {
  const t = elapsed;
  const question = mood === "question";
  const smile = mood === "smile";
  const beat = speaking ? Math.sin(t * 3.1) * Math.cos(t * 0.85) : 0;
  const lip = speaking ? Math.min(1, Math.max(0, openness)) : 0;
  const blink = Math.min(1, Math.abs(((t + 1.5) % 4.2) - 2.1) * 9);

  const shape = (ink: Paint, path: string) => {
    ctx.fillStyle = ink;
    ctx.fill(new Path2D(path));
  };
  const line = (ink: Paint, width: number, path: string) => {
    ctx.strokeStyle = ink;
    ctx.lineWidth = width;
    ctx.stroke(new Path2D(path));
  };
  const dot = (ink: Paint, x: number, y: number, r: number, h = r) => {
    ctx.fillStyle = ink;
    ctx.beginPath();
    ctx.ellipse(x, y, r, h, 0, 0, 2 * Math.PI);
    ctx.fill();
  };
  const light = (x: number, y: number, r: number, ...colors: string[]) => {
    const fill = ctx.createRadialGradient(x, y, 0, x, y, r);
    colors.forEach((c, i) => fill.addColorStop(i / (colors.length - 1), c));
    return fill;
  };

  ctx.save();
  ctx.lineCap = "round";
  ctx.lineJoin = "round";
  const pearl = (x: number, y: number) => {
    dot("#965523", x, y, 7.2);
    dot(light(x - 2, y - 3, 9, "#fff", "#fff1cd", "#b57848"), x, y, 6.1);
  };
  const navy = card === "appliance";
  const cream = navy
    ? light(114, 315, 244, "#486381", "#304461", "#17293f")
    : light(114, 315, 244, "#fffefa", "#fff5e2", "#ddc7ad");
  const shade = navy
    ? light(273, 330, 154, "#435d78", "#223650", "#101b2c")
    : light(273, 330, 154, "#fff8ea", "#e0cbb4", "#aa8b77");

  // 어깨 뒤의 머리와 재킷
  shape(
    "#33222a",
    "M83 109Q75 177 55 236Q40 301 144 315Q273 318 265 251Q251 182 257 119Z",
  );
  shape(
    shade,
    "M204 254C272 276 271 267 286 328L322 444Q318 519 261 499L211 408Z",
  );
  shape("#95726060", "M253 299Q275 360 286 417L279 472L233 411Z");
  shape(
    cream,
    "M53 550L64 412L29 319Q30 292 71 275L122 247L194 244L244 272Q258 277 257 344C260 378 284 404 260 455L251 550Z",
  );
  shape("#c2a89288", "M34 315Q84 308 90 396L101 550H46Z");
  shape(
    navy ? cream : light(31, 363, 184, "#fffffa", "#f8ecda", "#dcc5af"),
    "M34 297C10 332 14 431 8 491Q3 538 14 550H85L78 432Q84 344 60 314Q48 299 34 297",
  );
  shape(
    "#95725e3a",
    "M21 485Q46 449 71 460Q46 463 21 485M73 380L78 462L58 447Q76 451 73 380",
  );
  shape(
    navy
      ? light(154, 322, 195, "#fff", "#ecf6fb", "#8ba7bd")
      : light(154, 322, 195, "#e59070", "#c25b43", "#803a31"),
    "M110 254L191 249L215 297L197 506Z",
  );

  // 목과 셔츠, 재킷의 두 겹 깃
  shape(
    light(179, 278, 82, "#ffdbbf", "#f1ab90", "#ad5e51"),
    "M129 186Q149 250 107 263C135 329 181 330 218 279Q193 260 200 193Z",
  );
  line("#ffdda1", 1.8, "M133 257Q160 310 188 302Q203 292 205 263");
  pearl(188, 302);
  shape(
    "#a3887260",
    "M123 245L72 328L108 344L82 369L198 524L248 347L222 321L246 304L203 242L193 451Z",
  );
  shape(
    navy ? shade : light(210, 288, 194, "#fffdf8", "#f2e1cb", "#c6aa90"),
    "M200 227L244 301L218 323L245 343L191 515C201 372 220 294 200 227",
  );
  shape(
    navy
      ? light(119, 276, 237, "#657e99", "#3b5575", "#1b3049")
      : light(119, 276, 237, "#fffef8", "#fffaee", "#e6cfb4"),
    "M126 231L72 322L114 340L82 361Q133 437 198 518Q169 355 126 231",
  );
  line("#fffdf6", 2, "M126 232L73 322L116 340L83 361Q133 437 198 518");
  line("#b2968366", 1.3, "M198 518L198 550M219 467L249 461");
  pearl(185, 528);
  shape("#382a2d", "M143 310Q150 305 153 312L160 335L150 338Z");
  dot("#18131a", 147, 312, 7);

  // 접힌 소매와 상품을 받쳐 소개하는 왼손
  ctx.save();
  ctx.translate(290, 480);
  ctx.rotate(beat * 0.034);
  ctx.translate(-290, -480);
  shape("#b3795c", "M289 360Q309 326 350 359L338 396Z");
  shape(
    light(334, 310, 94, "#ffe1cb", "#f7b296", "#c77160"),
    "M296 370L309 337C306 324 298 318 296 302Q294 291 302 295C309 303 310 314 324 312C335 308 343 293 353 286Q361 281 359 290L350 303Q370 285 378 283Q386 282 382 290L368 304Q388 290 392 295Q396 300 385 307Q392 312 378 321C359 336 345 338 335 349L327 385Z",
  );
  line(
    "#cd765bb3",
    1.3,
    "M350 303L339 314M368 304L349 317M385 307L356 325M324 315Q333 317 331 330",
  );
  shape("#db866990", "M309 337Q316 347 335 349L327 378L296 370Z");
  shape(
    navy ? cream : light(316, 398, 129, "#fffaf0", "#fcf0db", "#c6a88d"),
    "M289 357Q328 373 349 357C349 392 339 455 326 486Q315 511 286 505C250 501 250 471 262 441Z",
  );
  line("#c7a990", 1.4, "M284 374Q314 387 347 375M288 445Q282 473 303 488");
  dot("#c69866", 336, 391, 4.5);
  dot("#c69866", 334, 406, 4.5);
  ctx.restore();

  // 고개는 목 근처를 축으로, 입·눈은 얼굴 안에서 따로 움직인다.
  ctx.save();
  ctx.translate(166, 222 + beat * 2);
  ctx.rotate((question ? 0.045 : -0.024) + beat * 0.026);
  ctx.translate(-166, -222);
  const hair = light(142, 48, 173, "#755344", "#483331", "#241821");
  shape(
    hair,
    "M84 230C59 175 59 84 98 47Q138 5 196 25C251 16 279 96 257 181L263 269L208 245L192 199L149 189L117 253L71 277Z",
  );
  shape("#e78e78", "M239 135Q270 113 257 153Q251 177 240 177Z");
  pearl(247, 176);
  dot(light(245, 189, 8, "#fff", "#fff0d7", "#c5946d"), 247, 190, 4, 6);
  const face = light(181, 105, 121, "#fff2df", "#ffdcbe", "#f9b598", "#c97865");
  shape(
    face,
    "M103 125Q103 48 180 48Q252 51 251 115C251 155 246 179 229 197Q206 222 190 224Q169 224 134 198C119 188 110 157 103 125",
  );
  dot(light(143, 156, 32, "#f36c6c78", "#fb878000"), 143, 156, 32);
  dot(light(232, 153, 19, "#ff77745e", "#ff887700"), 232, 153, 18);
  shape("#eead91", "M118 142C94 112 84 137 99 160Q105 176 119 170Z");
  line("#bc685b", 2.6, "M101 146C98 127 115 144 111 158");
  pearl(111, 172);
  dot("#ffe1a3", 111, 180, 2.5);
  dot(light(109, 185, 9, "#fff", "#fff0d7", "#c5946d"), 111, 186, 5, 7);

  // 눈꺼풀과 눈동자
  const eye = (x: number, y: number, scale: number) => {
    ctx.save();
    ctx.translate(x, y);
    ctx.scale(scale, 1);
    ctx.save();
    ctx.translate(0, question ? (scale > 0 ? -8 : -4) : smile ? -2 : 0);
    shape(
      "#573a37",
      "M-22 -18Q-11 -31 13 -23Q20 -21 18 -17C2 -20 -9 -23 -22 -18",
    );
    ctx.restore();
    if (blink < 0.32) {
      line("#372328", 2.6, "M-19 0Q-5 9 15 1");
      ctx.restore();
      return;
    }
    ctx.scale(1, blink * (smile ? 0.72 : question ? 1.12 : 1));
    const lid = "M-17 0Q-2 -16 17 2Q-1 14 -17 0";
    ctx.save();
    ctx.clip(new Path2D(lid));
    shape("#fff8ee", lid);
    dot(light(2, 4, 12, "#b47645", "#55322a", "#281820"), 1, -1, 8.6, 9.8);
    dot("#211923", 1, -2, 5.6);
    dot("#fff", -1, -4, 2.3);
    dot("#fff6ca", 5, 2, 1);
    ctx.restore();
    line("#934e4c", 1, "M-12 -8Q0 -16 13 -5");
    line("#b66c57", 1, "M-12 4Q0 11 10 5");
    shape(
      "#34212a",
      "M-23 -6Q-19 -3 -15 -4Q3 -16 18 3Q0 -11 -14 1Q-20 -1 -23 -6",
    );
    ctx.restore();
  };
  eye(155, 128, 1.05);
  eye(221, 127, -0.86);
  shape(
    "#dd867952",
    "M194 118Q188 145 202 152Q206 161 194 161L186 158Q199 158 190 149Z",
  );
  line("#b76559", 1.5, "M186 159Q192 164 198 159M182 157L185 157");
  dot("#fff1d7b0", 190, 152, 4, 2);
  if (smile) {
    line("#b76559", 1.8, "M162 181Q157 176 163 172M216 170Q222 173 218 179");
    dot("#e78a7752", 141, 158, 15, 7);
    dot("#e78a7752", 227, 155, 12, 6);
  }
  const bottom = 191 + lip * 13;
  shape(
    "#ae3846",
    `M165 177C182 183 184 173 193 178C198 174 204 179 215 174Q192 ${bottom + 14} 165 177`,
  );
  shape("#f27473", `M168 179Q193 189 213 176Q193 ${bottom + 16} 168 179`);
  const mouth = `M167 178Q192 186 214 175Q194 ${bottom + lip * 9} 167 178`;
  ctx.save();
  ctx.clip(new Path2D(mouth));
  shape("#602533", mouth);
  dot("#e66470", 191, bottom + 2, 12, 5);
  shape("#fffaf3", `M169 175L212 173L206 183Q191 ${185 + lip * 6} 176 183Z`);
  ctx.restore();
  line("#ffc0a2", 1.7, `M187 ${187 + lip * 9}L194 ${187 + lip * 9}`);

  // 앞머리를 나누고 가는 가닥을 따라 빛이 흐르게 한다.
  shape(
    hair,
    "M192 45C192 97 119 89 114 143C92 110 77 171 93 195Q94 253 66 263C83 242 54 201 71 118Q82 17 162 23Q180 24 192 45",
  );
  shape(
    hair,
    "M190 48Q205 12 235 42C267 71 258 105 252 136Q246 97 219 84Q197 69 190 48",
  );
  shape(
    "#956f5759",
    "M89 103Q110 33 177 39C134 44 116 80 89 103M200 44Q225 33 247 80Q220 48 200 44",
  );
  line(
    "#b889654d",
    2,
    "M80 119Q105 36 166 33M111 103Q144 74 174 65M211 42Q243 48 253 103",
  );
  line(
    "#473031cc",
    1.8,
    "M189 50C167 99 106 77 121 160M116 98Q61 136 80 206M204 60Q212 75 237 92",
  );
  ctx.restore();
  ctx.restore();
}
