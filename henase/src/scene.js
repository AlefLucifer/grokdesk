import {
  ACESFilmicToneMapping,
  BackSide,
  BufferGeometry,
  Color,
  DirectionalLight,
  DoubleSide,
  Float32BufferAttribute,
  Group,
  InstancedMesh,
  MathUtils,
  Mesh,
  MeshBasicMaterial,
  MeshPhysicalMaterial,
  MeshStandardMaterial,
  Object3D,
  PerspectiveCamera,
  PlaneGeometry,
  PMREMGenerator,
  Scene,
  ShaderMaterial,
  SphereGeometry,
  WebGLRenderer,
} from 'three';

const BPM = 92; // Tempo of public/song.mp3. Change it if you replace the song.
const CANDY = ['#ff2f5e', '#ff7a3c', '#ffcf4d', '#ff8fc4', '#fff0dc', '#58c4f0', '#c81250'];

/** A puffy balloon heart: a sphere whose equator follows a heart curve. */
function heartGeometry(segments, rings, depth) {
  const position = [0, 0, depth];
  const index = [];
  for (let r = 1; r < rings; r += 1) {
    const phi = (r / rings) * Math.PI;
    const spread = Math.sin(phi) ** 0.82;
    for (let s = 0; s < segments; s += 1) {
      const t = (s / segments) * Math.PI * 2;
      const x = 16 * Math.sin(t) ** 3;
      const y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t);
      position.push((x / 16) * spread, ((y + 2.5) / 16) * spread, Math.cos(phi) * depth);
    }
  }
  position.push(0, 0, -depth);
  const last = position.length / 3 - 1;
  const at = (r, s) => 1 + (r - 1) * segments + (s % segments);
  for (let s = 0; s < segments; s += 1) {
    index.push(0, at(1, s + 1), at(1, s), last, at(rings - 1, s), at(rings - 1, s + 1));
    for (let r = 1; r < rings - 1; r += 1) {
      index.push(at(r, s), at(r, s + 1), at(r + 1, s));
      index.push(at(r, s + 1), at(r + 1, s + 1), at(r + 1, s));
    }
  }
  const geometry = new BufferGeometry();
  geometry.setAttribute('position', new Float32BufferAttribute(position, 3));
  geometry.setIndex(index);
  geometry.computeVertexNormals();
  return geometry;
}

/** Striped satin ribbon that loops around the heart. */
function ribbonGeometry(steps = 260) {
  const position = [];
  const uv = [];
  const index = [];
  for (let i = 0; i <= steps; i += 1) {
    const a = (i / steps) * Math.PI * 2;
    const radius = 1.62 + 0.14 * Math.sin(a * 3 + 0.6);
    const lift = 0.2 * Math.sin(a * 2 + 1);
    const twist = 0.5 + 0.75 * Math.sin(a * 2);
    for (const side of [-1, 1]) {
      const w = 0.17 * side;
      const r = radius + w * Math.sin(twist);
      position.push(Math.cos(a) * r, lift + w * Math.cos(twist), Math.sin(a) * r);
      uv.push(i / steps, (side + 1) / 2);
    }
    if (i < steps) {
      const k = i * 2;
      index.push(k, k + 1, k + 2, k + 1, k + 3, k + 2);
    }
  }
  const geometry = new BufferGeometry();
  geometry.setAttribute('position', new Float32BufferAttribute(position, 3));
  geometry.setAttribute('uv', new Float32BufferAttribute(uv, 2));
  geometry.setIndex(index);
  geometry.computeVertexNormals();
  return geometry;
}

/** Soft studio lights, baked once into reflections. */
function studioEnvironment(renderer) {
  const studio = new Scene();
  studio.add(
    new Mesh(new SphereGeometry(20, 24, 16), new MeshBasicMaterial({ color: '#b3355c', side: BackSide })),
  );
  const panel = (color, power, x, y, z, w, h) => {
    const mesh = new Mesh(
      new PlaneGeometry(w, h),
      new MeshBasicMaterial({ color: new Color(color).multiplyScalar(power), side: DoubleSide }),
    );
    mesh.position.set(x, y, z);
    mesh.lookAt(0, 0, 0);
    studio.add(mesh);
  };
  panel('#fff3e0', 9, -6, 8, 7, 6, 4);
  panel('#ffb45e', 6, 9, 2, 5, 2, 9);
  panel('#ff7ec0', 5, -10, -1, 2, 3, 9);
  panel('#7fd0ff', 5, 3, -8, 5, 9, 1.5);
  const pmrem = new PMREMGenerator(renderer);
  const texture = pmrem.fromScene(studio, 0.03).texture;
  pmrem.dispose();
  studio.traverse((o) => {
    o.geometry?.dispose();
    o.material?.dispose();
  });
  return texture;
}

const backdropMaterial = () =>
  new ShaderMaterial({
    depthTest: false,
    depthWrite: false,
    uniforms: { time: { value: 0 }, glow: { value: 0 }, aspect: { value: 1 }, heartY: { value: 0.6 } },
    vertexShader: 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 1.0, 1.0); }',
    fragmentShader: `
      varying vec2 vUv;
      uniform float time, glow, aspect, heartY;
      float blob(vec2 p, vec2 c, float r) { return exp(-dot(p - c, p - c) / (r * r)); }
      void main() {
        vec2 p = vec2((vUv.x - 0.5) * aspect, vUv.y);
        float s = max(aspect, 0.75);
        vec3 c = mix(vec3(0.43, 0.03, 0.18), vec3(0.93, 0.17, 0.40), smoothstep(0.14, 0.70, vUv.y));
        c = mix(c, vec3(1.0, 0.50, 0.33), smoothstep(0.60, 1.05, vUv.y));
        c = mix(c, vec3(1.0, 0.76, 0.38), 0.8 * blob(p, vec2(0.36 * s * sin(time * 0.21), 0.98), 0.34));
        c = mix(c, vec3(1.0, 0.50, 0.76), 0.75 * blob(p, vec2(-0.42 * s + 0.1 * sin(time * 0.17), 0.66), 0.30));
        c = mix(c, vec3(0.70, 0.52, 0.95), 0.5 * blob(p, vec2(0.46 * s, 0.56 + 0.07 * cos(time * 0.23)), 0.26));
        c = mix(c, vec3(1.0, 0.84, 0.66), (0.42 + 0.3 * glow) * blob(p, vec2(0.0, heartY), 0.27));
        float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
        gl_FragColor = vec4(c + (grain - 0.5) / 160.0, 1.0);
      }`,
  });

export function createScene(canvas, song) {
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const small = Math.min(innerWidth, innerHeight) < 600;
  const renderer = new WebGLRenderer({ canvas, antialias: true, powerPreference: 'high-performance' });
  renderer.toneMapping = ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.12;

  const scene = new Scene();
  scene.environment = studioEnvironment(renderer);
  const camera = new PerspectiveCamera(32, 1, 0.1, 60);
  camera.position.z = 9;

  const backdrop = new Mesh(new PlaneGeometry(2, 2), backdropMaterial());
  backdrop.frustumCulled = false;
  backdrop.renderOrder = -1;
  scene.add(backdrop);

  const sun = new DirectionalLight('#fff0d8', 1.6);
  sun.position.set(-3, 5, 6);
  scene.add(sun);

  /* Main heart and ribbon */
  const hero = new Group();
  const warm = new Color('#e0062f');
  const sad = new Color('#8c3f9e');
  const heartMaterial = new MeshPhysicalMaterial({
    color: warm.clone(),
    roughness: 0.16,
    metalness: 0.12,
    clearcoat: 1,
    clearcoatRoughness: 0.04,
    iridescence: 0.45,
    iridescenceIOR: 1.5,
    envMapIntensity: 1.05,
  });
  const heart = new Mesh(heartGeometry(small ? 128 : 192, small ? 48 : 64, 0.62), heartMaterial);
  const ribbonMaterial = new MeshStandardMaterial({ roughness: 0.32, metalness: 0.1, side: DoubleSide });
  ribbonMaterial.defines = { USE_UV: '' };
  const ribbonTime = { value: 0 };
  ribbonMaterial.onBeforeCompile = (shader) => {
    shader.uniforms.flow = ribbonTime;
    shader.fragmentShader = shader.fragmentShader
      .replace('#include <common>', '#include <common>\nuniform float flow;')
      .replace(
        '#include <color_fragment>',
        `float band = fract(vUv.x * 5.0 + vUv.y * 0.55 - flow) * 5.0;
         vec3 stripe = band < 1.0 ? vec3(1.0, 0.18, 0.05) : band < 2.0 ? vec3(1.0, 0.62, 0.07)
           : band < 3.0 ? vec3(1.0, 0.86, 0.68) : band < 4.0 ? vec3(0.10, 0.55, 0.90) : vec3(1.0, 0.25, 0.52);
         diffuseColor.rgb = stripe;`,
      );
  };
  const ribbon = new Mesh(ribbonGeometry(), ribbonMaterial);
  ribbon.rotation.set(0.42, 0, -0.3);
  hero.add(heart, ribbon);
  scene.add(hero);

  /* Drifting hearts */
  const count = small ? 70 : 130;
  const swarm = new InstancedMesh(
    heartGeometry(28, 12, 0.6),
    new MeshPhysicalMaterial({ roughness: 0.22, clearcoat: 1, clearcoatRoughness: 0.08 }),
    count,
  );
  swarm.frustumCulled = false;
  const hearts = Array.from({ length: count }, (_, i) => {
    swarm.setColorAt(i, new Color(CANDY[i % CANDY.length]));
    return {
      x: MathUtils.randFloatSpread(1.25),
      y: MathUtils.randFloatSpread(1),
      z: MathUtils.randFloat(-9, 0.6),
      size: MathUtils.randFloat(0.05, 0.17),
      speed: MathUtils.randFloat(0.018, 0.05),
      phase: Math.random() * Math.PI * 2,
      vx: 0, vy: 0, vz: 0, // burst velocity
      bx: 0, by: 0, bz: 0, // burst offset
    };
  });
  scene.add(swarm);

  /* State */
  const target = { y: 0, scale: 1, sadness: 0 };
  const now = { y: 0, scale: 0.01, sadness: 0, pulse: 0, shake: 0, spin: 0 };
  const pointer = { x: 0, y: 0 };
  let step = 'ask';
  let quiet = [0, 0]; // Band of the screen where text sits; hearts shrink away there.
  let viewH = 1;
  let viewW = 1;

  function layout() {
    viewH = 2 * Math.tan(MathUtils.degToRad(camera.fov / 2)) * camera.position.z;
    viewW = viewH * camera.aspect;
    // Fraction of the screen height for the heart's centre, and its half height.
    const [centre, half, low, high] = {
      gate: [0.6, 0.19, 0.04, 0.3],
      ask: [0.7, 0.155, 0.1, 0.44],
      letter: [0.87, 0.085, 0.5, 0.72],
      sent: [0.64, 0.2, 0.08, 0.36],
    }[step];
    quiet = [low, high];
    target.y = (centre - 0.5) * viewH;
    target.scale = Math.min(half * viewH, viewW * 0.235);
  }

  function resize() {
    const { clientWidth: w, clientHeight: h } = canvas;
    if (!w || !h) return;
    renderer.setPixelRatio(Math.min(devicePixelRatio, small ? 1.75 : 2));
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
    backdrop.material.uniforms.aspect.value = camera.aspect;
    layout();
  }
  new ResizeObserver(resize).observe(canvas);
  resize();

  addEventListener('pointermove', (e) => {
    pointer.x = (e.clientX / innerWidth) * 2 - 1;
    pointer.y = (e.clientY / innerHeight) * 2 - 1;
  }, { passive: true });

  const dummy = new Object3D();
  let time = 0;
  let before = performance.now();

  function frame(stamp) {
    const dt = Math.min(Math.max((stamp - before) / 1000, 0), 0.05);
    before = stamp;
    time += dt * (calm ? 0.25 : 1);

    // The heart beats with the song; without sound it keeps the same tempo.
    const clock = song.paused ? stamp / 1000 : song.currentTime;
    const beat = (clock * BPM) / 60;
    const thump = calm ? 0 : Math.exp(-(beat % 1) * 5) * (Math.floor(beat) % 2 ? 0.55 : 1);

    now.y = MathUtils.damp(now.y, target.y, 4, dt);
    now.scale = MathUtils.damp(now.scale, target.scale, 4, dt);
    now.sadness = MathUtils.damp(now.sadness, target.sadness, 5, dt);
    now.pulse = MathUtils.damp(now.pulse, 0, 2.4, dt);
    now.shake = MathUtils.damp(now.shake, 0, 3.2, dt);
    now.spin = MathUtils.damp(now.spin, 0, 1.7, dt);

    hero.position.y = now.y + Math.sin(time * 1.1) * 0.05;
    hero.scale.setScalar(now.scale * (1 + 0.055 * thump + 0.22 * now.pulse) * (1 - 0.16 * now.sadness));
    heart.rotation.y = Math.sin(time * 0.7) * 0.42 + pointer.x * 0.25 + now.spin * Math.PI * 4;
    heart.rotation.x = pointer.y * 0.16 + 0.16 * now.sadness;
    heart.rotation.z = Math.sin(time * 26) * 0.17 * now.shake + 0.3 * now.sadness;
    heartMaterial.color.lerpColors(warm, sad, now.sadness);
    ribbon.rotation.y = time * 0.35;
    ribbonTime.value = time * 0.16;

    const { uniforms } = backdrop.material;
    uniforms.time.value = time;
    uniforms.glow.value = thump * 0.5 + now.pulse;
    uniforms.heartY.value = now.y / viewH + 0.5;

    for (let i = 0; i < count; i += 1) {
      const h = hearts[i];
      h.y += h.speed * dt * (calm ? 0.25 : 1);
      if (h.y > 0.62) h.y = -0.62;
      const drag = Math.exp(-1.5 * dt);
      const home = Math.exp(-0.55 * dt);
      for (const axis of ['x', 'y', 'z']) {
        h[`v${axis}`] *= drag;
        h[`b${axis}`] = (h[`b${axis}`] + h[`v${axis}`] * dt) * home;
      }
      const deep = (camera.position.z - h.z) / camera.position.z;
      const spread = Math.max(viewW, viewH * 0.55);
      dummy.position.set(
        h.x * spread * deep + Math.sin(time * 0.5 + h.phase) * 0.12 + h.bx,
        h.y * viewH * deep + h.by,
        h.z + h.bz,
      );
      dummy.rotation.set(Math.sin(time * 0.6 + h.phase) * 0.35, time * 0.55 + h.phase, Math.sin(h.phase) * 0.45);
      const near = camera.position.z / Math.max(camera.position.z - dummy.position.z, 0.5);
      const sy = (dummy.position.y * near) / viewH + 0.5;
      const sx = Math.abs(dummy.position.x * near) / Math.min(viewW * 0.5, viewH * 0.4);
      const outside = Math.max((quiet[0] - sy) / 0.05, (sy - quiet[1]) / 0.05, (sx - 1) / 0.15);
      h.show = MathUtils.damp(h.show ?? 1, MathUtils.clamp(outside, 0, 1), 7, dt);
      dummy.scale.setScalar(Math.max(h.size * (1 + 0.16 * thump) * h.show, 0.0001));
      dummy.updateMatrix();
      swarm.setMatrixAt(i, dummy.matrix);
    }
    swarm.instanceMatrix.needsUpdate = true;
    renderer.render(scene, camera);
  }
  renderer.setAnimationLoop(frame);

  return {
    setStep(next) {
      step = next;
      layout();
    },
    refuse(times) {
      // The heart droops with each "no", then cheers up once "no" is gone.
      target.sadness = [0, 0.5, 1, 0][times];
      now.shake = calm ? 0 : 1;
    },
    celebrate() {
      target.sadness = 0;
      if (calm) return;
      now.pulse = 1;
      now.spin = 1;
      for (const h of hearts) {
        // Restart from the big heart and explode outwards.
        const deep = (camera.position.z - h.z) / camera.position.z;
        const spread = Math.max(viewW, viewH * 0.55);
        h.bx = -h.x * spread * deep;
        h.by = now.y - h.y * viewH * deep;
        h.bz = -h.z * 0.8;
        const a = Math.random() * Math.PI * 2;
        const force = MathUtils.randFloat(2, 9);
        h.vx = Math.cos(a) * force;
        h.vy = Math.sin(a) * force;
        h.vz = MathUtils.randFloat(-3, 4);
      }
    },
  };
}
