// 3D 진행자: 모델 파일(GLB) 하나와 소리를 받아 화면에서 바로 움직인다.
import * as THREE from "./lib/three.module.js";
import { GLTFLoader } from "./lib/GLTFLoader.js";
const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x));
const noise = (t, k) =>
  (Math.sin(t * 1.0 + k * 7.1) +
    Math.sin(t * 1.73 + k * 3.3) * 0.7 +
    Math.sin(t * 0.47 + k * 1.9) * 0.9) /
  2.6;

// ---- 소리에서 입 모양 찾기: 30ms 조각의 크기와 울림(포먼트 두 개)
export function hear(pcm, sr, at) {
  const step = Math.max(1, Math.round(sr / 11025)),
    n = 330,
    x = new Float32Array(n);
  let e = 0,
    s0 = Math.floor(at * sr) - ((n * step) >> 1);
  for (let i = 0; i < n; i++) {
    let v = 0;
    for (let k = 0; k < step; k++) v += pcm[s0 + i * step + k] || 0;
    x[i] = v / step;
    e += x[i] * x[i];
  }
  const rms = Math.sqrt(e / n);
  if (rms < 0.008) return { rms, f1: 500, f2: 1500 };
  for (let i = n - 1; i > 0; i--)
    x[i] =
      (x[i] - 0.93 * x[i - 1]) *
      (0.54 - 0.46 * Math.cos((2 * Math.PI * i) / (n - 1)));
  const P = 12,
    r = new Float64Array(P + 1),
    a = new Float64Array(P + 1);
  a[0] = 1;
  for (let k = 0; k <= P; k++)
    for (let i = k; i < n; i++) r[k] += x[i] * x[i - k];
  let E = r[0] * 1.0001 + 1e-9;
  for (let i = 1; i <= P; i++) {
    let s = r[i];
    for (let j = 1; j < i; j++) s += a[j] * r[i - j];
    const k = -s / E,
      b = a.slice();
    for (let j = 1; j < i; j++) a[j] = b[j] + k * b[i - j];
    a[i] = k;
    E *= 1 - k * k;
  }
  const fs = sr / step,
    pk = [];
  let p1 = 0,
    p0 = 0;
  for (let f = 240; f < 3600; f += 30) {
    let re = 0,
      im = 0;
    const w = (2 * Math.PI * f) / fs;
    for (let j = 0; j <= P; j++) {
      re += a[j] * Math.cos(w * j);
      im -= a[j] * Math.sin(w * j);
    }
    const m = 1 / (re * re + im * im);
    if (p1 > p0 && p1 > m) pk.push(f - 30);
    p0 = p1;
    p1 = m;
  }
  const f1 = pk.find((f) => f < 1150) || 450,
    f2 = pk.find((f) => f > Math.max(f1 + 250, 750)) || 1500;
  return { rms, f1, f2 };
}

// 팔 자세 (왼팔 기준 각도, 오른팔은 뒤집음). 쉼: 손끝을 모은 자세, 폄: 손바닥을 내보이는 자세
const ARM = {
  rest: {
    upperarm01: [-13, 0, 1],
    lowerarm01: [-68, 4, 0],
    lowerarm02: [0, -44, 0],
    wrist: [0, 0, -12],
    "finger2-1": [6, 0, -8],
    "finger3-1": [2, 0, -10],
    "finger4-1": [-3, 0, -14],
    "finger5-1": [-9, 0, -16],
  },
  open: {
    upperarm01: [-15, 0, 4],
    lowerarm01: [-79, 0, 0],
    lowerarm02: [0, 14, 0],
    wrist: [4, 0, 8],
    "finger2-1": [5, 0, -5],
    "finger3-1": [2, 0, -9],
    "finger4-1": [-3, 0, -14],
    "finger5-1": [-8, 0, -18],
  },
};

export class Host {
  constructor(
    canvas,
    { width, height, pixelRatio = 1, antialias = true, lite = false } = {},
  ) {
    this.lite = lite; // 그래픽카드 없는 서버용: 텍스처를 덜 촘촘히 읽는다
    this.r = new THREE.WebGLRenderer({
      canvas,
      antialias,
      alpha: true,
      powerPreference: "high-performance",
    });
    this.r.setPixelRatio(pixelRatio);
    this.scene = new THREE.Scene();
    this.cam = new THREE.PerspectiveCamera(16, 1, 0.1, 10);
    this.m = {};
    this.v = {};
    this.t = 0;
    this.yaw = 0;
    this.level = 0;
    this.next = 1.2;
    this.look = { x: 0, y: 0, tx: 0, ty: 0, until: 2 };
    this.sway = {};
    this.peak = 0.05;
    this.resize(width || canvas.clientWidth, height || canvas.clientHeight);
  }
  resize(w, h) {
    this.r.setSize(w, h, false);
    this.cam.aspect = w / h;
    this.frame();
  }
  // 화면 비율이 달라도 머리와 어깨가 알맞게 들어오게 한다
  frame(zoom = this.zoom || 1) {
    this.zoom = zoom;
    const y = this.eyeY || 0.72,
      a = this.cam.aspect,
      hgt = Math.max(0.54, 0.42 / a) / zoom,
      d = hgt / 2 / Math.tan((this.cam.fov * Math.PI) / 360);
    this.cam.position.set(
      Math.sin(this.yaw) * d,
      y + 0.0,
      Math.cos(this.yaw) * d,
    );
    this.cam.lookAt(0, y - hgt * (this.lift ?? 0.235), 0);
    this.cam.updateProjectionMatrix();
  }
  // data: GLB 파일의 ArrayBuffer 또는 주소
  async load(data) {
    if (typeof data === "string")
      data = await (await fetch(data)).arrayBuffer();
    const g = await new GLTFLoader()
      .register((p) => {
        p.textureLoader = new THREE.TextureLoader(p.options.manager);
        return { name: "plain-image" };
      })
      .parseAsync(data, "");
    if (this.root) {
      this.scene.remove(this.root);
      this.root.traverse((o) => {
        o.geometry?.dispose();
        o.material?.map?.dispose();
        o.material?.dispose();
      });
    }
    this.root = g.scene;
    this.info = g.asset.extras;
    this.eyeY = this.info.eye[1];
    this.bones = {};
    this.rest = {};
    this.meshes = [];
    this.faces = [];
    const info = this.info;
    g.scene.traverse((o) => {
      if (o.isBone) this.bones[o.name] = o;
      if (o.isMesh) {
        o.frustumCulled = false;
        o.material.toneMapped = false;
        this.meshes.push(o);
        if (o.material.map) {
          o.material.map.anisotropy = this.lite ? 1 : 4;
          if (this.lite)
            o.material.map.minFilter = THREE.LinearMipmapNearestFilter;
        }
        o.renderOrder =
          { hair: 0, lash: 1, skin: 2, top: 3, hands: 3 }[o.material.name] ?? 4;
        if (o.material.name === "eye")
          o.material = eyeMaterial(o.material.map, info);
        if (o.material.name === "teeth" || o.material.name === "tongue")
          o.material = innerMaterial(o.material.color, info);
        if (o.material.name === "hair") o.material.side = THREE.DoubleSide;
        if (o.morphTargetDictionary) this.sparse(o);
      }
    });
    this.scene.add(g.scene);
    g.scene.updateMatrixWorld(true);
    for (const [k, b] of Object.entries(this.bones))
      this.rest[k] = {
        q: b.quaternion.clone(),
        pw: b.parent.getWorldQuaternion(new THREE.Quaternion()),
        p: b.position.clone(),
      };
    this.frame();
    return this;
  }
  // 표정은 CPU에서 더한다: 움직이는 점만 모아 두고, 켜진 표정만 더해 올린다
  sparse(o) {
    const g = o.geometry,
      base = g.attributes.position.array.slice(),
      list = {},
      touched = new Set();
    for (const [k, i] of Object.entries(o.morphTargetDictionary)) {
      const a = g.morphAttributes.position[i].array,
        id = [],
        d = [];
      for (let v = 0; v < a.length; v += 3)
        if (Math.abs(a[v]) + Math.abs(a[v + 1]) + Math.abs(a[v + 2]) > 2e-5) {
          id.push(v);
          d.push(a[v], a[v + 1], a[v + 2]);
          touched.add(v);
        }
      list[k] = { id: Uint32Array.from(id), d: Float32Array.from(d) };
    }
    g.morphAttributes = {};
    o.morphTargetInfluences = undefined;
    o.morphTargetDictionary = undefined;
    g.attributes.position.setUsage(THREE.DynamicDrawUsage);
    (this.faces ??= []).push({
      at: g.attributes.position,
      base,
      list,
      touched: Uint32Array.from(touched),
    });
  }
  // 뼈를 화면 기준 축으로 돌린다 (x: 끄덕, y: 돌림, z: 갸웃)
  turn(name, x, y, z) {
    const b = this.bones[name],
      r = this.rest[name];
    if (!b) return;
    const q = Host.q.setFromEuler(Host.e.set(x, y, z, "YXZ")),
      pi = Host.p.copy(r.pw).invert();
    b.quaternion.copy(pi.multiply(q).multiply(r.pw)).multiply(r.q);
  }
  set(k, v) {
    this.m[k] = v;
  }
  // 1초에 여러 번 부른다. s: hear()의 결과 (말이 없으면 null)
  update(dt, s) {
    dt = Math.min(dt, 0.1);
    const t = (this.t += dt),
      v = this.v,
      ease = (k, to, up, down) =>
        (v[k] =
          (v[k] ?? 0) +
          (to - (v[k] ?? 0)) *
            (1 - Math.exp(-dt / (to > (v[k] ?? 0) ? up : down))));
    s = s || { rms: 0, f1: 500, f2: 1500 };
    const rms = s.rms;
    this.peak = Math.max(this.peak * Math.exp(-dt / 4), rms, 0.04);
    const loud = clamp((rms / this.peak) * 1.25 - 0.06);
    const on = loud > 0.08 ? 1 : 0,
      open =
        on * Math.pow(loud, 0.55) * (0.3 + 0.7 * clamp((s.f1 - 330) / 560)),
      wide = on * clamp((s.f2 - 1650) / 1000),
      round = on * clamp((1330 - s.f2) / 420) * clamp((820 - s.f1) / 250);
    const O = ease("open", open, 0.045, 0.075),
      W = ease("wide", wide, 0.06, 0.1),
      R = ease("round", round, 0.06, 0.1),
      L = ease("loud", loud, 0.05, 0.22),
      talk = ease("talk", on, 0.12, 0.7),
      mood = ease("mood", 0.5 + 0.5 * noise(t * 0.35, 4), 0.8, 0.8);
    // 입
    const smile = (0.16 + 0.16 * mood) * (1 - 0.55 * R) * (1 - 0.35 * O),
      m = (this.m = {});
    m.jawOpen = 0.5 * O * (1 - 0.3 * R) + 0.02 * talk;
    m.mouthFunnel = 0.55 * R;
    m.mouthPucker = 0.42 * R * (1 - 0.4 * O);
    m.mouthStretchLeft = m.mouthStretchRight = 0.22 * W;
    m.mouthLowerDownLeft = m.mouthLowerDownRight = 0.22 * O + 0.2 * W * on;
    m.mouthUpperUpLeft = m.mouthUpperUpRight = 0.14 * O + 0.12 * W * on;
    m.mouthSmileLeft = smile + 0.12 * W;
    m.mouthSmileRight = smile * 1.05 + 0.12 * W;
    m.mouthShrugUpper = 0.06 * L;
    // 눈: 깜빡임, 시선
    if (t > this.next) {
      this.bl = t;
      this.next = t + (Math.random() < 0.16 ? 0.32 : 2.2 + Math.random() * 3.2);
    }
    const b = t - (this.bl ?? -9),
      blink =
        b < 0.07
          ? b / 0.07
          : b < 0.11
            ? 1
            : b < 0.27
              ? 1 - (b - 0.11) / 0.16
              : 0,
      bk = blink * blink * (3 - 2 * blink);
    const lk = this.look;
    if (t > lk.until) {
      const aside = !lk.aside && Math.random() < 0.22;
      lk.aside = aside;
      lk.tx = aside ? 0.2 + Math.random() * 0.08 : (Math.random() - 0.5) * 0.05;
      lk.ty = aside ? -0.1 : (Math.random() - 0.5) * 0.035;
      lk.until =
        t + (aside ? 0.9 + Math.random() * 0.6 : 1.0 + Math.random() * 1.8);
    }
    const k = 1 - Math.exp(-dt / 0.035);
    lk.x += (lk.tx - lk.x) * k;
    lk.y += (lk.ty - lk.y) * k;
    const sq = 0.1 + 0.12 * mood + 0.05 * L;
    m.eyeSquintLeft = m.eyeSquintRight = sq;
    m.cheekSquintLeft = m.cheekSquintRight = sq * 0.8;
    m.eyeBlinkLeft = m.eyeBlinkRight = clamp(
      bk + clamp(-lk.y * 1.1, 0, 0.2) * (1 - bk),
    );
    const brow = ease("brow", clamp((L - 0.55) * 1.5) * talk, 0.1, 0.35);
    m.browInnerUp = 0.22 * brow + 0.06 * mood;
    m.browOuterUpLeft = 0.26 * brow;
    m.browOuterUpRight = 0.22 * brow;
    // 고개, 몸: 말의 세기에 맞춰 끄덕이고, 쉬지 않고 조금씩 움직인다
    const g = 0.35 + 0.65 * talk,
      nod = ease("nod", L * talk, 0.09, 0.26),
      hx = ease("hx", lk.x, 0.22, 0.22),
      hy = ease("hy", lk.y, 0.22, 0.22);
    const rx = 0.03 * noise(t * 0.9, 1) * g + 0.075 * nod - 0.02 - hy * 0.35,
      ry = 0.07 * noise(t * 0.62, 2) * g + hx * 0.55,
      rz = 0.045 * noise(t * 0.55, 3) * g + 0.02 * nod * Math.sin(t * 0.8);
    this.turn("neck01", rx * 0.25, ry * 0.25, rz * 0.3);
    this.turn("neck03", rx * 0.25, ry * 0.25, rz * 0.3);
    this.turn("head", rx * 0.5, ry * 0.5, rz * 0.4);
    const br = Math.sin(t * 1.55);
    this.turn(
      "spine02",
      0.006 * br + 0.012 * nod,
      0.025 * noise(t * 0.4, 6) * g,
      0.012 * noise(t * 0.37, 8) * g,
    );
    this.turn("clavicle_L", 0, 0, 0.012 * br);
    this.turn("clavicle_R", 0, 0, -0.012 * br);
    this.turn("eye_L", -(lk.y - hy * 0.4) * 1.0, lk.x - hx * 0.5, 0);
    this.turn("eye_R", -(lk.y - hy * 0.4) * 1.0, lk.x - hx * 0.5, 0);
    // 손: 말을 시작하거나 힘을 줄 때 한 손이나 두 손을 편다
    const A = (this.arm ??= {
      L: 0,
      R: 0,
      vL: 0,
      vR: 0,
      tL: 0,
      tR: 0,
      until: 0,
    });
    if (t > A.until) {
      const r = Math.random(),
        go = talk > 0.5;
      A.tR = go && r < 0.62 ? 0.75 + 0.25 * Math.random() : 0;
      A.tL = go && r > 0.4 ? 0.7 + 0.3 * Math.random() : 0;
      if (go && r > 0.86) A.tL = A.tR = 0;
      A.until = t + (go ? 0.9 + Math.random() * 1.5 : 0.25);
    }
    for (const [S, sg] of [
      ["L", 1],
      ["R", -1],
    ]) {
      A["v" + S] += ((A["t" + S] - A[S]) * 60 - A["v" + S] * 13) * dt;
      A[S] += A["v" + S] * dt;
      const g = A[S],
        d = Math.PI / 180;
      for (const n in ARM.rest) {
        const a = ARM.rest[n],
          o = ARM.open[n],
          q = (i) => a[i] + (o[i] - a[i]) * g;
        let x = q(0),
          y = q(1),
          z = q(2);
        if (n === "lowerarm01") {
          x += nod * 9 * (0.4 + g) + 1.5 * noise(t * 0.7, sg + 9);
          y += 2 * noise(t * 0.5, sg + 5);
        }
        if (n === "wrist") x += nod * 8 * g;
        this.turn(n + "_" + S, x * d, y * d * sg, z * d * sg);
      }
    }
    // 머리카락: 고개를 조금 늦게 따라온다
    for (const [n, w] of [
      ["hair_L", 1],
      ["hair_R", 1],
      ["hair_B", 0.7],
    ]) {
      const h = (this.sway[n] ??= { x: 0, z: 0, vx: 0, vz: 0 });
      const tx = -rx * 0.75,
        tz = -rz * 0.85 - ((ry - (this.pry ?? ry)) / dt) * 0.06;
      h.vx += ((tx - h.x) * 70 - h.vx * 9) * dt;
      h.vz += ((tz - h.z) * 70 - h.vz * 9) * dt;
      h.x += h.vx * dt;
      h.z += h.vz * dt;
      this.turn(n, h.x * w, 0, h.z * w);
    }
    this.pry = ry;
    for (const f of this.faces) {
      const a = f.at.array,
        b = f.base;
      for (const v of f.touched) {
        a[v] = b[v];
        a[v + 1] = b[v + 1];
        a[v + 2] = b[v + 2];
      }
      for (const k in m) {
        const w = m[k],
          q = f.list[k];
        if (!q || w < 0.002) continue;
        for (let i = 0, j = 0; i < q.id.length; i++, j += 3) {
          const v = q.id[i];
          a[v] += w * q.d[j];
          a[v + 1] += w * q.d[j + 1];
          a[v + 2] += w * q.d[j + 2];
        }
      }
      f.at.needsUpdate = true;
    }
  }
  draw() {
    this.r.render(this.scene, this.cam);
  }
}
Host.q = new THREE.Quaternion();
Host.p = new THREE.Quaternion();
Host.e = new THREE.Euler();

function patch(mat, decl, code) {
  // 눈과 입속만 그늘을 더한다
  mat.onBeforeCompile = (s) => {
    s.vertexShader = s.vertexShader
      .replace("#include <common>", "#include <common>\nvarying vec3 vO;")
      .replace(
        "#include <begin_vertex>",
        "#include <begin_vertex>\nvO=position;",
      );
    s.fragmentShader = s.fragmentShader
      .replace(
        "#include <common>",
        "#include <common>\nvarying vec3 vO;\n" + decl,
      )
      .replace(
        "#include <opaque_fragment>",
        code + "\n#include <opaque_fragment>",
      );
  };
  mat.customProgramCacheKey = () => code;
  return mat;
}
const f = (x) => Number(x).toFixed(5);
function eyeMaterial(map, i) {
  return patch(
    new THREE.MeshBasicMaterial({
      map,
      toneMapped: false,
      name: "eye",
      polygonOffset: true,
      polygonOffsetFactor: 3,
      polygonOffsetUnits: 60,
    }),
    "",
    `vec3 q=(vO-vec3(sign(vO.x)*${f(i.eye[0])},${f(i.eye[1])},${f(i.eye[2])}))/${f(i.eyeR)};
    outgoingLight*=mix(1.,.46,smoothstep(.15,.78,q.y))*mix(1.,.80,smoothstep(.35,1.,abs(q.x)));
    outgoingLight+=vec3(.95)*smoothstep(.17,.12,length((q.xy-vec2(-.16,.17))*vec2(1.,.9)))+vec3(.42)*smoothstep(.085,.05,length(q.xy-vec2(.22,-.24)));`,
  );
}
function innerMaterial(color, i) {
  return patch(
    new THREE.MeshBasicMaterial({ color, toneMapped: false }),
    "",
    `float d=${f(i.mouth[2])}-vO.z; outgoingLight*=mix(.86,.10,smoothstep(.004,.050,d));`,
  );
}
