import {template, allowed, preview, unfunded, actionLabels, statusLabels, kindLabels, catalog} from "./engine.js";
import {openOffice, sign, endDay, resetOffice, archivePage, caseTrail} from "./store.js";

const main = document.querySelector("#main");
const navigation = document.querySelector("#navigation");
const layer = document.querySelector("#dialog-layer");
const modalContent = document.querySelector("#dialog-content");
const metricLabels = {funds:"部门财政", satisfaction:"公民满意度", reputation:"行政信誉", efficiency:"行政效率"};
const shortMetrics = {funds:"财政", satisfaction:"满意", reputation:"信誉", efficiency:"效率"};
const shelves = {closed:"结案卷宗", ledger:"办文记录", news:"日报与事件"};
const tabs = {desk:"办公桌", inbox:"收发室", archive:"档案室"};
const indicators = {APPROVE:"依申请办理", REJECT:"发回书面回执", DEFER:"次日回桌", SUPPLEMENT:"隔一日交回"};
const categories = [...new Set(catalog.map(item => item.category))].sort((a,b) => a.localeCompare(b,"zh"));
const pageSize = 30;

let office = null;
let route = {tab:"desk"};
let selected = "";
let busy = false;
let modal = null;
let returnFocus = null;
let inboxFilter = "ready";
let category = "";
let sort = "urgent";
let shelf = "closed";
let cursors = [Infinity];
let page = {key:"", rows:[], hasMore:false};
let trail = {key:"", rows:[]};
let refreshGeneration = 0;

function escape(value) {
  const entities = {"&":"&amp;", "<":"&lt;", ">":"&gt;", '"':"&quot;", "'":"&#39;"};
  return String(value ?? "").replace(/[&<>"']/g, ch => entities[ch]);
}
function elementButton(label, cmd, value="", css="secondary", attrs="") {
  return `<button type="button" class="${css}" data-command="${cmd}" data-value="${escape(value)}" ${attrs}>${escape(label)}</button>`;
}
function section(label, detail="") {
  return `<div class="section-title"><h2>${escape(label)}</h2>${detail ? `<small>${escape(detail)}</small>` : ""}</div>`;
}
function stamp(label, pine=false) {
  return `<span class="stamp${pine ? " pine" : ""}">${escape(label)}</span>`;
}
function fileNumber(id) { return "№ " + String(id).padStart(5,"0"); }
function dayNo(day) { return String(day).padStart(3,"0"); }
function changeText(delta={}) {
  return Object.entries(shortMetrics).filter(([key]) => delta[key]).map(([key,label]) =>
    label + (delta[key] > 0 ? "+" : "") + delta[key]).join("　") || "指标持平";
}
function panelHead(title, detail) {
  return `<div class="pane-head"><h1>${escape(title)}</h1><p class="sub">${escape(detail)}</p></div>`;
}
function segmented(cmd, values, current, label) {
  return `<div class="segmented" role="group" aria-label="${label}">${Object.entries(values).map(([k,v]) =>
    elementButton(v,cmd,k,"",`aria-pressed="${k === current}"`)).join("")}</div>`;
}
function orderedFiles(files) {
  return [...files].sort((a,b) => (sort === "urgent" ? Number(b.urgent)-Number(a.urgent) : 0) || a.filedDay-b.filedDay || a.id-b.id);
}
function desktop(s) {
  const ready = s.active.filter(file => file.status === "OPEN");
  const first = [...ready].sort((a,b) => Number(b.urgent)-Number(a.urgent) || a.filedDay-b.filedDay || a.id-b.id)[0];
  const form = first && template(first);
  const filePanel = first ? `<article class="paper feature">
    <div class="file-meta"><span class="file-code">${fileNumber(first.id)}</span>${stamp(first.urgent ? "急　件" : "待　签",!first.urgent)}</div>
    <h3>${escape(form.title)}</h3><p class="sub">${escape(form.category)}　·　${escape(form.applicant)}</p>
    ${elementButton("拆阅公文","file",first.id,"primary block")}</article>` :
    `<div class="paper"><h3>桌上的公文已办完</h3><p class="sub">候办件已放回收发室，可以结算今日账目了。</p></div>`;
  return `<section class="hero"><div class="hero-content"><p class="hero-meta">洛维恩 · 部长办公室</p><h1>今日案头</h1><small>任期第 ${dayNo(s.day)} 日</small></div></section>
    <div class="desk-grid"><section class="section">${section("呈部长亲启",`待签 ${ready.length} 件`)}${filePanel}
    <div class="controls">${elementButton(`收发簿 · ${s.active.length} 件`,"nav","inbox")}
    ${elementButton("结束办公日","end-confirm")}</div></section>
    <section class="section">${section("部门账面",`累计亲签 ${s.closedTotal} 件`)}
    <dl class="ledger">${Object.entries(metricLabels).map(([k,label]) => `<div><dt>${label}</dt><dd>${s.metrics[k]}<span>${k === "funds" ? "洛朗" : "/100"}</span></dd></div>`).join("")}</dl>
    ${office.latestBalance ? `<p class="last-report"><strong>上日简报</strong>　${escape(office.latestBalance.body)}</p>` : ""}</section></div>`;
}
function inbox(s) {
  const files = orderedFiles(s.active.filter(file =>
    (!category || template(file).category === category) &&
    (inboxFilter === "all" || (inboxFilter === "ready") === (file.status === "OPEN"))));
  const select = (key, label, options, current) => `<label><span class="sr-only">${label}</span><select data-select="${key}">${options.map(([k,v]) =>
    `<option value="${escape(k)}" ${k === current ? "selected" : ""}>${escape(v)}</option>`).join("")}</select></label>`;
  return panelHead("公文收发室",`任期第 ${dayNo(s.day)} 日　／　共 ${s.active.length} 份在办`) +
    segmented("inbox-filter",{ready:"待签", waiting:"候办", all:"全部"},inboxFilter,"收文格") +
    `<div class="toolbar">${select("category","公文类别",[["","所有类别"],...categories.map(c => [c,c])],category)}
    ${select("sort","排序方式",[["urgent","急件优先"],["old","按立案日"]],sort)}</div>
    <div class="list">${files.length ? files.map(file => {
      const form = template(file);
      return `<button type="button" class="list-item" data-command="file" data-value="${file.id}">
        <span class="file-meta"><span class="file-code">${fileNumber(file.id)}</span><span class="badges">${file.urgent ? stamp("急件") : ""}${stamp(statusLabels[file.status],true)}</span></span>
        <span class="list-title">${escape(form.title)}</span><span class="sub">第 ${file.filedDay} 日立案　·　${escape(form.category)}　·　${escape(form.applicant)}</span>
        ${file.status === "OPEN" ? "" : `<span class="sub due">第 ${file.returnsOn} 日回桌</span>`}</button>`;
    }).join("") : '<p class="paper">这一格没有来件。</p>'}</div>`;
}
function original(file) {
  const form = template(file);
  return `<article class="paper document"><div class="file-meta"><span class="file-code">${fileNumber(file.id)}</span>${stamp(file.urgent ? "急　件" : "平　件",!file.urgent)}</div>
    <h2>${escape(form.title)}</h2><p class="sub">第 ${file.filedDay} 日立案　／　${escape(form.category)}</p>
    <dl><dt>递件人</dt><dd>${escape(form.applicant)}</dd><dt>所请事项</dt><dd>${escape(form.request)}</dd>
    <dt>随件附呈</dt><dd>${escape(form.evidence)}</dd>
    ${file.supplemented && file.status !== "AWAITING" ? `<dt>补件已收</dt><dd>${escape(form.supplement)}</dd>` : ""}</dl></article>`;
}
function fileView(file) {
  const options = allowed(file);
  const action = options.includes(selected) ? selected : "";
  let block;
  if (options.length) {
    const projected = action && preview(office.state,file,action);
    const deficit = action && unfunded(office.state,file,action);
    block = `${section("部长批示","择一签发")}<div class="choices" role="group" aria-label="部长批示">${options.map(a =>
      `<button type="button" class="action-card" data-command="choose" data-value="${a}" aria-pressed="${a === action}"><strong>${escape(actionLabels[a])}</strong><small>${indicators[a]}</small></button>`).join("")}</div>
      <div class="signature" id="signature"><div aria-live="polite">${action ? `<p class="preview">预计　${escape(changeText(projected))}${projected.funds ? `<br>签后结余　${office.state.metrics.funds + projected.funds} 洛朗` : ""}${deficit ? `<br>临时垫支 ${deficit} 洛朗，将影响信誉。` : ""}</p>` : ""}</div>
      ${elementButton(action ? "签发 · " + actionLabels[action] : "请选择批示","sign","","primary block",action ? "" : "disabled")}</div>`;
  } else {
    block = `<div class="paper">${stamp(statusLabels[file.status],true)}<p>本卷将于第 ${file.returnsOn} 日重新呈阅。</p></div>`;
  }
  return `<div class="detail-wrap"><div class="backbar">${elementButton("‹　返回","back","","plain")}<small>呈签卷宗　／　第 ${office.state.day} 日</small></div>
    ${original(file)}<section class="section">${block}</section></div>`;
}
function archiveView() {
  const before = cursors[cursors.length-1];
  const key = office.revision + ":" + shelf + ":" + before;
  if (page.key !== key) {
    page = {key, rows:[], pending:true, hasMore:false};
    archivePage(shelf,before,pageSize).then(data => {
      if (page.key !== key) return;
      page = {key, ...data}; if (route.tab === "archive" && !route.row) render();
    }).catch(() => {
      if (page.key !== key) return;
      page = {key,rows:[],failed:true}; if (route.tab === "archive" && !route.row) render();
    });
  }
  const files = page.rows;
  const rows = files.map(row =>
    `<button type="button" class="list-item" data-command="record" data-value="${row.serial}">
      <span class="file-meta"><span class="file-code">第 ${dayNo(row.day)} 日${row.caseId ? "　·　" + fileNumber(row.caseId) : ""}</span>${stamp(kindLabels[row.kind],row.kind !== "SECRET")}</span>
      <span class="list-title">${escape(row.title)}</span><span class="sub">${escape(changeText(row.delta))}</span></button>`).join("");
  let content = rows;
  if (page.pending) content = '<p class="paper">正在调卷……</p>';
  else if (page.failed) content = elementButton("未能读取档案，点此重试","page-retry");
  else if (!files.length) content = '<p class="paper">这个卷架还是空的。</p>';
  return panelHead("历史档案室","按登记顺序倒排　／　部内留存") +
    segmented("shelf",shelves,shelf,"档案卷架") +
    `<div class="list section">${content}</div>${(page.hasMore || cursors.length>1) ? `<div class="pagination">${elementButton("上一页","prev","","secondary",cursors.length>1 ? "" : "disabled")}
      <small>第 ${cursors.length} 页</small>${elementButton("下一页","next","","secondary",page.hasMore ? "" : "disabled")}</div>` : ""}`;
}
function recordView(row) {
  let history = "";
  if (row.caseId) {
    const key = office.revision + ":" + row.caseId;
    if (trail.key !== key) {
      trail = {key,rows:[],pending:true};
      caseTrail(row.caseId).then(rows => {
        if (trail.key !== key) return;
        trail = {key,rows}; if (route.row?.caseId === row.caseId) render();
      }).catch(() => {
        if (trail.key !== key) return;
        trail = {key,rows:[],failed:true}; if (route.row?.caseId === row.caseId) render();
      });
    }
    history = `<section class="section">${section("经手记录",fileNumber(row.caseId))}${trail.pending ? '<p class="sub">正在调卷……</p>' : trail.failed ?
      elementButton("重新读取经手记录","trail-retry") : `<ul class="records">${trail.rows.map(item =>
        `<li><small>第 ${item.day} 日　／　${escape(kindLabels[item.kind])}</small><h3>${escape(item.title)}</h3><p>${escape(item.body)}</p></li>`).join("")}</ul>`}</section>`;
  }
  return `<div class="detail-wrap"><div class="backbar">${elementButton("‹　返回档案室","back","","plain")}</div>
    ${stamp("第 " + row.day + " 日 · " + kindLabels[row.kind],row.kind !== "SECRET")}<h1 class="detail-title">${escape(row.title)}</h1><p>${escape(row.body)}</p><p class="preview">账面影响　${escape(changeText(row.delta))}</p>
    ${row.dossier ? original(row.dossier) : ""}${history}</div>`;
}

function render() {
  if (!office) return;
  const s = office.state;
  let content;
  if (route.fileId) {
    const file = s.active.find(f => f.id === route.fileId);
    if (file) content = fileView(file);
    else { route = {tab:route.tab}; storeRoute("replace"); selected = ""; }
  }
  if (!content) {
    if (route.row) content = recordView(route.row);
    else if (route.tab === "inbox") content = inbox(s);
    else if (route.tab === "archive") content = archiveView();
    else content = desktop(s);
  }
  main.innerHTML = content;
  navigation.hidden = false;
  navigation.querySelectorAll("button").forEach(btn => {
    if (btn.dataset.value === route.tab) btn.setAttribute("aria-current","page");
    else btn.removeAttribute("aria-current");
  });
  document.title = "无用事务部 · " + (route.fileId ? "呈签卷宗" : route.row ? "历史原卷" : tabs[route.tab]);
  if (busy) lockActions(true);
}
function storeRoute(mode) {
  const locationKey = route.tab + (route.fileId ? "/file/" + route.fileId : route.row ? "/record/" + route.row.serial : "");
  try {
    history[mode === "push" ? "pushState" : "replaceState"]({officeRoute:route},"","#" + locationKey);
  } catch { /* In a restricted browsing context the buttons still navigate. */ }
}
function focusMain() { main.focus({preventScroll:true}); window.scrollTo(0,0); }
function go(target, mode="replace") {
  selected = ""; route = target; storeRoute(mode); render(); focusMain();
}
function back() {
  if ((route.fileId || route.row) && history.state?.officeRoute?.child) history.back();
  else go({tab:route.tab});
}
function savedRoute() {
  const saved = history.state?.officeRoute;
  if (saved && Object.keys(tabs).includes(saved.tab)) {
    // A reloaded session can have a newly reset archive. Reopen its shelf and read fresh rows.
    if (saved.row) return {tab:"archive"};
    return {tab:saved.tab,fileId:Number(saved.fileId) || undefined,child:!!saved.child};
  }
  const tab = window.location.hash.slice(1).split("/")[0];
  return {tab:Object.keys(tabs).includes(tab) ? tab : "desk"};
}
function lockActions(locked) {
  document.body.setAttribute("aria-busy", String(locked));
  const buttons = document.querySelectorAll('button[data-command="sign"],button[data-command="end"],button[data-command="reset"]');
  if (locked) buttons.forEach(btn => { btn.disabled = true; });
}
function showModal(title, html, type="info") {
  if (layer.hidden) returnFocus = document.activeElement;
  document.querySelector("#dialog-title").textContent = title;
  modalContent.innerHTML = html;
  modal = type;
  layer.hidden = false;
  document.body.style.overflow = "hidden";
  [main,navigation,document.querySelector(".mast")].forEach(el => {
    el.inert = true; el.setAttribute("aria-hidden","true");
  });
  modalContent.scrollTop = 0;
  layer.querySelector(".dialog-frame").focus({preventScroll:true});
}
function closeModal(restore=true) {
  layer.hidden = true; modal = null;
  document.body.style.overflow = "";
  [main,navigation,document.querySelector(".mast")].forEach(el => {
    el.inert = false; el.removeAttribute("aria-hidden");
  });
  modalContent.innerHTML = "";
  if (restore) {
    const target = returnFocus?.isConnected ? returnFocus : main;
    target.focus({preventScroll:true});
  }
  returnFocus = null;
}
function manual() {
  const offline = document.documentElement.dataset.offlineStatus || "正在准备离线文件…";
  showModal("部务手册",`<h3>部长的第一天</h3><p>拆开案头来件，读申请与附件，选好批示后签发。今天办几件由你决定，日结后再领 3～5 份来件。</p>
    <h3>留案与经费</h3><p>暂缓件次日回桌，补件隔一日送回，每卷各限一次。七日未签的原卷移交保管，刚回桌的文件宽限当日。经费不足仍批准会扣信誉。急件候审满两日会影响满意度。</p>
    <h3>从主屏幕办公</h3><p>在 iPhone 的 Safari 点分享，再点「添加到主屏幕」。首次联网打开并备齐离线文件，即可从图标离线进入。</p>
    <p class="sub">离线状态　<span data-offline-status>${escape(offline)}</span></p>
    <h3>本地存档</h3><p>每次签发和日结都会保存。请从同一浏览器或主屏幕图标继续任期，清除网站数据会清空存档。网页版与 Android 安装版各自存档。</p>
    <h3>关于诺岚</h3><p>1011 年 6 月 18 日，诸城与皇帝共立诺岚帝国，定都洛维恩。无用事务部、来件和任期日历是《道阻且长》衍生游戏的原创内容。</p>
    <div class="controls">${elementButton("重置存档","reset-confirm")}${elementButton("合上手册","dismiss","","primary")}</div>`,"manual");
}
function confirmEnd() {
  const s = office.state;
  showModal(`结束第 ${s.day} 个办公日？`,`<p>今日亲签 ${s.closedToday} 件，尚有 ${s.active.length} 件在办。账房将登账，收发室将接收次日来件。</p>
    <div class="controls">${elementButton("继续办公","dismiss")}${elementButton("结算并进入次日","end","","primary")}</div>`,"end");
}
function confirmReset() {
  showModal("重置本地存档？",`<p>将清除本次任期的公文、指标、密档与历史记录，重新领取第一日的来件。此操作无法撤销。</p>
    <div class="controls">${elementButton("保留当前任期","dismiss")}${elementButton("确认重置","reset","","danger")}</div>`,"reset");
}
function receipt(entries, daily) {
  const title = daily ? `第 ${office.state.day-1} 日结算` : "签发回执";
  const items = entries.map(e => `<div class="receipt-row">${stamp(`第 ${e.day} 日 · ${kindLabels[e.kind]}`,e.kind !== "SECRET")}
    ${e.kind === "SETTLEMENT" ? "" : `<h3>${escape(e.title)}</h3>`}<p>${escape(e.body)}</p><p class="sub">${escape(changeText(e.delta))}</p></div>`).join("");
  const tip = daily ? `<p>第 ${office.state.day} 日已开门，新收 ${office.state.active.filter(f=>f.filedDay === office.state.day).length} 件。</p>` : "";
  showModal(title,items + tip + `<div class="controls">${elementButton(daily ? "回到办公桌" : "收好回执","dismiss","","primary")}</div>`,"receipt");
}
function errorDialog(text) {
  showModal("本地档案未能读写",`<p>${escape(text)}</p><div class="controls">${elementButton("关闭","dismiss")}${elementButton("重新读取","retry","","primary")}</div>`,"error");
}
async function mutate(cmd) {
  if (busy || !office) return;
  const expected = office.revision;
  const file = office.state.active.find(f => f.id === route.fileId);
  if ((cmd === "sign" && (!file || !allowed(file).includes(selected))) ||
      (cmd === "end" && modal !== "end") || (cmd === "reset" && modal !== "reset")) return;
  busy = true; lockActions(true); ++refreshGeneration;
  try {
    const result = cmd === "sign" ? await sign(expected,file.id,selected) : cmd === "end" ?
      await endDay(expected) : await resetOffice(expected);
    office = result.office;
    if (!layer.hidden) closeModal(false);
    selected = "";
    page.key = ""; trail.key = "";
    if (cmd === "reset" && !result.stale) {
      cursors = [Infinity]; shelf = "closed"; inboxFilter = "ready"; sort = "urgent"; category = "";
    }
    go({tab:cmd === "sign" ? route.tab : "desk"});
    if (result.stale) {
      showModal("案桌已经更新",`<p>已重新读取最新存档，请重新核对来件。</p><div class="controls">${elementButton("回到案桌","dismiss","","primary")}</div>`);
    } else if (cmd !== "reset" && result.entries.length) {
      receipt(result.entries,cmd === "end");
    } else if (cmd === "reset") {
      document.querySelector("#announcer").textContent = "已开始新任期。";
    }
  } catch {
    errorDialog("请检查设备剩余空间，再重新读取本机存档。");
  } finally {
    busy = false; lockActions(false);
    // Rebuild controls from current domain state after the write lock.
    render();
  }
}
async function refresh(force=false) {
  if (busy) return;
  const generation = ++refreshGeneration;
  try {
    const latest = await openOffice();
    if (generation !== refreshGeneration || busy) return;
    if (!force && office?.revision === latest.revision) return;
    const hadOffice = Boolean(office);
    office = latest; selected = ""; page.key = ""; trail.key = ""; cursors = [Infinity];
    if (hadOffice) {
      if (!layer.hidden) closeModal(false);
      if (route.row) { route = {tab:"archive"}; storeRoute("replace"); }
    }
    render();
  } catch {
    if (generation !== refreshGeneration) return;
    if (office) errorDialog("暂时无法打开本机存档。请重新读取，再继续办公。");
    else main.innerHTML = `<div class="section paper"><h2>无法打开本机存档</h2><p>请检查手机剩余空间，并允许此网站使用本机存储。</p><div class="controls">${elementButton("重新读取","retry","","primary")}</div></div>`;
  }
}
document.addEventListener("click", event => {
  const button = event.target.closest("button[data-command]");
  if (!button || button.disabled || busy) return;
  const {command:cmd,value} = button.dataset;
  if (!office && !["retry","manual","dismiss"].includes(cmd)) return;
  if (!layer.hidden && !layer.contains(button)) return;
  if (cmd === "nav") go({tab:value});
  else if (cmd === "manual") manual();
  else if (cmd === "dismiss") closeModal();
  else if (cmd === "back") back();
  else if (cmd === "file") go({tab:route.tab,fileId:Number(value),child:true},"push");
  else if (cmd === "record") {
    const row = page.rows.find(r => String(r.serial) === value);
    if (row) go({tab:"archive",row,child:true},"push");
  } else if (cmd === "choose") {
    selected = value; render();
    // Keep keyboard focus on the chosen option after this piece of paper is redrawn.
    main.querySelector('[data-command="choose"][aria-pressed="true"]')?.focus({preventScroll:true});
  } else if (cmd === "shelf") { shelf = value; cursors = [Infinity]; page.key = ""; render(); }
  else if (cmd === "inbox-filter") { inboxFilter = value; render(); }
  else if (cmd === "next" && page.hasMore && page.rows.length) { cursors.push(page.rows[page.rows.length-1].serial); render(); focusMain(); }
  else if (cmd === "prev" && cursors.length>1) { cursors.pop(); render(); focusMain(); }
  else if (cmd === "page-retry") { page.key = ""; render(); }
  else if (cmd === "trail-retry") { trail.key = ""; render(); }
  else if (cmd === "end-confirm") confirmEnd();
  else if (cmd === "reset-confirm") confirmReset();
  else if (["sign","end","reset"].includes(cmd)) void mutate(cmd);
  else if (cmd === "retry") { if (!layer.hidden) closeModal(false); void refresh(true); }
});
main.addEventListener("change",e => {
  if (e.target.dataset.select === "sort") sort = e.target.value;
  else if (e.target.dataset.select === "category") category = e.target.value;
  else return;
  render();
});
layer.addEventListener("click",e => { if (e.target === layer && !busy) closeModal(); });
layer.addEventListener("keydown",e => {
  if (e.key === "Escape" && !busy) { e.preventDefault(); closeModal(); }
  if (e.key !== "Tab") return;
  const items = [...layer.querySelectorAll('button:not([disabled]), a[href], [tabindex="0"]')];
  if (!items.length) return;
  const first = items[0], last = items[items.length-1];
  if (e.shiftKey && (document.activeElement === first || document.activeElement === layer.querySelector(".dialog-frame"))) {
    e.preventDefault(); last.focus();
  } else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
});
window.addEventListener("popstate",() => {
  if (!layer.hidden) closeModal(false);
  selected = ""; route = savedRoute(); if (office) { render(); focusMain(); }
});
window.addEventListener("office-updated",() => void refresh());
window.addEventListener("pageshow",e => { if (e.persisted) void refresh(); });
document.addEventListener("visibilitychange",() => { if (!document.hidden) void refresh(); });
route = savedRoute();
void refresh(true);
