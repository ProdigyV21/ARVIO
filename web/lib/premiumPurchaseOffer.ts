import type { EntitlementState } from "./entitlement";
import { currentEntitlement, hasLifetime } from "./entitlementPolicy";
import {
  LIFETIME_PRICE, MONTHLY_PRICE, REGIONAL_YEARLY_PER_MONTH, REGIONAL_YEARLY_PRICE, REGIONAL_YEARLY_SAVING,
  STANDARD_YEARLY_PER_MONTH, STANDARD_YEARLY_PRICE, STANDARD_YEARLY_SAVING
} from "./premiumPrices";
import type { PremiumPurchasePlan } from "./premiumPurchaseIntent";

/** A selection is only a checkout preference. It can never grant access. */
export function premiumPurchaseOffer(plan: PremiumPurchasePlan, regional: boolean, state: EntitlementState | null, now = Date.now()) {
  const current = currentEntitlement(state, now);
  // A monthly or 12-month member can still buy lifetime.
  if (plan === "lifetime") return { active: hasLifetime(current), plan, total: LIFETIME_PRICE, period: "once", saving: null, monthlyEquivalent: null } as const;
  const active = Boolean(current?.entitled);
  if (plan === "monthly") return { active, plan, total: MONTHLY_PRICE, period: "/ month", saving: null, monthlyEquivalent: null } as const;
  return {
    active, plan, total: regional ? REGIONAL_YEARLY_PRICE : STANDARD_YEARLY_PRICE, period: "/ 12 months",
    saving: regional ? REGIONAL_YEARLY_SAVING : STANDARD_YEARLY_SAVING,
    monthlyEquivalent: regional ? REGIONAL_YEARLY_PER_MONTH : STANDARD_YEARLY_PER_MONTH
  } as const;
}
