function offlineStatus(text) {
  document.documentElement.dataset.offlineStatus = text;
  document.querySelectorAll("span[data-offline-status]").forEach(node => { node.textContent = text; });
}

async function prepareOffline() {
  if (!("serviceWorker" in navigator)) {
    offlineStatus("当前浏览器仅支持在线打开");
    return;
  }
  try {
    const registration = await navigator.serviceWorker.register("./sw.js", { scope: "./", updateViaCache: "none" });
    const installing = registration.installing;
    installing?.addEventListener("statechange", () => {
      if (installing.state === "redundant" && !registration.active)
        offlineStatus("离线文件未备齐，请联网刷新");
    });
    await navigator.serviceWorker.ready;
    offlineStatus("离线文件已备齐");
  } catch {
    offlineStatus("离线文件未备齐，请联网刷新");
  }
}

prepareOffline();
