// Who this TV is to a server at home: one TV signing in must not sign out another one there.
const newId = () => crypto.randomUUID?.() ?? `${Date.now().toString(16)}${Math.random().toString(16).slice(2)}`;

export function deviceId(): string {
  let id = localStorage.getItem("arvio.tv.device");
  if (!id) { id = newId(); localStorage.setItem("arvio.tv.device", id); }
  return id;
}

/** How this TV presents itself to Jellyfin and Emby. */
export const mediaBrowser = () => `MediaBrowser Client="ARVIO", Device="Samsung TV", DeviceId="arvio-tv-${deviceId()}", Version="1.0.0"`;
