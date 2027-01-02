// 진행자 그림을 조각마다 그물로 휘어 그린다. 라이브러리 없이 WebGL2만 쓴다.
// 조각마다 깊이가 달라, 고개를 돌리면 얼굴보다 앞머리가 더, 뒷머리는 덜 움직인다.
import { model } from "./model";
import { drawFace, type Face } from "./face";

import type { Emotion, HostLine } from "../../api/hostLines";

type Gesture = HostLine["gesture"];
/** 그림으로 가진 손. 어떤 손짓에 어떤 손을 올릴지는 handFor가 정한다. */
export type Hand = "wave" | "point" | "palm";

/** 한 장을 그릴 때 받는 값. */
export type Frame = {
  /** 지난 장면 뒤로 흐른 초 */
  dt: number;
  speaking: boolean;
  /** 소리 크기 0~1 */
  level: number;
  /** 입 모양. -1은 "오, 우"처럼 모으고, 1은 "이, 에"처럼 벌린다. */
  wide: number;
  emotion: Emotion;
  gesture: Gesture;
  /** 이 한마디가 시작한 뒤로 흐른 초 */
  since: number;
  /** 손님의 글을 알아챈 뒤로 흐른 초. 없으면 -1 */
  noticed: number;
};

export type Puppet = { draw: (frame: Frame) => void; close: () => void };

const VERTEX = `#version 300 es
in vec2 a;out vec2 uv;
uniform vec2 size,centre,radius,pivot,shift,hairY;uniform vec4 box,view;
uniform vec3 turn;uniform float kind,dome,depth,sway,breath,lean,hand,lift;uniform vec2 elbow;uniform vec4 neck;
mat2 rot(float r){float c=cos(r),s=sin(r);return mat2(c,s,-s,c);}
vec2 head(vec2 p){return pivot+rot(turn.z)*(p-pivot)+shift;}
void main(){uv=a;vec2 p=box.xy+a*box.zw,o=p;
 if(kind<.5){vec2 n=(p-centre)/radius;float z=dome*sqrt(max(0.,1.-dot(n,n)*.85))+depth;
  float x=n.x*cos(turn.x)+z*sin(turn.x),zz=z*cos(turn.x)-n.x*sin(turn.x),y=n.y*cos(turn.y)+zz*sin(turn.y);
  p=centre+vec2(x,y)*radius;float w=smoothstep(hairY.x,hairY.y,o.y);p.x+=sway*w*w;p=head(p);p.y-=breath;}
 else if(kind<1.5){float w=1.-smoothstep(neck.x,neck.y,p.y);p=mix(p,head(p),w);p.y-=breath*(1.-smoothstep(neck.z,neck.w,o.y));}
 else{p=elbow+rot(hand)*(p-elbow);p.y+=lift;}
 vec2 base=vec2(size.x*.5,size.y*1.15);p=base+rot(lean)*(p-base);
 vec2 q=(p-view.xy)/view.zw;gl_Position=vec4(q.x*2.-1.,1.-q.y*2.,0,1);}`;
const FRAGMENT = `#version 300 es
precision mediump float;in vec2 uv;out vec4 o;uniform sampler2D pic;uniform float alpha;void main(){o=texture(pic,uv)*alpha;}`;

const GRID = 20;
const { sin, exp, min, max } = Math;
const clamp = (x: number, a = 0, b = 1) => min(b, max(a, x));

const MOOD: Record<
  Emotion,
  {
    smile: number;
    brow: number;
    tilt: number;
    roll: number;
    lid: number;
    grin: number;
  }
> = {
  neutral: { smile: 0.45, brow: 0, tilt: 0, roll: 0, lid: 1, grin: 0 },
  relaxed: { smile: 0.8, brow: 2, tilt: 0, roll: 0.02, lid: 0.97, grin: 0.1 },
  happy: { smile: 1.15, brow: 7, tilt: 1, roll: -0.045, lid: 1, grin: 0.34 },
  surprised: { smile: 0.35, brow: 15, tilt: 0, roll: 0, lid: 1.1, grin: 0 },
  sad: { smile: -0.35, brow: 2, tilt: -6, roll: 0.045, lid: 0.86, grin: 0 },
};

/** 지금 올릴 손. 긴 말을 할 때는 손짓이 없어도 가끔 손을 들어 설명한다. */
function handFor(
  gesture: Gesture,
  since: number,
  speaking: boolean,
): Hand | null {
  if (gesture === "greet" && since < 2.8) return "wave";
  if (gesture === "show" && since < 4.2) return "point";
  if (gesture === "nod" && since > 0.8 && since < 3.4) return "palm";
  if (
    speaking &&
    gesture !== "bow" &&
    gesture !== "think" &&
    since > 5.2 &&
    since % 7 > 5.2
  )
    return "palm";
  return null;
}

/** 입이 벌어지는 빠르기. 목표를 0.055초쯤 뒤따른다(hostVoice의 LIPS_AHEAD). */
export const OPEN = [900, 52] as const;

/** 목표를 따라가다 살짝 지나쳤다 돌아오는 용수철. 로봇처럼 딱 멈추지 않게 한다. */
export function spring(stiff: number, damp: number, at = 0) {
  let speed = 0;
  return {
    get at() {
      return at;
    },
    to(goal: number, dt: number) {
      for (let left = dt; left > 0; left -= 1 / 120) {
        const h = min(left, 1 / 120);
        speed += ((goal - at) * stiff - speed * damp) * h;
        at += speed * h;
      }
      return at;
    },
  };
}

function compile(gl: WebGL2RenderingContext, type: number, source: string) {
  const shader = gl.createShader(type)!;
  gl.shaderSource(shader, source);
  gl.compileShader(shader);
  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS))
    throw new Error(gl.getShaderInfoLog(shader) ?? "셰이더 오류");
  return shader;
}

async function picture(url: string) {
  const image = new Image();
  image.src = url;
  await image.decode();
  return image;
}

/** 그릴 준비를 한다. WebGL2가 없으면 null. */
export async function createPuppet(
  canvas: HTMLCanvasElement,
): Promise<Puppet | null> {
  const gl = canvas.getContext("webgl2", {
    alpha: true,
    premultipliedAlpha: true,
    antialias: true,
  });
  if (!gl) return null;
  const names = Object.keys(model.layers),
    sheet = await picture(model.parts);
  const images = await Promise.all(
    names.map((name) => picture(model.layers[name].src)),
  );

  const program = gl.createProgram()!;
  gl.attachShader(program, compile(gl, gl.VERTEX_SHADER, VERTEX));
  gl.attachShader(program, compile(gl, gl.FRAGMENT_SHADER, FRAGMENT));
  gl.linkProgram(program);
  gl.useProgram(program);
  const places = new Map<string, WebGLUniformLocation | null>();
  const set = (name: string, ...v: number[]) => {
    if (!places.has(name))
      places.set(name, gl.getUniformLocation(program, name));
    const at = places.get(name)!;
    if (v.length === 1) gl.uniform1f(at, v[0]);
    else if (v.length === 2) gl.uniform2f(at, v[0], v[1]);
    else if (v.length === 3) gl.uniform3f(at, v[0], v[1], v[2]);
    else gl.uniform4f(at, v[0], v[1], v[2], v[3]);
  };

  // 네모 하나를 20x20칸 그물로 나눠 둔다. 모든 조각이 이 그물을 나눠 쓴다.
  const points: number[] = [];
  for (let y = 0; y < GRID; y++)
    for (let x = 0; x < GRID; x++)
      for (const [i, j] of [
        [0, 0],
        [1, 0],
        [0, 1],
        [1, 0],
        [1, 1],
        [0, 1],
      ])
        points.push((x + i) / GRID, (y + j) / GRID);
  gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(points), gl.STATIC_DRAW);
  const a = gl.getAttribLocation(program, "a");
  gl.enableVertexAttribArray(a);
  gl.vertexAttribPointer(a, 2, gl.FLOAT, false, 0, 0);

  gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
  const texture = (source: TexImageSource) => {
    const t = gl.createTexture()!;
    gl.bindTexture(gl.TEXTURE_2D, t);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, source);
    gl.generateMipmap(gl.TEXTURE_2D);
    gl.texParameteri(
      gl.TEXTURE_2D,
      gl.TEXTURE_MIN_FILTER,
      gl.LINEAR_MIPMAP_LINEAR,
    );
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return t;
  };
  const textures = images.map((image) => texture(image));
  const faceCanvas = document.createElement("canvas");
  [faceCanvas.width, faceCanvas.height] = [
    model.face.box[2],
    model.face.box[3],
  ];
  const paint = faceCanvas.getContext("2d")!;
  const faceTexture = texture(faceCanvas);
  gl.enable(gl.BLEND);
  gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);

  const yaw = spring(60, 13),
    pitch = spring(70, 14),
    roll = spring(55, 11),
    lean = spring(30, 9);
  const hairA = spring(60, 6),
    hairB = spring(38, 4.5),
    hands = {
      wave: spring(80, 13),
      point: spring(80, 13),
      palm: spring(80, 13),
    };
  /** 같은 쪽 팔이 아직 내려가는 중이면 기다린다. */
  const others = (mine: Hand) =>
    (mine === "wave" && hands.palm.at > 0.3) ||
    (mine === "palm" && hands.wave.at > 0.3);
  const bow = spring(60, 13);
  const smile = spring(90, 18, 1),
    brow = spring(110, 18),
    tilt = spring(90, 17),
    lid = spring(260, 30, 1),
    grin = spring(260, 30);
  const open = spring(...OPEN),
    wide = spring(420, 38),
    gazeX = spring(260, 30),
    gazeY = spring(260, 30);
  let t = 0,
    blinkAt = 1.4,
    twice = false,
    lookAt = 0,
    look = [0, 0],
    energy = 0,
    laughUntil = 0,
    laughAt = 3;

  function draw({
    dt,
    speaking,
    level,
    wide: shape,
    emotion,
    gesture,
    since,
    noticed,
  }: Frame) {
    dt = min(dt, 0.1);
    t += dt;
    const m = MOOD[emotion],
      hand = handFor(gesture, since, speaking);
    energy += ((speaking ? level : 0) - energy) * (1 - exp(-dt * 6));

    // 눈은 한 곳을 보다가 톡 옮긴다. 말할 때는 손님을 더 오래 본다.
    if (t > lookAt) {
      const away = Math.random() < (speaking ? 0.22 : 0.45);
      look = away
        ? [(Math.random() - 0.5) * 1.5, (Math.random() - 0.4) * 0.8]
        : [0, 0];
      lookAt =
        t + (away ? 0.5 + Math.random() * 0.7 : 1.4 + Math.random() * 2.2);
    }
    const thinking = gesture === "think" && since < 2.2;
    // 손님의 글이 오면 하던 말을 이어 가면서 채팅 쪽을 힐끗 보고 고개를 끄덕인다.
    const glancing = noticed >= 0 && noticed < 0.8;
    const eyes = glancing
      ? [0.95, 0.3]
      : thinking
        ? [0.6, -0.75]
        : hand === "point" && since < 1.3
          ? [0.85, 0.25]
          : look;

    // 눈 깜빡임. 가끔 두 번 잇달아.
    let shut = 0;
    if (t > blinkAt) {
      const u = (t - blinkAt) / 0.19;
      shut = u < 0.35 ? u / 0.35 : u < 0.5 ? 1 : max(0, 1 - (u - 0.5) / 0.5);
      if (u >= 1) {
        twice = !twice && Math.random() < 0.2;
        blinkAt = t + (twice ? 0.12 : 2 + Math.random() * 3);
      }
    }

    // 고개. 느린 흔들림에 말의 세기를 더한다.
    const point = hand === "point" ? 0.11 : 0;
    const nod =
      gesture === "nod" && since < 1.3
        ? sin(since * 9.6) * 0.13 * (1 - since / 1.3)
        : noticed >= 0.35 && noticed < 1.25
          ? sin((noticed - 0.35) * 7) * 0.16
          : 0;
    bow.to(gesture === "bow" && since < 1.5 ? 1 : 0, dt);
    yaw.to(
      sin(t * 0.55) * 0.05 +
        sin(t * 1.27 + 1) * (0.03 + energy * 0.09) +
        eyes[0] * (glancing ? 0.13 : 0.07) +
        point,
      dt,
    );
    pitch.to(
      sin(t * 0.8) * 0.02 +
        energy * 0.13 * sin(t * 5.3) +
        eyes[1] * 0.05 +
        (emotion === "sad" ? 0.06 : 0) +
        nod +
        bow.at * 0.42,
      dt,
    );
    roll.to(
      m.roll +
        sin(t * 0.63 + 2) * 0.018 +
        sin(t * 2.1) * energy * 0.045 +
        (thinking ? 0.07 : 0),
      dt,
    );
    lean.to(sin(t * 0.47) * 0.008 + sin(t * 1.6) * energy * 0.012, dt);
    hairA.to(-roll.at * 190 - yaw.at * 95 + sin(t * 1.3) * 2.5, dt);
    hairB.to(hairA.at * 1.15 + sin(t * 1.1 + 1) * 3, dt);

    smile.to(m.smile, dt);
    brow.to(m.brow + energy * 7 + (glancing ? 9 : 0), dt);
    tilt.to(m.tilt, dt);
    gazeX.to(eyes[0], dt);
    gazeY.to(eyes[1], dt);
    open.to(speaking ? clamp(level * 1.25) : 0, dt);
    wide.to(speaking ? shape : 0, dt);

    // 기쁠 때는 가끔 눈웃음을 짓는다.
    if (t > laughAt) {
      if (Math.random() < m.grin) laughUntil = t + 0.8 + Math.random() * 0.6;
      laughAt = t + 1.6;
    }
    const grinning = t < laughUntil && m.grin > 0;
    grin.to(grinning ? 1 : 0, dt);
    lid.to(grinning ? 0.02 : m.lid, dt);
    const face: Face = {
      open: clamp(open.at),
      wide: clamp(wide.at, -1, 1),
      smile: smile.at,
      brow: brow.at,
      tilt: tilt.at,
      lid: clamp(lid.at * (1 - shut), 0, 1.1),
      grin: clamp(grin.at),
      gazeX: gazeX.at,
      gazeY: gazeY.at,
    };
    drawFace(paint, sheet, face);
    gl!.bindTexture(gl!.TEXTURE_2D, faceTexture);
    gl!.texSubImage2D(
      gl!.TEXTURE_2D,
      0,
      0,
      0,
      gl!.RGBA,
      gl!.UNSIGNED_BYTE,
      faceCanvas,
    );
    // 화면이 그림보다 작으면 속눈썹과 입 선이 점점이 깨진다. 줄인 그림을 미리 만들어 매끈하게 한다.
    gl!.generateMipmap(gl!.TEXTURE_2D);

    const breath = 3 + sin(t * 1.75) * 3.4 - bow.at * 26;
    const { width, height } = canvas;
    gl!.viewport(0, 0, width, height);
    gl!.clearColor(0, 0, 0, 0);
    gl!.clear(gl!.COLOR_BUFFER_BIT);
    // 가로가 길면 위아래를, 세로가 길면 양옆을 자른다. 얼굴은 늘 보인다.
    const [w, h] = model.size,
      ratio = width / height,
      [fx, fy, fw, fh] = model.frame;
    const vh = max(fh, fw / ratio),
      vw = vh * ratio;
    set(
      "view",
      fx + fw / 2 - vw / 2,
      max(fy + fh, h) - vh > fy ? fy : fy + fh - vh,
      vw,
      vh,
    );
    set("size", w, h);
    set("centre", ...model.head.centre);
    set("radius", ...model.head.radius);
    set("pivot", ...model.head.pivot);
    set("neck", ...model.neck);
    set("turn", yaw.at, pitch.at, roll.at);
    set("shift", yaw.at * 40, pitch.at * 26);
    set("breath", breath);
    set("lean", lean.at);

    const put = (t: WebGLTexture, box: readonly number[], alpha = 1) => {
      set("box", box[0], box[1], box[2], box[3]);
      set("alpha", alpha);
      gl!.bindTexture(gl!.TEXTURE_2D, t);
      gl!.drawArrays(gl!.TRIANGLES, 0, GRID * GRID * 6);
    };
    for (const name of model.order) {
      if (name === "eyesAndMouth") {
        set("kind", 0);
        set("dome", model.head.dome);
        set("depth", 0);
        set("sway", 0);
        put(faceTexture, model.face.box);
        continue;
      }
      const i = names.indexOf(name),
        layer = model.layers[name];
      if (layer.kind === "hand") {
        // 손은 화면 아래에 있다가 팔꿈치를 가운데로 돌아 올라온다. 갑자기 나타나지 않는다.
        const spot = hands[layer.hand],
          up = spot.to(hand === layer.hand && !others(layer.hand) ? 1 : 0, dt);
        if (up < 0.02) continue;
        const wave =
          layer.hand === "wave"
            ? sin(since * 11) * 0.13 * exp(-max(0, since - 1.7) * 2)
            : sin(t * 2.7) * 0.02 + sin(t * 6) * energy * 0.05;
        set("kind", 2);
        set("elbow", ...layer.elbow);
        set("hand", (1 - up) * layer.away + wave * up);
        set("lift", (1 - clamp(up)) * 420 - breath * 0.6);
        put(textures[i], layer.box);
        continue;
      }
      set("kind", layer.kind === "head" ? 0 : 1);
      set("dome", layer.kind === "head" ? layer.dome : 0);
      set("depth", layer.kind === "head" ? layer.depth : 0);
      set(
        "sway",
        layer.kind === "head"
          ? layer.loose === 2
            ? hairB.at
            : layer.loose === 1
              ? hairA.at
              : 0
          : 0,
      );
      set("hairY", ...model.hairY);
      put(textures[i], layer.box);
    }
  }
  return {
    draw,
    close: () => gl.getExtension("WEBGL_lose_context")?.loseContext(),
  };
}
