import * as T from "three";
import { GLTFLoader } from "three/addons/loaders/GLTFLoader.js";
import type { Line } from "./presenterScript";
import { presenterMotion } from "./presenterMotion";
const vec = (x: number, y: number, z: number) => new T.Vector3(x, y, z);
const rot = () => new T.Quaternion();

function frame(axis: T.Vector3, palm: T.Vector3) {
  const x = axis.clone().normalize();
  const z = x.clone().cross(palm).normalize();
  return rot().setFromRotationMatrix(
    new T.Matrix4().makeBasis(x, z.clone().cross(x), z),
  );
}

function arm(root: T.Object3D, s: number) {
  const prefix = s > 0 ? "Left" : "Right";
  function bone(key: string) {
    const b = root.getObjectByName(prefix + key);
    if (!b) throw Error("손 관절이 없는 진행자입니다.");
    return b;
  }
  const upper = bone("Arm"),
    lower = bone("ForeArm"),
    hand = bone("Hand");
  const pos = (b: T.Object3D) => b.getWorldPosition(new T.Vector3());
  const base = upper.getWorldQuaternion(rot()),
    elbow = lower.getWorldQuaternion(rot()),
    wrist = hand.getWorldQuaternion(rot());
  const up = pos(lower).sub(pos(upper)).normalize(),
    fore = pos(hand).sub(pos(lower)).normalize();
  const bind = frame(
    pos(bone("HandMiddle1")).sub(pos(hand)),
    vec(-s * 0.76, -0.65, 0),
  ).invert();
  const fingers = ["Index", "Middle", "Ring", "Pinky"].flatMap((finger, i) =>
    [1, 2, 3].map((j) => {
      const part = bone("Hand" + finger + j);
      const axis = vec(0, 0, -s).applyQuaternion(
        part.getWorldQuaternion(rot()).invert(),
      );
      return {
        index: i === 0,
        part,
        axis,
        q: part.quaternion.clone(),
        amount: (0.36 + i * 0.075) * (j === 2 ? 1.25 : 0.8),
      };
    }),
  );
  // 팔꿈치와 손목은 부모 회전을 뺀 좌표로 바꿔야 손바닥이 소파 쪽을 유지한다.
  return (
    u: T.Vector3,
    l: T.Vector3,
    h: T.Vector3,
    p: T.Vector3,
    curl: number,
    point = 0,
  ) => {
    const a = rot().setFromUnitVectors(up, u.normalize()).multiply(base);
    const b = rot().setFromUnitVectors(fore, l.normalize()).multiply(elbow);
    upper.quaternion
      .copy(upper.parent!.getWorldQuaternion(rot()).invert())
      .multiply(a);
    lower.quaternion.copy(a.invert()).multiply(b);
    hand.quaternion
      .copy(b.invert())
      .multiply(frame(h, p))
      .multiply(bind)
      .multiply(wrist);
    for (const f of fingers)
      f.part.quaternion
        .copy(f.q)
        .multiply(
          rot().setFromAxisAngle(
            f.axis,
            f.amount * (curl + point * (f.index ? -0.06 : 1.35)),
          ),
        );
  };
}

export async function createHostRig(bytes: ArrayBuffer, signal: AbortSignal) {
  const manager = new T.LoadingManager();
  manager.setURLModifier((url) => {
    if (!url.startsWith("blob:")) throw Error("내장 리소스가 필요합니다.");
    return url;
  });
  const { scene: root } = await new GLTFLoader(manager).parseAsync(bytes, "");
  let gl: T.WebGLRenderer | undefined;
  function dispose() {
    signal.removeEventListener("abort", dispose);
    const textures = new Set<T.Texture>();
    root.traverse((o) => {
      if (!(o instanceof T.Mesh)) return;
      o.geometry.dispose();
      if (o instanceof T.SkinnedMesh) o.skeleton.dispose();
      for (const mat of [o.material].flat()) {
        for (const v of Object.values(mat))
          if (v instanceof T.Texture) textures.add(v);
        mat.dispose();
      }
    });
    for (const v of textures) {
      v.dispose();
      if (typeof ImageBitmap !== "undefined" && v.image instanceof ImageBitmap)
        v.image.close();
    }
    gl?.dispose();
  }
  try {
    signal.throwIfAborted();
    root.updateMatrixWorld(true);
    const head = root.getObjectByName("Head"),
      face = root.getObjectByName("SalguExpressions");
    if (
      !head ||
      !(face instanceof T.Mesh) ||
      !face.morphTargetInfluences ||
      !face.morphTargetDictionary
    )
      throw Error("표정이 없는 진행자입니다.");
    const weights = face.morphTargetInfluences;
    const slots = [
      "eyeBlinkLeft",
      "eyeBlinkRight",
      "aa",
      "ih",
      "ou",
      "ee",
      "oh",
    ].map((k) => face.morphTargetDictionary![k]);
    if (slots.some((i) => i === undefined))
      throw Error("표정을 찾지 못했어요.");
    const initial = head.rotation.clone(),
      left = arm(root, 1),
      right = arm(root, -1);
    const scene = new T.Scene();
    scene.add(root, new T.HemisphereLight(0xfffaff, 0xd9ddef, 1.55));
    for (const [c, i, x, y, z] of [
      [0xfff7ed, 1.68, -2, 4, 4],
      [0xddeaff, 1.25, 2, 3, -4],
      [0xfff6f1, 0.65, 0, -4, 0],
    ]) {
      const light = new T.DirectionalLight(c, i);
      light.position.set(x, y, z);
      scene.add(light);
    }
    const camera = new T.OrthographicCamera(
      -220 / 640,
      315 / 640,
      1.74,
      1.74 - 642 / 640,
      0.01,
      10,
    );
    camera.position.z = 2.2;
    const renderer = (gl = new T.WebGLRenderer({
      alpha: true,
      antialias: true,
    }));
    renderer.setSize(535, 642);
    signal.addEventListener("abort", dispose, { once: true });
    function draw(
      ctx: CanvasRenderingContext2D,
      line: Line,
      t: number,
      progress: number,
      level: number,
    ) {
      if (renderer.getContext().isContextLost())
        throw Error("진행자 렌더링이 중단되었어요.");
      const { wave, show, beat, blink, vowel, open, detail, wide, bow } =
        presenterMotion(line, t, progress, level);
      weights[slots[0]] = weights[slots[1]] = blink;
      for (let k = 0; k < 5; k++)
        weights[slots[k + 2]] = vowel === k ? open : 0;
      const sway = Math.sin(t * 3.3),
        side = line.direction === "측면",
        back = line.direction === "후면";
      const lift = show * (0.76 + 0.13 * sway + 0.11 * open);
      head!.rotation.set(
        initial.x + 0.045 * Math.sin(t * 3.1) + 0.048 * beat + 0.23 * bow,
        initial.y + 0.24 * lift + 0.043 * Math.sin(t * 1.8),
        initial.z + 0.043 * Math.sin(t * 1.9) - 0.046 * wave,
      );
      const reach = wave + show;
      left(
        vec(0.17 + 0.22 * reach, -1, 0.24 + 0.21 * reach),
        vec(-0.44, 0.05, 1)
          .lerp(
            vec(
              0.73,
              0.28 +
                lift * 0.46 +
                (side ? 0.36 : back ? -0.17 : 0) +
                0.24 * detail,
              0.72,
            ),
            show,
          )
          .lerp(vec(0.19, 0.97, 0.53), wave),
        vec(-0.83, -0.23, 0.48)
          .lerp(
            vec(1, 0.09 + 0.24 * lift + (side ? 0.22 : 0) - 0.39 * detail, 0.1),
            show,
          )
          .lerp(vec(0.31 * Math.sin(t * 10), 1, 0.16), wave),
        vec(-0.3, 0.35, -1)
          .lerp(vec(0.03, 1, 0.92), show)
          .lerp(vec(0.1, 0, 1), wave),
        0.64 - 0.58 * reach,
        detail * show,
      );
      right(
        vec(-0.21, -1, 0.2),
        vec(0.48, 0.09 + 0.54 * beat + 0.12 * sway, 1).lerp(
          vec(-0.35, 0.52, 1),
          wide,
        ),
        vec(0.96, 0.13 + 0.48 * beat + 0.09 * sway, 0.19).lerp(
          vec(0.18, 1, 0.15),
          wide,
        ),
        vec(0.24, 0.65, -0.88).lerp(vec(0.98, 0.1, -0.12), wide),
        0.66 - 0.45 * beat - 0.57 * wide,
      );
      renderer.render(scene, camera);
      ctx.drawImage(renderer.domElement, 0, 78);
    }
    return { draw, dispose };
  } catch (e) {
    dispose();
    throw e;
  }
}
export type HostRig = Awaited<ReturnType<typeof createHostRig>>;
