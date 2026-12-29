import { ACCENTS as WEB, ACCENT_NAMES } from "@/lib/accents";

/** The accent colours of Android TV; the web app has its own tint for five of them. */
export const ACCENTS: Record<string, string> = { ...WEB, arctic: "#ffffff", red: "#e74c3c", orange: "#f39c12", blue: "#4488ff", purple: "#bb44cc" };
export { ACCENT_NAMES };
