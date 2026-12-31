// Tells the ARVIO page that the helper is there, and where its bridge frame lives
// (Firefox gives every installation its own address).
document.documentElement.dataset.arvioHelper = chrome.runtime.getURL("bridge.html");
