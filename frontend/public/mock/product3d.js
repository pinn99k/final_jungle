import * as THREE from "./lib/three.module.js";
import { GLTFLoader } from "./lib/GLTFLoader.js";

// 금속에 비칠 밝은 방. 없으면 쇠로 된 곳이 까맣게 나온다.
function room(renderer) {
  const scene = new THREE.Scene();
  scene.background = new THREE.Color("#b9aca3");
  const panel = (color, power, w, h, x, y, z) => {
    const m = new THREE.Mesh(
      new THREE.PlaneGeometry(w, h),
      new THREE.MeshBasicMaterial({ color, side: THREE.DoubleSide }),
    );
    m.material.color.multiplyScalar(power);
    m.position.set(x, y, z);
    m.lookAt(0, 0, 0);
    scene.add(m);
  };
  panel("#ffffff", 5, 6, 6, 0, 6, 1);
  panel("#fff4ea", 4, 3, 6, -6, 2, 3);
  panel("#ffffff", 2, 3, 6, 6, 1, 3);
  const pmrem = new THREE.PMREMGenerator(renderer);
  const map = pmrem.fromScene(scene, 0.04).texture;
  pmrem.dispose();
  return map;
}

/** GLB 하나를 canvas에 띄운다. 끌면 돌고, 어떤 크기의 파일이든 화면에 맞춘다. */
export async function product3d(canvas, url) {
  const { scene: model } = await new GLTFLoader().loadAsync(url);
  const renderer = new THREE.WebGLRenderer({
    canvas,
    alpha: true,
    antialias: true,
    preserveDrawingBuffer: true,
  });
  renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.05;
  const scene = new THREE.Scene();
  scene.environment = room(renderer);
  const sun = new THREE.DirectionalLight("#fff", 1.4);
  sun.position.set(-2, 4, 3);
  scene.add(sun);

  const box = new THREE.Box3().setFromObject(model);
  const size = box.getSize(new THREE.Vector3());
  const radius = Math.hypot(size.x, size.y, size.z) / 2;
  model.position.sub(box.getCenter(new THREE.Vector3()));
  const turner = new THREE.Group();
  turner.add(model);
  scene.add(turner);
  const shade = new THREE.Mesh(
    new THREE.CircleGeometry(Math.max(size.x, size.z) * 0.36, 64),
    new THREE.MeshBasicMaterial({
      color: "#7d3f22",
      transparent: true,
      opacity: 0.12,
    }),
  );
  shade.rotation.x = -Math.PI / 2;
  shade.position.y = -size.y / 2;
  turner.add(shade);

  const camera = new THREE.PerspectiveCamera(24, 1, radius / 50, radius * 50);
  const START = { yaw: 0.35, pitch: 0.3, zoom: 1.22 };
  const view = { ...START };
  const draw = () => {
    const w = canvas.clientWidth,
      h = canvas.clientHeight;
    if (!w || !h) return;
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    const half = Math.tan((camera.fov * Math.PI) / 360);
    const far =
      (radius * 1.12) / Math.min(half, half * camera.aspect) / view.zoom;
    camera.position.set(
      0,
      Math.sin(view.pitch) * far,
      Math.cos(view.pitch) * far,
    );
    camera.lookAt(0, 0, 0);
    camera.updateProjectionMatrix();
    turner.rotation.y = view.yaw;
    renderer.render(scene, camera);
  };
  let drag = null;
  canvas.onpointerdown = (e) => {
    drag = [e.clientX, e.clientY, view.yaw, view.pitch];
    canvas.setPointerCapture(e.pointerId);
  };
  canvas.onpointermove = (e) => {
    if (!drag) return;
    view.yaw = drag[2] + (e.clientX - drag[0]) * 0.01;
    view.pitch = Math.min(
      1.2,
      Math.max(0, drag[3] + (e.clientY - drag[1]) * 0.006),
    );
    draw();
  };
  canvas.onpointerup = canvas.onpointercancel = () => (drag = null);
  const watch = new ResizeObserver(draw);
  watch.observe(canvas);
  draw();
  return {
    zoom(k) {
      view.zoom = Math.min(1.8, Math.max(0.7, view.zoom * k));
      draw();
    },
    reset() {
      Object.assign(view, START);
      draw();
    },
    stop() {
      watch.disconnect();
      renderer.dispose();
    },
  };
}
