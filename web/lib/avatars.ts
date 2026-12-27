// The pictures offered when choosing one, ids 85 and up: the same table as Android's
// ProfilePictures.kt. The id is stored on the profile and synced, so it never changes meaning. The
// icons 1-84 (lib/profiles.ts) are no longer offered but still drawn for profiles that have one.
import { avatarGradient } from "./profiles";
import type { Profile } from "./types";

/** Per picture: its background, and the light it gives. */
const PICTURES: Record<number, [base: string, glow: string]> = {
  85: ["#a6561e", "#c26523"], // Detective
  86: ["#143762", "#276bbf"], // Astronaut
  87: ["#14394e", "#2f85b7"], // Sea captain
  88: ["#5b0e18", "#c71f34"], // Vampire
  89: ["#9a441e", "#c05525"], // Outlaw
  90: ["#66a187", "#46c18b"], // Robot
  91: ["#523286", "#6539ac"], // Wizard
  92: ["#b23644", "#b23644"], // Boxer
  93: ["#3e596f", "#3979ac"], // Knight
  94: ["#952c74", "#b1348a"], // Disco singer
  95: ["#4b5e26", "#85ac39"], // Explorer
  96: ["#e5a61f", "#e5a61f"], // Jewel thief
  97: ["#6f1413", "#c42322"], // Samurai
  98: ["#104799", "#1761cf"], // Punk drummer
  99: ["#e69974", "#e08052"], // Film director
  100: ["#113a29", "#34b17d"], // Swamp monster
  101: ["#126772", "#1fb3c6"], // Fox
  102: ["#f0b625", "#e8b22d"], // Cat
  103: ["#432544", "#a839ac"], // Owl
  104: ["#2481bd", "#2584c1"], // Retriever
  105: ["#1b7a50", "#2abc7b"], // Tiger
  106: ["#de4747", "#de4747"], // Panda
  107: ["#122c4a", "#2d6eb9"], // Octopus
  108: ["#ad4c1b", "#c7571f"], // Bear
  109: ["#98246a", "#ba2c81"], // Rabbit
  110: ["#a0cbdd", "#66aecc"], // Penguin
  111: ["#462768", "#7039ac"], // Lion
  112: ["#76a83f", "#76ad3a"], // Raccoon
  113: ["#e13974", "#e13974"], // Frog
  114: ["#4b667b", "#397aac"], // Wolf
  115: ["#9064b5", "#9153c6"], // Koala
  116: ["#f29037", "#ea903f"], // Crocodile
  117: ["#f6cb77", "#ebb347"], // Teddy bear
  118: ["#d19ee2", "#b562d0"], // Dragon
  119: ["#54b0e3", "#50aee2"], // Unicorn
  120: ["#6bd0a6", "#64cea2"], // Dinosaur
  121: ["#0f2748", "#2867be"], // Moon
  122: ["#5f3889", "#7139ac"], // Ghost
  123: ["#91d074", "#86cc66"], // Ladybird
  124: ["#4bc5c3", "#4bc5c3"], // Duckling
  125: ["#b22528", "#be272b"], // Block robot
  126: ["#f27478", "#eb474d"], // Seahorse
  127: ["#f2944a", "#eb8f47"], // Hedgehog
  128: ["#a9d45a", "#a9d45a"], // Alien
  129: ["#ec679a", "#e84a87"], // Elephant
  130: ["#7cb8dd", "#5da7d5"], // Bumblebee
  131: ["#a52027", "#c0252d"], // Popcorn
  132: ["#39b9c3", "#39b9c3"], // Snow fox
};

const range = (from: number, to: number) => Array.from({ length: to - from + 1 }, (_, index) => from + index);

export const PICTURE_GROUPS = [
  { id: "heroes", label: "Film heroes", ids: range(85, 100) },
  { id: "animals", label: "Animals", ids: range(101, 116) },
  { id: "kids", label: "Kids", ids: range(117, 132) }
] as const;

export function pictureBase(avatarId: number): string | null {
  return PICTURES[avatarId]?.[0] ?? null;
}

const PHOTO_GLOW = "#3b6fb5";

/** The hue of a colour, bright enough to show as light on black. */
function lit(hex: string): string {
  const [r, g, b] = [1, 3, 5].map((at) => parseInt(hex.slice(at, at + 2), 16) / 255);
  const max = Math.max(r, g, b), range = max - Math.min(r, g, b);
  if (!max || range / max < 0.12) return PHOTO_GLOW;
  const hue = 60 * (max === r ? ((g - b) / range + 6) % 6 : max === g ? (b - r) / range + 2 : (r - g) / range + 4);
  const saturation = Math.min(0.85, Math.max(0.45, range / max)), value = Math.max(0.7, max);
  const lightness = value * (1 - saturation / 2);
  const chroma = (value - lightness) / Math.min(lightness, 1 - lightness);
  return `hsl(${Math.round(hue)} ${Math.round(chroma * 100)}% ${Math.round(lightness * 100)}%)`;
}

/** The coloured light behind a profile: its picture's, its letter's, or a calm blue for a photo. */
export function glowOf(profile: Pick<Profile, "avatarId" | "avatarColor" | "avatarImageVersion">): string {
  if (profile.avatarImageVersion && profile.avatarImageVersion > 0) return PHOTO_GLOW;
  const id = profile.avatarId ?? 0;
  if (id <= 0) return lit(`#${(profile.avatarColor & 0xffffff).toString(16).padStart(6, "0")}`);
  return PICTURES[id]?.[1] ?? lit(avatarGradient(id)[1]);
}
