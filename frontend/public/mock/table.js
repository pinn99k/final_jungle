import * as THREE from "./lib/three.module.js";
// 자리 표시용 식탁. 국환의 상품 3D가 오면 GLB로 바꾼다.
function wood() {
  const c = document.createElement("canvas");
  c.width = c.height = 1024;
  const g = c.getContext("2d");
  g.translate(512, 512);
  let s = 7;
  const r = () => (s = (s * 16807) % 2147483647) / 2147483647;
  const cols = [
    "#7b5338",
    "#936a48",
    "#6a4630",
    "#a57a55",
    "#84603f",
    "#9c6f4d",
    "#5e3f2c",
  ];
  const n = 30;
  for (let i = 0; i < n; i++) {
    g.save();
    g.rotate((i / n) * Math.PI * 2);
    g.beginPath();
    g.moveTo(0, 0);
    g.lineTo(520, -520 * Math.tan(Math.PI / n) - 1);
    g.lineTo(520, 520 * Math.tan(Math.PI / n) + 1);
    g.closePath();
    g.fillStyle = cols[Math.floor(r() * cols.length)];
    g.fill();
    g.clip();
    for (let k = 0; k < 16; k++) {
      g.strokeStyle = `rgba(40,22,12,${0.08 + r() * 0.22})`;
      g.lineWidth = 1 + r() * 3;
      const y = (r() - 0.5) * 110;
      g.beginPath();
      g.moveTo(20, y * 0.1);
      g.bezierCurveTo(200, y * 0.5 + r() * 8, 350, y * 0.8, 520, y);
      g.stroke();
    }
    g.strokeStyle = "rgba(30,16,9,.7)";
    g.lineWidth = 2.5;
    g.beginPath();
    g.moveTo(0, 0);
    g.lineTo(520, -520 * Math.tan(Math.PI / n));
    g.stroke();
    g.restore();
  }
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  t.anisotropy = 8;
  return t;
}
export function table(canvas) {
  const R = new THREE.WebGLRenderer({
    canvas,
    alpha: true,
    antialias: true,
    preserveDrawingBuffer: true,
  });
  R.setPixelRatio(devicePixelRatio);
  const S = new THREE.Scene(),
    C = new THREE.PerspectiveCamera(24, 1, 0.1, 20),
    G = new THREE.Group();
  S.add(G);
  S.add(new THREE.HemisphereLight("#fff6ee", "#8a6a58", 2.4));
  const L = new THREE.DirectionalLight("#fff", 2.6);
  L.position.set(-2, 4, 3);
  S.add(L);
  const iron = new THREE.MeshStandardMaterial({
      color: "#2d2a2a",
      roughness: 0.55,
      metalness: 0.35,
    }),
    top = new THREE.MeshStandardMaterial({ map: wood(), roughness: 0.62 });
  const add = (g, m, x = 0, y = 0, z = 0) => {
    const o = new THREE.Mesh(g, m);
    o.position.set(x, y, z);
    G.add(o);
    return o;
  };
  const disc = add(new THREE.CircleGeometry(0.9, 96), top, 0, 0.631, 0);
  disc.rotation.x = -Math.PI / 2;
  add(new THREE.CylinderGeometry(0.915, 0.915, 0.075, 96), iron, 0, 0.592, 0);
  for (let i = 0; i < 16; i++) {
    const a = (i / 16) * Math.PI * 2;
    add(
      new THREE.SphereGeometry(0.014, 10, 10),
      new THREE.MeshStandardMaterial({
        color: "#a99c92",
        metalness: 0.6,
        roughness: 0.35,
      }),
      Math.cos(a) * 0.916,
      0.592,
      Math.sin(a) * 0.916,
    );
  }
  add(new THREE.CylinderGeometry(0.05, 0.05, 0.75, 24), iron, 0, 0.2, 0);
  add(new THREE.CylinderGeometry(0.075, 0.075, 0.42, 24), iron, 0, -0.28, 0);
  add(new THREE.CylinderGeometry(0.1, 0.1, 0.05, 24), iron, 0, -0.08, 0);
  for (let i = 0; i < 4; i++) {
    const h = new THREE.Group();
    h.rotation.y = (i * Math.PI) / 2 + 0.5;
    G.add(h);
    const bar = (ax, ay, bx, by) => {
      const l = Math.hypot(bx - ax, by - ay),
        m = new THREE.Mesh(new THREE.BoxGeometry(l, 0.06, 0.06), iron);
      m.position.set((ax + bx) / 2, (ay + by) / 2, 0);
      m.rotation.z = Math.atan2(by - ay, bx - ax);
      h.add(m);
    };
    bar(0.05, -0.16, 0.42, -0.06);
    bar(0.42, -0.06, 0.66, -0.72);
    bar(0.05, -0.42, 0.5, -0.3);
  }
  const shade = new THREE.Mesh(
    new THREE.CircleGeometry(0.72, 64),
    new THREE.MeshBasicMaterial({
      color: "#7d3f22",
      transparent: true,
      opacity: 0.12,
    }),
  );
  shade.rotation.x = -Math.PI / 2;
  shade.position.y = -0.755;
  G.add(shade);
  let yaw = 0.35,
    zoom = 1,
    drag = null;
  const draw = () => {
    const w = canvas.clientWidth,
      h = canvas.clientHeight;
    R.setSize(w, h, false);
    C.aspect = w / h;
    const d = Math.max(6, 5.35 / C.aspect) / zoom;
    C.position.set(0, d * 0.29, d);
    C.lookAt(0, -0.07, 0);
    C.updateProjectionMatrix();
    G.rotation.y = yaw;
    R.render(S, C);
  };
  canvas.onpointerdown = (e) => {
    drag = [e.clientX, yaw];
    canvas.setPointerCapture(e.pointerId);
  };
  canvas.onpointermove = (e) => {
    if (drag) {
      yaw = drag[1] + (e.clientX - drag[0]) * 0.01;
      draw();
    }
  };
  canvas.onpointerup = () => (drag = null);
  new ResizeObserver(draw).observe(canvas);
  draw();
  return {
    turn() {
      yaw += 0.6;
      draw();
    },
    zoom(k) {
      zoom = Math.min(1.8, Math.max(0.7, zoom * k));
      draw();
    },
    reset() {
      yaw = 0.35;
      zoom = 1;
      draw();
    },
  };
}
