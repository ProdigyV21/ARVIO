// The TV styles are written in Android units and with modern shorthands; this
// turns them into what Chromium 76 (Tizen 6.0) understands:
//   12dp          -> 24px (the Android TV layout is 960x540 dp, the screen 1920x1080)
//   hgap: 8dp;    -> space between children in a row (flex `gap` needs Chromium 84)
//   vgap: 8dp;    -> the same in a column
//   box: 0 0 0 0; -> top/right/bottom/left (`inset` needs Chromium 87)
export function transformCss(source) {
  const px = (value) => `${Math.round(Number(value) * 2 * 1000) / 1000}px`;
  let css = source.replace(/\/\*[\s\S]*?\*\//g, "").replace(/(-?\d*\.?\d+)dp\b/g, (_, value) => px(value));
  css = css.replace(/([^{}]+)\{([^{}]*)\}/g, (rule, selector, body) => {
    const extra = [];
    let next = body.replace(/(?:^|(?<=[;\s]))(h|v)gap:\s*([^;]+);?/g, (_, axis, value) => {
      const children = selector.trim().split(",").map((part) => `${part.trim()} > * + *`).join(", ");
      extra.push(`${children} { ${axis === "h" ? "margin-left" : "margin-top"}: ${value.trim()}; }`);
      return "";
    });
    next = next.replace(/(?:^|(?<=[;\s]))box:\s*([^;]+);?/g, (_, value) => {
      const [top, right = top, bottom = top, left = right] = value.trim().split(/\s+/);
      return `top: ${top}; right: ${right}; bottom: ${bottom}; left: ${left};`;
    });
    // The gap rule comes first so a child's own margin still wins on equal weight.
    const lead = selector.match(/^\s*/)[0];
    return `${lead}${extra.join(" ")}${extra.length ? "\n" : ""}${selector.trimStart()}{${next}}`;
  });
  return css;
}
