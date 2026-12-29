// A stand-in for Samsung's AVPlay that is as strict about states as the real one: a call in the
// wrong state throws, so a mistake shows here instead of on a TV. Pass it as `before` to open().
export const avplay = `(() => {
  let state = "NONE", at = 0, length = 5400000, listener = {}, seeking = false, clock = 0, last = 0;
  const calls = window.avplayCalls = [];
  const need = (name, ...states) => { calls.push(name + ":" + state); if (seeking && name !== "getState" && name !== "getCurrentTime") bad(name, "while seeking"); if (!states.includes(state)) bad(name, state); };
  const bad = (name, why) => { console.error("AVPlay " + name + " in " + why); const error = new Error("InvalidStateError"); error.name = "InvalidStateError"; throw error; };
  const run = () => { clearInterval(clock); last = performance.now(); clock = setInterval(() => { const now = performance.now(); at += now - last; last = now; if (at >= length) { at = length; clearInterval(clock); listener.onstreamcompleted && listener.onstreamcompleted(); return; } listener.oncurrentplaytime && listener.oncurrentplaytime(Math.round(at)); }, 500); };
  const tracks = [
    { index: 0, type: "VIDEO", extra_info: JSON.stringify({ fourCC: "HEVC", Width: "3840", Height: "1608", Bit_rate: "0" }) },
    { index: 1, type: "AUDIO", extra_info: JSON.stringify({ language: "eng", channels: "6", sample_rate: "48000", fourCC: "ac-3" }) },
    { index: 2, type: "AUDIO", extra_info: JSON.stringify({ language: "dut", channels: "2", sample_rate: "48000", fourCC: "mp4a" }) },
    { index: 3, type: "TEXT", extra_info: JSON.stringify({ track_lang: "eng", subtitle_type: "-1", fourCC: "TX3G" }) },
    { index: 4, type: "TEXT", extra_info: JSON.stringify({ track_lang: "dut", subtitle_type: "-1", fourCC: "TX3G" }) }];
  const chosen = { VIDEO: 0, AUDIO: 1, TEXT: 3 };
  window.webapis = { avplay: {
    open(url) { need("open", "NONE", "IDLE"); window.avplayUrl = url; state = "IDLE"; at = 0; }, close() { calls.push("close"); clearInterval(clock); state = "NONE"; seeking = false; }, stop() { need("stop", "NONE", "IDLE", "READY", "PLAYING", "PAUSED"); clearInterval(clock); if (state !== "NONE") state = "IDLE"; seeking = false; },
    prepareAsync(done) { need("prepareAsync", "IDLE"); listener.onbufferingstart && listener.onbufferingstart(); setTimeout(() => { if (state !== "IDLE") return; state = "READY"; done(); listener.onbufferingcomplete && listener.onbufferingcomplete(); }, 300); },
    play() { need("play", "READY", "PAUSED", "PLAYING"); state = "PLAYING"; run(); }, pause() { need("pause", "PLAYING", "PAUSED"); state = "PAUSED"; clearInterval(clock); },
    seekTo(to, done, failed) { need("seekTo", "IDLE", "READY", "PLAYING", "PAUSED"); if (to > length) return failed && failed(new Error("range")); seeking = true; clearInterval(clock); setTimeout(() => { if (state === "NONE") return; seeking = false; at = to; if (state === "PLAYING") run(); done && done(); }, 250); },
    getState() { return state; }, getDuration() { need("getDuration", "READY", "PLAYING", "PAUSED"); return length; }, getCurrentTime() { return Math.round(at); },
    setListener(value) { listener = value; }, setDisplayRect(...box) { need("setDisplayRect", "IDLE", "READY", "PLAYING", "PAUSED"); window.avplayBox = box; }, setDisplayMethod(mode) { need("setDisplayMethod", "IDLE", "READY", "PLAYING", "PAUSED"); if (!/^PLAYER_DISPLAY_MODE_(LETTER_BOX|FULL_SCREEN|AUTO_ASPECT_RATIO)$/.test(mode)) bad("setDisplayMethod", mode); window.avplayMode = mode; },
    setVideoRoi(...roi) { need("setVideoRoi", "IDLE", "READY", "PLAYING", "PAUSED"); window.avplayRoi = roi; },
    getTotalTrackInfo() { need("getTotalTrackInfo", "READY", "PLAYING", "PAUSED"); return tracks; }, getCurrentStreamInfo() { need("getCurrentStreamInfo", "READY", "PLAYING", "PAUSED"); return tracks.filter((track) => chosen[track.type] === track.index); },
    setSelectTrack(type, index) { if (type === "AUDIO") need("setSelectTrack " + index, "PLAYING"); else need("setSelectTrack " + index, "PLAYING", "PAUSED"); chosen[type] = index; if (type === "TEXT") setTimeout(() => listener.onsubtitlechange && listener.onsubtitlechange("2500", "Built-in line " + index, "0", []), 400); },
    setSilentSubtitle() { need("setSilentSubtitle", "READY", "PLAYING", "PAUSED"); }, setStreamingProperty(name) { need("setStreamingProperty " + name, "IDLE"); }, setTimeoutForBuffering() { need("setTimeoutForBuffering", "IDLE", "READY", "PLAYING", "PAUSED"); }, setBufferingParam() { need("setBufferingParam", "IDLE"); },
    suspend() { calls.push("suspend"); clearInterval(clock); }, restore() { calls.push("restore"); }
  } };
})();`;
