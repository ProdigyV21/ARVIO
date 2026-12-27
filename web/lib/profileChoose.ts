// The step from "Who's watching?" to Home: the picture grows into a circle in its own light, a ring
// closes around it and turns until Home has something to show, then the picture flies to its place in
// the menu. Same timings as Android's ProfileChooseAnimation.kt. It is plain DOM on top of the page,
// because it starts on one screen and ends on the other.

const part = (time: number, start: number, length: number) => Math.min(1, Math.max(0, (time - start) / length));
const mix = (from: number, to: number, p: number) => from + (to - from) * p;
const easeOut = (p: number) => 1 - (1 - p) ** 3;
const easeInOut = (p: number) => p < 0.5 ? 4 * p ** 3 : 1 - (-2 * p + 2) ** 3 / 2;
const spring = (p: number) => p <= 0 ? 0 : p >= 1 ? 1 : 1 - Math.exp(-6 * p) * Math.cos(9 * p);

const ARRIVE_MS = 640, KIDS_ARRIVE_MS = 900, LEAVE_MS = 540, CALM_MS = 160;
/** A slow start of Home is no reason to keep someone out of it. */
const HOME_WAIT_MS = 2_500;
const CONFETTI = ["#ffd54a", "#ff6f91", "#5cc8ff", "#8be36b", "#c47bea"];

export interface ChooseFrame {
  x: number; y: number; size: number; corner: number;
  picture: number; tilt: number; dark: number; light: number; lightScale: number; ring: number;
}
interface Spot { x: number; y: number; size: number }
export interface ChooseStage {
  from: Spot & { corner: number };
  middle: Spot;
  kids: boolean;
  target: Spot | null;
}

/** Everything on screen at [time] ms after choosing and [leave] ms after Home was ready. */
export function chooseFrame(stage: ChooseStage, time: number, leave: number): ChooseFrame {
  const { from, middle, kids, target } = stage;
  const dip = time < 80 ? 1 - 0.05 * (time / 80) : mix(0.95, 1, easeOut(part(time, 80, 140)));
  const p = kids ? part(time, 60, 520) : easeInOut(part(time, 60, 360));
  const travel = kids ? easeOut(p) : p;
  let x = mix(from.x, middle.x, travel);
  let y = mix(from.y, middle.y, travel) - (kids ? Math.sin(Math.PI * p) * 52 : 0);
  let size = mix(from.size * dip, middle.size, kids ? spring(p) : p);
  let corner = Math.min(size / 2, mix(from.corner, size / 2, travel));
  const fly = target ? easeInOut(part(leave, 0, 460)) : 0;
  if (target) {
    x = mix(x, target.x, fly);
    y = mix(y, target.y, fly);
    size = mix(size, target.size, fly);
    corner = mix(corner, size / 2, fly);
  } else {
    size *= 1 + 0.12 * easeOut(part(leave, 0, 300));
    corner = Math.min(corner * 1.12, size / 2);
  }
  return {
    x, y, size, corner,
    picture: target ? 1 : 1 - easeOut(part(leave, 0, 300)),
    tilt: kids ? Math.sin(time / 70) * 7 * Math.max(0, 1 - time / 800) : 0,
    dark: easeOut(part(time, 60, 260)) * (1 - easeOut(part(leave, 40, 480))),
    light: mix(0.62, 0.95, travel) * (1 - easeOut(part(leave, 160, 360))),
    lightScale: mix(1, 1.35, travel) * mix(1, 0.35, fly),
    ring: kids ? 0 : easeInOut(part(time, 180, 460)) * (1 - part(leave, 80, 240))
  };
}

const frame = () => new Promise<number>((resolve) => requestAnimationFrame(resolve));

/** Calls [draw] every frame with the time that passed, up to and including [length]. */
async function play(length: number, stopped: () => boolean, draw: (time: number) => void) {
  const start = performance.now();
  for (let time = 0; !stopped(); time = performance.now() - start) {
    draw(Math.min(time, length));
    if (time >= length) return;
    await frame();
  }
}

function element(className: string, parent: HTMLElement) {
  const node = document.createElement("div");
  node.className = className;
  parent.append(node);
  return node;
}

export interface ProfileChoose {
  /** The picture has arrived in the middle: time to open Home underneath. */
  arrived: Promise<void>;
  /** Waits for Home and lets go. */
  leave(): Promise<void>;
  cancel(): void;
}

export function startProfileChoose(tile: HTMLElement, glow: string, isKids: boolean): ProfileChoose {
  const calm = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  const kids = isKids && !calm;
  const root = element("profile-choose", document.body);
  root.setAttribute("aria-hidden", "true");
  const dark = element("profile-choose-dark", root);
  const light = element("profile-choose-light", root);
  light.style.setProperty("--glow", glow);
  const picture = element("profile-choose-picture", root);
  const visual = tile.querySelector(".avatar-visual")?.cloneNode(true);
  if (visual) picture.append(visual);
  const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  svg.setAttribute("class", "profile-choose-ring");
  svg.setAttribute("viewBox", "0 0 100 100");
  svg.innerHTML = '<circle cx="50" cy="50" r="48" pathLength="100" />';
  const circle = svg.firstElementChild as SVGCircleElement;
  if (!calm) root.append(svg);

  const box = tile.getBoundingClientRect();
  const width = window.innerWidth, height = window.innerHeight;
  const big = Math.min(300, Math.min(width, height) * 0.52);
  const stage: ChooseStage = {
    from: { x: box.x + box.width / 2, y: box.y + box.height / 2, size: box.width, corner: parseFloat(getComputedStyle(tile).borderTopLeftRadius) || 0 },
    middle: { x: width / 2, y: height * 0.489, size: big },
    kids, target: null
  };
  picture.style.width = picture.style.height = `${big}px`;
  const lightSize = Math.max(width, height) * 1.1;
  light.style.width = light.style.height = `${lightSize}px`;
  const ringSize = big + 28;
  svg.style.width = svg.style.height = `${ringSize}px`;

  const confetti = kids ? Array.from({ length: 26 }, (_, index) => {
    const dot = element("profile-choose-dot", root);
    dot.style.background = CONFETTI[index % CONFETTI.length];
    return dot;
  }) : [];

  const draw = (time: number, leave: number) => {
    const f = chooseFrame(stage, time, leave);
    dark.style.opacity = String(f.dark);
    light.style.opacity = String(f.light);
    light.style.transform = `translate(${f.x - lightSize / 2}px, ${f.y - lightSize / 2}px) scale(${f.lightScale})`;
    const scale = f.size / big;
    picture.style.opacity = String(f.picture);
    picture.style.transform = `translate(${f.x - big / 2}px, ${f.y - big / 2}px) scale(${scale}) rotate(${f.tilt}deg)`;
    picture.style.borderRadius = `${f.corner / scale}px`;
    svg.style.transform = `translate(${f.x - ringSize / 2}px, ${f.y - ringSize / 2}px) scale(${scale})`;
    if (leave > 0) svg.style.opacity = String(kids && !svg.classList.contains("is-waiting") ? 0 : 1 - part(leave, 80, 240));
    else {
      // Its round end would show as a dot before the ring starts.
      svg.style.opacity = f.ring > 0 ? "1" : "0";
      circle.style.strokeDashoffset = String(100 * (1 - f.ring));
    }
    const b = part(time, 330, 570), unit = Math.min(width, height) / 720;
    confetti.forEach((dot, index) => {
      const angle = index / confetti.length * 2 * Math.PI + (index % 3) * 0.3;
      const distance = (190 + (index * 53) % 210) * easeOut(b) * unit;
      dot.style.opacity = b <= 0 || b >= 1 ? "0" : String(1 - part(b, 0.65, 0.35));
      dot.style.transform = `translate(${stage.middle.x + Math.cos(angle) * distance * 1.35}px, ${stage.middle.y + Math.sin(angle) * distance + 160 * b * b * unit}px) scale(${unit * (0.8 + (index % 4) * 0.25)})`;
    });
  };

  let stopped = false;
  const remove = () => { stopped = true; root.remove(); };
  const arriveMs = calm ? CALM_MS : kids ? KIDS_ARRIVE_MS : ARRIVE_MS;
  const fade = (opacity: number) => { dark.style.opacity = String(opacity); };
  if (calm) { picture.remove(); light.remove(); }

  return {
    arrived: play(arriveMs, () => stopped, (time) => calm ? fade(time / arriveMs) : draw(time, 0)),
    async leave() {
      if (stopped) return;
      const spin = window.setTimeout(() => {
        svg.classList.add("is-waiting");
        svg.style.opacity = "1";
        circle.style.strokeDashoffset = "24";
      }, 250);
      const deadline = performance.now() + HOME_WAIT_MS;
      while (!stopped && performance.now() < deadline && !document.querySelector("[data-home-ready]")) await frame();
      window.clearTimeout(spin);
      // One more frame, so Home is painted before it shows.
      await frame();
      const place = Array.from(document.querySelectorAll<HTMLElement>("[data-profile-place]"))
        .map((node) => ({ node, rect: node.getBoundingClientRect() })).find(({ rect }) => rect.width > 0 && rect.height > 0);
      if (place && !calm) {
        stage.target = { x: place.rect.x + place.rect.width / 2, y: place.rect.y + place.rect.height / 2, size: place.rect.width };
        // The flying one takes its place until it has landed.
        place.node.style.visibility = "hidden";
      }
      try {
        const length = calm ? CALM_MS : LEAVE_MS;
        await play(length, () => stopped, (time) => calm ? fade(1 - time / length) : draw(arriveMs, Math.max(time, 0.01)));
      } finally {
        if (place) place.node.style.visibility = "";
        remove();
      }
    },
    cancel: remove
  };
}
