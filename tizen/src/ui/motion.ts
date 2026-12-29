// The movement of the rails (Android's HomeRailGlide.kt): a spring that keeps its speed when a
// newer step bends it, and a steady pace while a key is held.
export const HOLD_STEP_MS = 150;

/** Settings > Interface > Smoother Scrolling is off: lists jump. */
export const jumps = { on: false };

export class RailMotion {
  position: number;
  private velocity = 0;
  private target: number;
  private held = false;
  private cruise = 0;
  private stiffness: number;
  private frame = 0;
  private last = 0;
  constructor(start: number, private readonly spring: number, private readonly place: (position: number) => void, private readonly unit = 1) {
    this.position = start;
    this.target = start;
    this.stiffness = spring;
  }
  jump(target: number) {
    cancelAnimationFrame(this.frame);
    this.frame = 0;
    this.velocity = 0;
    this.position = this.target = target;
    this.place(target);
  }
  get moving() { return this.frame !== 0; }
  get goal() { return this.target; }
  to(target: number, held = false) {
    if (jumps.on) { this.jump(target); return; }
    this.target = target;
    const distance = (this.position - target) * this.unit;
    this.held = held;
    this.cruise = Math.abs(distance) * 1000 / (HOLD_STEP_MS + 40);
    this.stiffness = this.spring;
    if (!held && distance !== 0 && this.velocity * distance < 0) {
      this.stiffness = Math.min(60, Math.max(this.spring, Math.abs(this.velocity) / Math.abs(distance)));
      this.velocity = -Math.sign(distance) * Math.min(Math.abs(this.velocity), this.stiffness * Math.abs(distance));
    }
    if (!this.frame) { this.last = 0; this.frame = requestAnimationFrame(this.step); }
  }
  stop() { cancelAnimationFrame(this.frame); this.frame = 0; }
  private readonly step = (now: number) => {
    const dt = this.last ? Math.min(0.05, (now - this.last) / 1000) : 1 / 60;
    this.last = now;
    let distance = (this.position - this.target) * this.unit;
    if (this.held && distance !== 0) {
      const direction = -Math.sign(distance);
      const eased = this.velocity + (direction * this.cruise - this.velocity) * (1 - Math.exp(-dt / 0.04));
      this.velocity = eased * direction > 0 ? direction * Math.min(Math.abs(eased), this.spring * Math.abs(distance)) : eased;
      const next = distance + this.velocity * dt;
      distance = next * distance < 0 ? 0 : next;
    } else {
      const decay = Math.exp(-this.stiffness * dt);
      const pull = this.velocity + this.stiffness * distance;
      distance = (distance + pull * dt) * decay;
      this.velocity = (this.velocity - this.stiffness * pull * dt) * decay;
    }
    if (Math.abs(distance) < 0.5 && Math.abs(this.velocity) < 30) { distance = 0; this.velocity = 0; }
    this.position = this.target + distance / this.unit;
    this.place(this.position);
    this.frame = distance === 0 ? 0 : requestAnimationFrame(this.step);
  };
}
