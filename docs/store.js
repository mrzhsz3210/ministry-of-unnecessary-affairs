import { start, decide, advance } from "./engine.js";

const name = "ministry-office:" + new URL("./", import.meta.url).pathname;
const archives = {
  closed: ["CLOSURE"],
  ledger: ["DECISION", "RETURN", "CLOSURE"],
  news: ["SETTLEMENT", "EVENT", "SECRET"]
};
let opening;
let channel;
if (typeof BroadcastChannel === "function") {
  channel = new BroadcastChannel(name);
  channel.onmessage = () => window.dispatchEvent(new Event("office-updated"));
}

function database() {
  if (opening) return opening;
  opening = new Promise((resolve, reject) => {
    const request = indexedDB.open(name, 1);
    request.onupgradeneeded = () => {
      const db = request.result;
      db.createObjectStore("desk");
      const entries = db.createObjectStore("archive", { keyPath: "serial", autoIncrement: true });
      entries.createIndex("caseId", "caseId");
      for (const shelf of Object.keys(archives)) entries.createIndex(shelf, [shelf, "serial"]);
    };
    request.onerror = () => reject(request.error);
    request.onsuccess = () => {
      const db = request.result;
      const forget = () => { opening = undefined; };
      db.onversionchange = () => { db.close(); forget(); };
      db.onclose = forget;
      resolve(db);
    };
  }).catch(error => { opening = undefined; throw error; });
  return opening;
}

function indexedEntry(entry) {
  const row = { ...entry };
  for (const [shelf, kinds] of Object.entries(archives)) {
    if (kinds.includes(entry.kind)) row[shelf] = 1;
  }
  return row;
}

// Issue the dependent IDB requests inside the read callback. Safari may commit
// as soon as a transaction becomes idle, even across a Promise continuation.
async function update(expectedRevision, change, reset = false) {
  const db = await database();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(["desk", "archive"], "readwrite");
    const desk = tx.objectStore("desk");
    const archive = tx.objectStore("archive");
    const read = desk.get("current");
    let receipt, problem, notify = false;
    tx.onabort = () => reject(problem || tx.error || new Error("存档写入中断"));
    tx.oncomplete = () => {
      if (notify && channel) channel.postMessage(receipt.office.revision);
      resolve(receipt);
    };
    read.onsuccess = () => {
      try {
        const current = read.result;
        if (current && (!change || current.revision !== expectedRevision)) {
          receipt = { office: current, entries: [], stale: Boolean(change) };
          return;
        }
        if (!current && change) throw new Error("请重新开启任期");
        const next = current ? change(current.state) : start();
        if (!next) {
          receipt = { office: current, entries: [], stale: true };
          return;
        }
        if (reset) archive.clear();
        let latestBalance = reset ? null : current?.latestBalance ?? null;
        for (const entry of next.entries) {
          archive.add(indexedEntry(entry));
          if (entry.kind === "SETTLEMENT") latestBalance = entry;
        }
        const office = { state: next.state, revision: (current?.revision ?? 0) + 1, latestBalance };
        desk.put(office, "current");
        receipt = { office, entries: next.entries, stale: false };
        notify = Boolean(current);
      } catch (error) {
        problem = error;
        tx.abort();
      }
    };
  });
}

export async function openOffice() { return (await update()).office; }
export function sign(revision, id, action) {
  return update(revision, state => decide(state, id, action));
}
export function endDay(revision) { return update(revision, advance); }
export function resetOffice(revision) { return update(revision, () => start(), true); }

export async function archivePage(shelf, before = Infinity, limit = 30) {
  if (!Object.prototype.hasOwnProperty.call(archives, shelf)) throw new Error("未知卷架");
  const db = await database();
  const tx = db.transaction("archive", "readonly");
  const index = tx.objectStore("archive").index(shelf);
  const range = IDBKeyRange.bound([1, 0], [1, Math.min(before, Number.MAX_SAFE_INTEGER)], false, true);
  const request = index.openCursor(range, "prev");
  return new Promise((resolve, reject) => {
    const rows = [];
    let hasMore = false;
    tx.onabort = () => reject(tx.error || new Error("档案读取中断"));
    tx.oncomplete = () => resolve({ rows, hasMore });
    request.onsuccess = () => {
      const cursor = request.result;
      if (!cursor) return;
      if (rows.length === limit) { hasMore = true; return; }
      rows.push(cursor.value);
      cursor.continue();
    };
  });
}

export async function caseTrail(id) {
  const db = await database();
  const tx = db.transaction("archive", "readonly");
  const request = tx.objectStore("archive").index("caseId").getAll(id);
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve(request.result);
    tx.onabort = () => reject(tx.error || new Error("经手记录读取中断"));
  });
}
