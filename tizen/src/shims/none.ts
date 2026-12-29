// Stands in for browser-only parts (repackaging, Telegram, casting): nothing here may run on the TV.
const missing = () => { throw new Error("Not available on Samsung TVs"); };
export default missing;
export const probeAndPrepareRemux = missing;
export const runDolbyVisionProbe = missing;
export const remuxWorthTrying = () => false;
export const installGamepadNav = () => undefined;
export const registerAppServiceWorker = () => undefined;
