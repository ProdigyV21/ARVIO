import { DurableObject } from "cloudflare:workers";
import type { Usage, UsageCounter } from "./aiSubtitles";

type Stored = { month: string; lines: number };

const KEY = "usage";
// Past the month it counts, so an account that stops using AI subtitles leaves nothing behind.
const KEEP_MS = 40 * 24 * 60 * 60 * 1000;

/**
 * One counter per account tag: how many subtitle lines it had translated this
 * month. A Durable Object because KV is eventually consistent, so two devices
 * on one account could each spend the same remainder.
 */
export class AiUsage extends DurableObject implements UsageCounter {
  private async lines(month: string) {
    const stored = await this.ctx.storage.get<Stored>(KEY);
    return stored?.month === month ? stored.lines : 0;
  }

  async read(month: string): Promise<number> {
    return this.lines(month);
  }

  async reserve(month: string, lines: number, limit: number): Promise<Usage> {
    const used = await this.lines(month);
    if (used + lines > limit) return { used, allowed: false };
    if (!used) await this.ctx.storage.setAlarm(Date.now() + KEEP_MS);
    await this.ctx.storage.put<Stored>(KEY, { month, lines: used + lines });
    return { used: used + lines, allowed: true };
  }

  async refund(month: string, lines: number): Promise<number> {
    const used = await this.lines(month);
    if (!used) return 0;
    const left = Math.max(0, used - lines);
    await this.ctx.storage.put<Stored>(KEY, { month, lines: left });
    return left;
  }

  async alarm(): Promise<void> {
    await this.ctx.storage.deleteAll();
  }
}
