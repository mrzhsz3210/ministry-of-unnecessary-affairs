import test from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { start, advance, decide, allowed, template, preview, catalog } from "../docs/engine.js";

function canonical(value) {
  if (Array.isArray(value)) return value.map(canonical);
  if (value === null || typeof value !== "object") return value;
  return Object.fromEntries(Object.keys(value).sort().map(key => [key, canonical(value[key])]));
}

test("all receipts and state changes match the Android 0.1.0 JVM across four seeded terms", () => {
  // Golden transcript from Game.start / Game.decide / Game.advance in the shipped JVM
  // implementation, with Long RNG cursors rendered as decimal strings. Includes paper
  // text, balances, legal actions, returned files, hidden events and random draws.
  const hash = createHash("sha256");
  let count = 0;
  function record(t) {
    hash.update(JSON.stringify(canonical(t)) + "\n");
    count++;
    return t.state;
  }
  for (const seed of ["0", "17", "-9223372036854775808", "9223372036854775807"]) {
    let state = record(start(seed));
    for (let day = 1; day <= 35; day++) {
      for (const file of state.active) {
        const index = file.id + day;
        const options = allowed(file);
        if (!options.length || index % 5 === 0 || index % 3 === 0) continue;
        const action = options[(file.id + day * 5) % options.length];
        state = record(decide(state, file.id, action));
      }
      state = record(advance(state));
    }
  }
  assert.equal(count, 1025);
  assert.equal(hash.digest("hex"), "cfec805a868470d55d860b008a474fcd38d2506a5e4fc9601df4ecc9e97eb948");
});

test("all four signatures obey return dates, original supplements and finality", () => {
  let state = start(78).state;
  const [first, second] = state.active;
  for (const action of ["DEFER", "SUPPLEMENT"]) {
    const before = state;
    const receipt = decide(state, first.id, action);
    assert.deepEqual(receipt.entries[0].delta, preview(before, before.active.find(f => f.id === first.id), action));
    state = receipt.state;
    assert.equal(decide(state, first.id, action), null);
    if (action === "SUPPLEMENT") {
      state = advance(state).state;
      assert.equal(decide(state, first.id, "APPROVE"), null);
    }
    const returned = advance(state);
    assert.ok(returned.entries.some(e => e.kind === "RETURN" && e.caseId === first.id));
    if (action === "SUPPLEMENT") assert.ok(returned.entries.some(e => e.body === template(first).supplement));
    state = returned.state;
    assert.equal(decide(state, first.id, action), null);
  }
  state = decide(state, first.id, "APPROVE").state;
  assert.equal(decide(state, first.id, "REJECT"), null);
  state = decide(state, second.id, "REJECT").state;
  assert.equal(state.closedTotal, 2);
  assert.deepEqual(advance(JSON.parse(JSON.stringify(state))), advance(state));
});

test("an idle or actively managed term can run indefinitely and reveals only one sealed record", () => {
  const seenCases = new Set();
  const seenEvents = new Set();
  let hidden = 0;
  let state = start(1).state;
  for (let d = 0; d < 1000; d++) {
    if (d >= 10 && d <= 15) {
      for (const file of state.active) state = decide(state, file.id, "APPROVE").state;
    }
    const t = advance(state);
    hidden += t.entries.filter(entry => entry.kind === "SECRET").length;
    for (const entry of t.entries) if (entry.kind === "EVENT") seenEvents.add(entry.title);
    state = t.state;
    const newFiles = state.active.filter(file => file.filedDay === state.day);
    assert.ok(newFiles.length >= 3 && newFiles.length <= 5);
    assert.ok(state.active.length <= 35);
    assert.equal(new Set(newFiles.map(file => file.templateKey)).size, newFiles.length);
    for (const file of newFiles) seenCases.add(file.templateKey);
  }
  assert.equal(hidden, 1);
  assert.equal(state.day, 1001);
  assert.equal(catalog.length, 40);
  assert.equal(seenCases.size, catalog.length);
  assert.equal(seenEvents.size, 8);
});
