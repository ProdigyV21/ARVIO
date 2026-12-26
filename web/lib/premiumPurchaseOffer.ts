import type { EntitlementState } from "./entitlement";
import { currentEntitlement, hasLifetime } from "./entitlementPolicy";
import { LIFETIME_PRICE, MONTHLY_PRICE, YEARLY_PER_MONTH, YEARLY_PRICE, YEARLY_SAVING } from "./premiumPrices";
import type { PremiumPurchasePlan } from "./premiumPurchaseIntent";

/** English source text; callers translate it. {value0} is the price per month. */
export const PLAN_NAMES: Record<PremiumPurchasePlan, string> = { yearly: "12-month pass", monthly: "Monthly membership", lifetime: "Lifetime Premium" };
export const PLAN_TERMS: Record<PremiumPurchasePlan, string> = {
  yearly: "One payment, no automatic renewal. About {value0} a month.",
  monthly: "Monthly membership. Cancel anytime through Ko-fi.",
  lifetime: "One payment, for as long as ARVIO Web exists. First 200 members only."
};

/** A selection is only a checkout preference. It can never grant access. */
export function premiumPurchaseOffer(plan: PremiumPurchasePlan, state: EntitlementState | null, now = Date.now()) {
  const current = currentEntitlement(state, now);
  // A monthly or 12-month member can still buy lifetime.
  if (plan === "lifetime") return { active: hasLifetime(current), plan, total: LIFETIME_PRICE, period: "once", saving: null, monthlyEquivalent: null } as const;
  const active = Boolean(current?.entitled);
  if (plan === "monthly") return { active, plan, total: MONTHLY_PRICE, period: "/ month", saving: null, monthlyEquivalent: null } as const;
  return { active, plan, total: YEARLY_PRICE, period: "/ 12 months", saving: YEARLY_SAVING, monthlyEquivalent: YEARLY_PER_MONTH } as const;
}
