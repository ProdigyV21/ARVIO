// Every Premium price ARVIO Web shows. Amounts are US dollars, as Ko-fi
// charges them; the saving and per-month figures follow from them. The two
// phrases with a literal "$2.99" ("Monthly · $2.99", "Keep Premium -
// $2.99/month") are translated, so they change with MONTHLY in lib/i18n too.
const MONTHLY = 2.99;
const YEARLY = 25;
const LIFETIME = 69;

const dollars = (amount: number) => `$${Number.isInteger(amount) ? amount : amount.toFixed(2)}`;
const saving = (amount: number) => `${Math.round((1 - amount / (12 * MONTHLY)) * 100)}%`;

export const MONTHLY_PRICE = dollars(MONTHLY);
export const YEARLY_PRICE = dollars(YEARLY);
export const YEARLY_PER_MONTH = dollars(YEARLY / 12);
export const YEARLY_SAVING = saving(YEARLY);
export const LIFETIME_PRICE = dollars(LIFETIME);

// Ko-fi Shop item for lifetime Premium, limited to 200 sales there. The auth
// site's kofi-webhook.js recognises the same item code. Empty hides the plan,
// for when it is sold out.
export const LIFETIME_URL = "https://ko-fi.com/s/fae621d1b0";
