import {
  ACESFilmicToneMapping,
  Box3,
  DirectionalLight,
  Group,
  LoadingManager,
  Mesh,
  MeshStandardMaterial,
  PerspectiveCamera,
  PMREMGenerator,
  Scene,
  Texture,
  Vector3,
  WebGLRenderer,
  type WebGLRenderTarget,
} from "three";
import { DRACOLoader } from "three/addons/loaders/DRACOLoader.js";
import { GLTFLoader } from "three/addons/loaders/GLTFLoader.js";
import { RoomEnvironment } from "three/addons/environments/RoomEnvironment.js";
import wrapper from "three/examples/jsm/libs/draco/gltf/draco_wasm_wrapper.js?url";
import wasm from "three/examples/jsm/libs/draco/gltf/draco_decoder.wasm?url";
import type { ProductLight } from "./productLight";
import type { ProductModel } from "./model";
import {
  enlargedStageView,
  stageModelSize,
  stageView,
  type ModelView,
} from "./modelView";

function localFiles(url: string) {
  if (url === "draco_wasm_wrapper.js") return wrapper;
  if (url === "draco_decoder.wasm") return wasm;
  if (url.startsWith("blob:")) return url;
  throw new Error("외부 파일이 필요한 3D는 열 수 없어요.");
}

function release(root: Group) {
  const maps = new Set<Texture>();
  root.traverse((mesh) => {
    if (!(mesh instanceof Mesh)) return;
    mesh.geometry.dispose();
    for (const material of [mesh.material].flat()) {
      for (const value of Object.values(material)) {
        if (value instanceof Texture) maps.add(value);
      }
      material.dispose();
    }
  });
  for (const map of maps) {
    map.dispose();
    if (typeof ImageBitmap !== "undefined" && map.image instanceof ImageBitmap)
      map.image.close();
  }
}

async function decode(model: Extract<ProductModel, { draco: ArrayBuffer }>) {
  const manager = new LoadingManager().setURLModifier(localFiles);
  const decoder = new DRACOLoader(manager)
    .setDecoderConfig({ type: "wasm" })
    .setWorkerLimit(1);
  const loader = new GLTFLoader(manager).setDRACOLoader(decoder);
  let expired = false;
  let timer: number | undefined;
  try {
    // 디코더 워커가 답하지 않아도 상품 사진과 방송 조작은 계속 쓸 수 있다.
    // 로컬 시청 창에서는 진행 창의 ArrayBuffer를 그대로 넘기면 GLTFLoader가 JSON으로 오인한다.
    const bytes =
      model.draco instanceof ArrayBuffer
        ? model.draco
        : structuredClone(model.draco);
    const { scene } = await Promise.race([
      loader.parseAsync(bytes, "").then((result) => {
        if (expired) release(result.scene);
        return result;
      }),
      new Promise<never>((_, reject) => {
        timer = window.setTimeout(() => {
          expired = true;
          reject(new Error("3D 해제 시간이 지났어요."));
        }, 20_000);
      }),
    ]);
    const mesh = scene.children[0];
    if (
      !(mesh instanceof Mesh) ||
      mesh.geometry.attributes.position?.count !== model.vertices ||
      mesh.geometry.index?.count !== model.indices ||
      !(mesh.material instanceof MeshStandardMaterial) ||
      !mesh.material.map ||
      !mesh.material.normalMap ||
      !mesh.material.roughnessMap ||
      !mesh.material.metalnessMap
    ) {
      release(scene);
      throw new Error("상품 모양이나 재질을 확인할 수 없어요.");
    }
    return scene;
  } finally {
    clearTimeout(timer);
    decoder.dispose();
  }
}

export async function dracoRenderer(
  canvas: HTMLCanvasElement,
  model: Extract<ProductModel, { draco: ArrayBuffer }>,
  signal: AbortSignal,
  outputSize?: number,
) {
  const root = await decode(model);
  let renderer: WebGLRenderer | undefined;
  let env: WebGLRenderTarget | undefined;
  function dispose() {
    release(root);
    env?.dispose();
    renderer?.dispose();
    renderer?.forceContextLoss();
  }
  try {
    signal.throwIfAborted();
    const box = new Box3().setFromObject(root, true);
    const size = box.getSize(new Vector3());
    const dim = size.length();
    if (!(dim > 0 && Number.isFinite(dim)))
      throw new Error("상품 크기를 확인해 주세요.");
    root.position.sub(box.getCenter(new Vector3()));
    const pivot = new Group();
    pivot.add(root);
    pivot.scale.setScalar(1 / dim);
    const gl = new WebGLRenderer({ canvas, alpha: true, antialias: true });
    renderer = gl;
    gl.toneMapping = ACESFilmicToneMapping;
    gl.toneMappingExposure = 1.12;
    const room = new RoomEnvironment();
    const pmrem = new PMREMGenerator(gl);
    try {
      env = pmrem.fromScene(room, 0.035, 0.1, 100, { size: 128 });
    } finally {
      room.dispose();
      pmrem.dispose();
    }
    const scene = new Scene();
    scene.environment = env.texture;
    scene.environmentIntensity = 0.96;
    const key = new DirectionalLight(0xfff5e7, 1.3);
    key.position.set(-3, 4, 4);
    scene.add(pivot, key);
    const fill = new DirectionalLight(0xffffff, 0);
    fill.position.set(4, 1, 2);
    if (!outputSize) scene.add(fill);
    const camera = new PerspectiveCamera(18, 1, 0.05, 12);
    camera.position.z = 3.79;
    const rad = Math.PI / 180;
    const slope = Math.tan((camera.fov / 2) * rad);
    const heightRatio = size.y / dim / (2 * camera.position.z * slope);
    const half = size.clone().multiplyScalar(0.5 / dim);
    const corner = new Vector3();

    // 가까운 쪽이 더 크게 보이므로 회전한 경계 상자의 여덟 꼭짓점을 원근 투영한다.
    function fitZoom(aspect: number) {
      let horizontal = 0,
        vertical = 0;
      for (let i = 0; i < 8; i++) {
        corner
          .set(
            i & 1 ? half.x : -half.x,
            i & 2 ? half.y : -half.y,
            i & 4 ? half.z : -half.z,
          )
          .applyQuaternion(pivot.quaternion);
        const depth = camera.position.z - corner.z;
        horizontal = Math.max(horizontal, Math.abs(corner.x) / aspect / depth);
        vertical = Math.max(vertical, Math.abs(corner.y) / depth);
      }
      const extent = Math.max(horizontal, vertical);
      return {
        fit: (0.95 * slope) / extent,
        width: (0.95 * horizontal) / extent,
        height: (0.95 * vertical) / extent,
      };
    }

    return {
      dispose,
      heightRatio,
      draw(
        view: ModelView,
        stage = false,
        light: ProductLight = "neutral",
        resolution = 1,
      ) {
        const w = outputSize ?? canvas.clientWidth;
        const h = outputSize ?? canvas.clientHeight;
        if (!w || !h) return false;
        const ratio = outputSize
          ? 1
          : resolution *
            Math.min(window.devicePixelRatio, 1536 / Math.max(w, h));
        const width = Math.max(1, Math.round(w * ratio)),
          height = Math.max(1, Math.round(h * ratio));
        if (canvas.width !== width || canvas.height !== height)
          gl.setSize(width, height, false);
        // V11 원본에서 상품 앞면은 오른쪽을 향한다. 비교 화면의 기울기도 그대로 적용한다.
        pivot.rotation.set(0.075 + view.pitch * rad, (view.yaw - 90) * rad, 0);
        const aspect = w / h;
        const enlarged = stage && view.zoom > 1;
        const tone = enlarged ? light : "neutral";
        // 3D를 크게 볼 때만 어두운 면에 빛을 더하고 밝은 표면의 반사광을 줄인다.
        fill.intensity = tone === "dark" ? 0.68 : 0;
        gl.toneMappingExposure =
          tone === "dark" ? 1.19 : tone === "bright" ? 0.98 : 1.12;
        if (enlarged) {
          const bounds = fitZoom(aspect);
          view = enlargedStageView(
            view,
            aspect,
            stageModelSize(heightRatio),
            bounds.fit,
          );
          if (view.detail !== undefined) {
            // 가느다란 상품을 옆으로 끌어 화면 밖으로 밀어내지 않도록 축마다 제한한다.
            const limit = (offset: number, size: number) => {
              const max = Math.max(0, (size * view.detail! - 1) / 2);
              return Math.min(max, Math.max(-max, offset));
            };
            view.x = limit(view.x, bounds.width);
            view.y = limit(view.y, bounds.height);
          }
        } else if (stage) view = stageView(view, heightRatio);
        camera.zoom = stage ? view.zoom : view.zoom * Math.min(1, aspect * 2.7);
        camera.setViewOffset(
          width,
          height,
          -view.x * width,
          -view.y * height,
          width,
          height,
        );
        gl.render(scene, camera);
        if (gl.getContext().isContextLost())
          throw new Error("3D를 표시할 수 없어요.");
        return true;
      },
    };
  } catch (error) {
    dispose();
    throw error;
  }
}
