import { catalog, incidents } from "./catalog.js";

export { catalog };
export const actionLabels = {
  APPROVE: "批准", REJECT: "驳回", DEFER: "暂缓", SUPPLEMENT: "退回补充材料",
};
export const statusLabels = { OPEN: "待审阅", DEFERRED: "已暂缓", AWAITING: "待补件" };
export const kindLabels = {
  DECISION: "批办", RETURN: "回件", CLOSURE: "结案",
  SETTLEMENT: "日结", EVENT: "值日记事", SECRET: "密档",
};

const byKey = new Map(catalog.map(form => [form.key, form]));
const metricKeys = ["funds", "satisfaction", "reputation", "efficiency"];
function delta(values = {}) {
  return { funds: 0, satisfaction: 0, reputation: 0, efficiency: 0, ...values };
}
const clamp = (value, min, max) => Math.min(max, Math.max(min, value));
function apply(metrics, change) {
  return Object.fromEntries(metricKeys.map(key => [
    key, clamp(metrics[key] + change[key], 0, key === "funds" ? 999 : 100),
  ]));
}
function difference(after, before) {
  return Object.fromEntries(metricKeys.map(key => [key, after[key] - before[key]]));
}
function record(day, kind, title, body, change = delta(), dossier = null, action = null) {
  return { day, kind, title, body, caseId: dossier?.id ?? null,
    templateKey: dossier?.templateKey ?? null, delta: change, dossier, action };
}

// Same wrapping SplitMix64 and unsigned shifts as Game.kt. Store the signed cursor
// in decimal so JSON snapshots never lose the precision of a Kotlin Long.
function randomSeed() {
  const words = crypto.getRandomValues(new Uint32Array(2));
  return (BigInt(words[0]) << 32n) | BigInt(words[1]);
}
class Draws {
  constructor(seed) { this.cursor = BigInt.asUintN(64, BigInt(seed)); }
  index(size) {
    this.cursor = BigInt.asUintN(64, this.cursor + 0x9e3779b97f4a7c15n);
    let bits = this.cursor;
    bits = BigInt.asUintN(64, (bits ^ (bits >> 30n)) * 0xbf58476d1ce4e5b9n);
    bits = BigInt.asUintN(64, (bits ^ (bits >> 27n)) * 0x94d049bb133111ebn);
    bits ^= bits >> 31n;
    return Number((bits >> 1n) % BigInt(size));
  }
}

function fileNew(state, draws) {
  const count = 3 + draws.index(3);
  const activeKeys = new Set(state.active.map(file => file.templateKey));
  const fresh = catalog.filter(form => !activeKeys.has(form.key));
  const repeated = catalog.filter(form => activeKeys.has(form.key));
  const arrivals = Array.from({ length: count }, (_, index) => {
    const pool = fresh.length ? fresh : repeated;
    const [form] = pool.splice(draws.index(pool.length), 1);
    return { id: state.nextId + index, templateKey: form.key, filedDay: state.day,
      urgent: draws.index(4) === 0, status: "OPEN", returnsOn: 0,
      deferred: false, supplemented: false };
  });
  return { ...state, seed: BigInt.asIntN(64, draws.cursor).toString(),
    nextId: state.nextId + count, active: [...state.active, ...arrivals] };
}

export function start(seed = randomSeed()) {
  const state = fileNew({
    day: 1, nextId: 1, metrics: { funds: 80, satisfaction: 60, reputation: 55, efficiency: 65 },
    active: [], closedTotal: 0, closedToday: 0, hiddenSeen: false,
  }, new Draws(seed));
  return { state, entries: [record(1, "EVENT", "收发簿启用",
    `案桌钥匙一把，周转金八十洛朗，另附今日来件 ${state.active.length} 份。值日员已在交接簿上签名。`)] };
}

export function template(file) { return byKey.get(file.templateKey); }
export function allowed(file) {
  if (file.status !== "OPEN") return [];
  const actions = ["APPROVE", "REJECT"];
  if (!file.deferred) actions.push("DEFER");
  if (!file.supplemented) actions.push("SUPPLEMENT");
  return actions;
}
export function unfunded(state, file, action) {
  return action === "APPROVE" ? Math.max(0, -template(file).approval.funds - state.metrics.funds) : 0;
}
export function impact(state, file, action) {
  switch (action) {
    case "DEFER": return delta({ satisfaction: file.urgent ? -2 : -1, efficiency: 1 });
    case "SUPPLEMENT": return delta({ funds: -1, reputation: 1, efficiency: -1 });
    case "APPROVE":
    case "REJECT": {
      const form = template(file);
      const printed = action === "APPROVE" ? form.approval : form.rejection;
      const shortfall = unfunded(state, file, action);
      const penalty = shortfall > 0 ? clamp(shortfall, 2, 6) : 0;
      return { ...printed, reputation: printed.reputation + Number(file.supplemented) - penalty };
    }
    default: throw new Error("未知批示");
  }
}
export function preview(state, file, action) {
  return difference(apply(state.metrics, impact(state, file, action)), state.metrics);
}
export function decide(state, id, action) {
  const file = state.active.find(item => item.id === id);
  if (!file || !allowed(file).includes(action)) return null;
  const form = template(file);
  let updated = null;
  let body;
  switch (action) {
    case "DEFER":
      updated = { ...file, status: "DEFERRED", returnsOn: state.day + 1, deferred: true };
      body = `案卷移入候审格，第 ${updated.returnsOn} 日重新送上案桌。`;
      break;
    case "SUPPLEMENT":
      updated = { ...file, status: "AWAITING", returnsOn: state.day + 2, supplemented: true };
      body = `原附件已退回${form.applicant}，第 ${updated.returnsOn} 日收取补件。`;
      break;
    case "APPROVE":
      body = `核准所请，批复已发往${form.applicant}。`;
      break;
    case "REJECT":
      body = `原请驳回，收发室已向${form.applicant}发回执。`;
      break;
  }
  const shortfall = unfunded(state, file, action);
  if (shortfall > 0) body += `周转金缺 ${shortfall} 洛朗，已记临时垫支，额外扣行政信誉 ${clamp(shortfall, 2, 6)}。`;
  const metrics = apply(state.metrics, impact(state, file, action));
  const active = updated ? state.active.map(item => item.id === id ? updated : item)
    : state.active.filter(item => item.id !== id);
  const closed = updated ? 0 : 1;
  return {
    state: { ...state, metrics, active, closedTotal: state.closedTotal + closed,
      closedToday: state.closedToday + closed },
    entries: [record(state.day, closed ? "CLOSURE" : "DECISION",
      actionLabels[action] + " · " + form.title, body, difference(metrics, state.metrics), file, action)],
  };
}

function readmit(files, day, entries) {
  const carried = [];
  for (const file of files) {
    const form = template(file);
    if (file.status !== "OPEN" && file.returnsOn <= day) {
      const reopened = { ...file, status: "OPEN" };
      const supplied = file.status === "AWAITING";
      entries.push(record(day, "RETURN", (supplied ? "补件到达" : "暂缓期满") + " · " + form.title,
        supplied ? form.supplement : "候审期已满，原卷重新呈阅。", delta(), reopened));
      carried.push(reopened);
    } else if (file.status === "OPEN" && day - file.filedDay >= 7 && file.returnsOn < day) {
      entries.push(record(day, "CLOSURE", "届满移存 · " + form.title,
        "自立案起已满七个办公日，值日员依本部惯例将未签结的来件移交保管，案号保留。", delta(), file));
    } else {
      carried.push(file);
    }
  }
  return carried;
}

export function advance(state) {
  const entries = [];
  const draws = new Draws(state.seed);
  const count = state.active.length;
  const handling = Math.min(5, Math.floor(count / 3));
  const bonus = Math.min(4, state.closedToday);
  const credit = state.metrics.reputation >= 75 ? 2 : 0;
  const extra = count > 0 && state.metrics.efficiency < 35 ? 2 : 0;
  const urgentLate = state.active.some(file => file.urgent && state.day - file.filedDay >= 2);
  const settlement = {
    funds: 8 + bonus + credit - handling - extra, satisfaction: urgentLate ? -2 : 0,
    reputation: state.metrics.funds <= 5 ? -2 : 0, efficiency: count <= 2 ? 1 : count >= 8 ? -2 : 0,
  };
  let note = `本日签结 ${state.closedToday} 份，留案 ${count} 份。周转款 8 洛朗，办结津贴 ${bonus} 洛朗，保管费 ${handling} 洛朗。`;
  if (credit) note += "行政信誉达 75，另拨信用津贴 2 洛朗。";
  if (extra) note += "行政效率低于 35 且仍有留案，额外支出整理费 2 洛朗。";
  if (urgentLate) note += "急件已候审两日，门厅收到催询。";
  if (state.metrics.funds <= 5) note += "承办人要求为所余周转金补作说明。";
  if (count >= 8) note += "留案已占用第二张案桌。";
  if (count <= 2) note += "案桌清爽，值日员提前理好了次日用纸。";
  let metrics = apply(state.metrics, settlement);
  entries.push(record(state.day, "SETTLEMENT", `第 ${state.day} 日结算`, note, difference(metrics, state.metrics)));
  if (state.day === 1 || draws.index(3) !== 0) {
    const incident = incidents[draws.index(incidents.length)];
    const after = apply(metrics, incident.change);
    entries.push(record(state.day, "EVENT", incident.title, incident.body, difference(after, metrics)));
    metrics = after;
  }
  const hidden = !state.hiddenSeen && state.closedTotal >= 10;
  if (hidden) {
    const after = apply(metrics, delta({ reputation: 4, efficiency: -1 }));
    entries.push(record(state.day, "SECRET", "本部存在证明",
      "档案员在第十份结案回执下面发现一个空栏，要求本部证明本部确实存在。他把十份回执捆在一起交了上去。晚些时候，一张盖着本部印章的收条又寄回本部。收条背面写着：明日照常开门。",
      difference(after, metrics)));
    metrics = after;
  }
  const day = state.day + 1;
  const active = readmit(state.active, day, entries);
  return { state: fileNew({ ...state, day, active, metrics, hiddenSeen: state.hiddenSeen || hidden,
    closedToday: 0 }, draws), entries };
}
