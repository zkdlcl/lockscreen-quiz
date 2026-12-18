"use strict"

const assert = require("assert")
const fs = require("fs")
const os = require("os")
const path = require("path")
const vm = require("vm")
const Module = require("module")
const { spawnSync } = require("child_process")

const root = path.join(__dirname, "..", "..")
const srcPath = path.join(__dirname, "..", "LockscreenQuiz.js")
const src = fs.readFileSync(srcPath, "utf8")

function syntaxCheck(filePath) {
  const result = spawnSync(process.execPath, ["--check", filePath], { encoding: "utf8" })
  if (result.status !== 0) {
    console.error(result.stderr || result.stdout)
    throw new Error("node --check failed: " + filePath)
  }
}

function syntaxCheckSource(name, code) {
  const file = path.join(os.tmpdir(), name)
  fs.writeFileSync(file, code)
  syntaxCheck(file)
}

assert.ok(
  src.startsWith("// Variables used by Scriptable.\n// icon-color: deep-blue;\n// icon-glyph: graduation-cap;\n"),
  "Scriptable icon metadata must stay at the top"
)

syntaxCheckSource(
  "lockscreen-quiz-syntax.js",
  "async function __syntax(){\n" + src + "\n}\n"
)

assert.ok(src.includes("function isNodeRuntime()"), "Node detection must live in the script")
assert.ok(/await main\(\)/.test(src), "Scriptable must call main")
assert.ok(
  !/typeof module\s*!==\s*["']undefined["']/.test(src),
  "do not treat Scriptable's global module as Node"
)
assert.ok(
  /if\s*\(\s*isNodeRuntime\(\)\s*\)\s*\{[\s\S]*module\.exports\s*=\s*api[\s\S]*\}\s*else\s*\{[\s\S]*await main\(\)/.test(src),
  "export only on Node and always await main() otherwise"
)
const stripped = src.replace(/if\s*\(\s*isNodeRuntime\(\)\)[\s\S]*$/, "module.exports = api\n")
assert.ok(stripped.includes("function isNodeRuntime()"))
assert.ok(!/(^|\n)\s*await main\(/.test(stripped), "test load must not keep top-level await")
const loaded = new Module(srcPath)
loaded.filename = srcPath
loaded.paths = Module._nodeModulePaths(path.dirname(srcPath))
loaded._compile(stripped, srcPath)
const api = loaded.exports

assert.strictEqual(
  api.BANK_URL,
  "https://raw.githubusercontent.com/zkdlcl/lockscreen-quiz/main/app/src/main/assets/questions.json"
)
assert.strictEqual(
  api.EXTRA_BANK_URL,
  "https://raw.githubusercontent.com/zkdlcl/regulation-study-app/main/site/data/export/lockscreen-quiz.json"
)
assert.strictEqual(api.BANK_MAX_AGE_MS, 6 * 60 * 60 * 1000)
assert.deepStrictEqual(api.REFRESH_CHOICES, [15, 30, 60, 120, 360])
assert.strictEqual(api.blankState().refreshMinutes, 15)
assert.strictEqual(api.clampRefresh(undefined), 15)
assert.strictEqual(api.clampRefresh(10), 15)
assert.strictEqual(api.clampRefresh(30), 30)

assert.strictEqual(api.isNodeRuntime(), true)
const detect = "(" + api.isNodeRuntime.toString() + ")()"
assert.strictEqual(vm.runInNewContext(detect, { module: { exports: {} } }), false)
assert.strictEqual(vm.runInNewContext(detect, { module: { exports: {} }, process: {} }), false)
assert.strictEqual(vm.runInNewContext(detect, { module: { exports: {} }, process: { versions: {} } }), false)
assert.strictEqual(
  vm.runInNewContext(detect, { module: { exports: {} }, process: { versions: { node: "22.23.5" } } }),
  true
)
assert.strictEqual(api.errorText(new Error("불러오기 실패")).indexOf("불러오기 실패") >= 0, true)

syntaxCheckSource("lockscreen-quiz-page.js", api.pageScript())
assert.ok(api.pageScript().includes("function questionWeight"))
assert.ok(api.pageScript().includes("function positiveCount"))
assert.ok(!api.pageScript().includes("</script"))
const pageDeps = api.pageDependencies(["pickWeighted", "nextQuestion", "exportSnapshot", "answerQuestion", "toggleBookmark"])
assert.ok(pageDeps.indexOf("poolIndex") >= 0, "pickWeighted's poolIndex helper must be injected")
assert.ok(pageDeps.indexOf("poolIndex") < pageDeps.indexOf("pickWeighted"))
assert.ok(api.pageScript().includes("function poolIndex"))

function question(partial) {
  return Object.assign({
    id: 1,
    question: "문제",
    options: ["가", "나", "다", "라"],
    answer: 0,
    explanation: "",
    subject: "국제인도법",
    source: "",
    core: false
  }, partial)
}

assert.strictEqual(api.questionWeight(false, true, 0, 0), 50)
assert.strictEqual(api.questionWeight(false, false, 0, 0), 10)
assert.strictEqual(api.questionWeight(true, false, 0, 0), 20)
assert.strictEqual(api.questionWeight(true, true, 0, 0), 60)
assert.strictEqual(api.questionWeight(false, false, 1, 0), 40)
assert.strictEqual(api.questionWeight(false, false, 0, 1), 5)
assert.strictEqual(api.questionWeight(false, false, 0, 2), 2)
assert.strictEqual(api.questionWeight(true, false, 0, 40), 1)
assert.strictEqual(api.questionWeight(false, false, -3, 0), 10)
assert.ok(api.questionWeight(false, true, 0, 0) > api.questionWeight(false, false, 0, 0))
assert.ok(api.questionWeight(false, false, 0, 0) > api.questionWeight(false, false, 0, 2))
const legacy = { solved_5: 3, wrong_5: 1 }
assert.strictEqual(api.questionStats(legacy, 5).seen, 3)
assert.strictEqual(api.weightOf(question({ id: 5, core: false }), legacy), 40)

const state = api.blankState()
api.recordResult(state, 7, false)
assert.strictEqual(state.wrong_7, 1)
assert.strictEqual(state.solved_7, 1)
api.recordResult(state, 7, false)
assert.strictEqual(state.wrong_7, 2)
assert.strictEqual(state.solved_7, 2)
api.recordResult(state, 7, true)
assert.strictEqual(state.wrong_7, 1)
assert.strictEqual(state.solved_7, 3)
api.recordResult(state, 7, true)
assert.strictEqual(state.wrong_7, undefined)
assert.strictEqual(api.wrongCount(state, 7), 0)
assert.strictEqual(state.solved_7, 4)
api.recordResult(state, 7, true)
assert.strictEqual(api.wrongCount(state, 7), 0)
assert.strictEqual(state.solved_7, 5)

const A = question({ id: 1, core: false })
const B = question({ id: 2, core: true })
const C = question({ id: 3, core: false })
const qs = [A, B, C]
const weighted = {
  solved_1: 1, seen_1: 1,
  solved_2: 1, seen_2: 1,
  solved_3: 1, seen_3: 1,
  wrong_3: 2
}
assert.strictEqual(api.weightOf(A, weighted) + api.weightOf(B, weighted) + api.weightOf(C, weighted), 100)

function seqRng(values) {
  let i = 0
  return () => values[i++]
}

assert.strictEqual(api.pickWeighted(qs, weighted, null, seqRng([0])).id, 1)
assert.strictEqual(api.pickWeighted(qs, weighted, null, seqRng([0.1])).id, 2)
assert.strictEqual(api.pickWeighted(qs, weighted, null, seqRng([0.2])).id, 2)
assert.strictEqual(api.pickWeighted(qs, weighted, null, seqRng([0.3])).id, 3)
assert.strictEqual(api.pickWeighted(qs, weighted, null, seqRng([0.99])).id, 3)
assert.strictEqual(api.pickWeighted(qs, weighted, 1, seqRng([0, 0.5])).id, 3)

let avoidCalls = 0
assert.strictEqual(api.pickWeighted(qs, weighted, 1, () => { avoidCalls++; return 0 }).id, 1)
assert.strictEqual(avoidCalls, 11)

let singleCalls = 0
assert.strictEqual(api.pickWeighted([A], weighted, A.id, () => { singleCalls++; return 0 }).id, 1)
assert.strictEqual(singleCalls, 0)
assert.strictEqual(api.pickWeighted([], weighted, null, () => 0), null)

function mulberry32(seed) {
  let a = seed >>> 0
  return function () {
    a |= 0
    a = (a + 0x6D2B79F5) | 0
    let t = Math.imul(a ^ (a >>> 15), 1 | a)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

const counts = { 1: 0, 2: 0, 3: 0 }
const rng = mulberry32(1)
for (let i = 0; i < 10000; i++) counts[api.pickWeighted(qs, weighted, null, rng).id]++
assert.ok(Math.abs(counts[1] - 1000) < 400, "weight 1 share " + counts[1])
assert.ok(Math.abs(counts[2] - 2000) < 400, "weight 2 share " + counts[2])
assert.ok(Math.abs(counts[3] - 7000) < 500, "weight 7 share " + counts[3])

const all = [question({ id: 10, subject: "규약" }), question({ id: 11, subject: "정관", core: true })]
const wrongState = Object.assign(api.blankState(), { source: "wrong", wrong_10: 1 })
assert.deepStrictEqual(api.filterPool(all, wrongState).map(q => q.id), [10])
assert.deepStrictEqual(api.filterPool(all, Object.assign(api.blankState(), { source: "wrong" })).map(q => q.id), [10, 11])
assert.deepStrictEqual(
  api.filterPool(all, Object.assign(api.blankState(), { source: "subject", subject: "정관" })).map(q => q.id),
  [11]
)
assert.deepStrictEqual(
  api.filterPool(all, Object.assign(api.blankState(), { source: "subject", subject: "없는과목" })).map(q => q.id),
  [10, 11]
)
const mixed = [
  question({ id: 20, bundled: true, subject: "정관" }),
  question({ id: 21, bundled: false, category: "기출", subject: "정관" }),
  question({ id: 22, bundled: false, category: "스터디", subject: "규약" })
]
assert.deepStrictEqual(
  api.filterPool(mixed, Object.assign(api.blankState(), { origin: "기출" })).map(q => q.id),
  [21]
)
assert.deepStrictEqual(
  api.filterPool(mixed, Object.assign(api.blankState(), { source: "subject", subject: "규약", origin: "기출" })).map(q => q.id),
  [22]
)

const held = Object.assign(api.blankState(), { current: 11, lastAdvancedAt: 1_000, refreshMinutes: 15, source: "all" })
const early = api.questionForWidget(all, held, 1_000 + 14 * 60 * 1000)
assert.strictEqual(early.question.id, 11)
assert.strictEqual(early.advanced, false)
const due = api.questionForWidget(all, held, 1_000 + 15 * 60 * 1000, () => 0)
assert.strictEqual(due.advanced, true)
assert.strictEqual(due.question.id, 10)
assert.strictEqual(api.isRefreshDue(api.blankState(), 50), true)
assert.strictEqual(api.nextRefreshDate(held, 1_000 + 5 * 60 * 1000).getTime(), 1_000 + 15 * 60 * 1000)

const original = Object.assign(api.blankState(), { source: "all", subject: "" })
const view = api.effectiveState(original, "wrong")
assert.strictEqual(view.source, "wrong")
assert.strictEqual(original.source, "all")
assert.strictEqual(api.parseWidgetParameter("  "), null)
assert.deepStrictEqual(api.parseWidgetParameter("전체"), { source: "all", subject: null })
assert.deepStrictEqual(api.parseWidgetParameter("오답 집중"), { source: "wrong", subject: null })
assert.deepStrictEqual(api.parseWidgetParameter("국제인도법"), { source: "subject", subject: "국제인도법" })

const session = {
  questions: [
    question({ id: 1, answer: 2, core: false }),
    question({ id: 2, answer: 0, core: true }),
    question({ id: 4, answer: 1, subject: "규약" })
  ],
  state: api.blankState(),
  current: null,
  revealed: false,
  chosenIndex: -1,
  mode: "quiz",
  rng: () => 0
}
api.showQuestionState(session, session.questions[0], "quiz")
const first = api.answerQuestion(session, 0)
assert.strictEqual(first.correct, false)
assert.strictEqual(first.recorded, true)
assert.strictEqual(session.state.wrong_1, 1)
assert.strictEqual(api.answerQuestion(session, 1).recorded, false)
session.mode = "wrong"
session.revealed = false
const again = api.nextQuestion(session)
assert.strictEqual(again.id, 1)
api.recordResult(session.state, 1, true)
assert.strictEqual(api.wrongCount(session.state, 1), 0)
session.current = session.questions[0]
assert.strictEqual(api.nextQuestion(session), null)

session.mode = "book"
session.state.bookmarks = []
assert.strictEqual(api.toggleBookmark(session.state, 4), true)
assert.strictEqual(api.toggleBookmark(session.state, 2), true)
assert.deepStrictEqual(session.state.bookmarks, [2, 4])
session.current = session.questions[1]
assert.strictEqual(api.nextQuestion(session).id, 4)
assert.strictEqual(api.nextQuestion(Object.assign({}, session, { current: session.questions[2] })).id, 2)
api.resetBookmarks(session.state)
assert.deepStrictEqual(session.state.bookmarks, [])
const streakState = api.blankState()
api.recordResult(streakState, 8, true)
api.recordResult(streakState, 8, true)
assert.strictEqual(streakState.streak_8, 2)
assert.strictEqual(streakState.correct_8, 2)
assert.strictEqual(streakState.seen_8, 2)
api.recordResult(streakState, 8, false)
assert.strictEqual(streakState.streak_8, undefined)
assert.strictEqual(streakState.wrong_8, 1)
assert.strictEqual(streakState.seen_8, 3)
assert.strictEqual(streakState.solved_8, 3)
api.resetStats(streakState)
assert.strictEqual(streakState.seen_8, undefined)
assert.strictEqual(streakState.correct_8, undefined)
assert.strictEqual(streakState.solved_8, undefined)
api.resetStats(session.state)
assert.strictEqual(session.state.solved_1, undefined)
assert.strictEqual(session.state.seen_1, undefined)

const disk = Object.assign(api.blankState(), {
  wrong_9: 4,
  solved_9: 2,
  lastAdvancedAt: 50,
  bankFetchedAt: 10,
  source: "all"
})
api.applyMessages(disk, [{
  kind: "state",
  touchAdvance: true,
  state: {
    wrong_1: 2,
    solved_1: 3,
    bookmarks: [3, 3, 1],
    source: "subject",
    subject: "규약",
    refreshMinutes: 10,
    current: 3
  }
}, { kind: "cmd", type: "refreshBank" }], 500)
assert.strictEqual(disk.wrong_9, undefined)
assert.strictEqual(disk.wrong_1, 2)
assert.strictEqual(disk.solved_1, 3)
assert.deepStrictEqual(disk.bookmarks, [1, 3])
assert.strictEqual(disk.source, "subject")
assert.strictEqual(disk.subject, "규약")
assert.strictEqual(disk.refreshMinutes, 15)
assert.strictEqual(disk.current, 3)
assert.strictEqual(disk.lastAdvancedAt, 500)
assert.strictEqual(disk.bankFetchedAt, 10)

api.mergeFromPage(disk, { kind: "state", resetAdvance: true, state: api.exportSnapshot(disk) }, 900)
assert.strictEqual(disk.lastAdvancedAt, 0)
const round = api.coerceState(JSON.parse(JSON.stringify(disk)))
assert.strictEqual(round.wrong_1, 2)
assert.strictEqual(round.source, "subject")
assert.strictEqual(round.refreshMinutes, 15)

async function checkCache() {
  const sample = [question({ id: 5, question: "Q", options: ["a", "b"], answer: 1, core: true, subject: "규약", source: "조문" })]
  let cache = null
  let fetches = 0
  const firstBank = await api.loadBank({
    inApp: false,
    now: 1_000,
    fetchJSON: async () => { fetches++; return sample },
    readCache: () => cache,
    writeCache: value => { cache = value }
  })
  assert.strictEqual(fetches, 1)
  assert.strictEqual(firstBank.fromCache, false)
  assert.strictEqual(firstBank.questions[0].core, true)
  const cached = await api.loadBank({
    inApp: false,
    now: 1_000 + 60 * 1000,
    fetchJSON: async () => { throw new Error("should not fetch") },
    readCache: () => cache,
    writeCache: () => { throw new Error("should not write") }
  })
  assert.strictEqual(cached.fromCache, true)
  assert.strictEqual(cached.questions[0].id, 5)
  const offline = await api.loadBank({
    inApp: true,
    now: 2_000,
    fetchJSON: async () => { throw new Error("offline") },
    readCache: () => cache,
    writeCache: () => {}
  })
  assert.strictEqual(offline.fromCache, true)
  assert.strictEqual(offline.error, "offline")
  const empty = await api.loadBank({
    inApp: false,
    now: 3_000,
    fetchJSON: async () => { throw new Error("down") },
    readCache: () => null,
    writeCache: () => {}
  })
  assert.deepStrictEqual(empty.questions, [])
  assert.strictEqual(empty.error, "down")
  assert.strictEqual(api.normalizeQuestions({}).length, 0)
  assert.strictEqual(api.normalizeQuestions([{ id: "x" }]).length, 0)

  const base = [{ id: 1, question: "기본", options: ["a", "b"], answer: 0, category: "기출", source: "전영민" }]
  const extra = {
    questions: [
      { id: 1, question: "덮으면 안 됨", options: ["a", "b"], answer: 1, category: "스터디" },
      { id: 9, question: "추가", options: ["a", "b"], answer: 0, category: "스터디", sourceId: "sen-1" },
      { id: 10, question: "기출", options: ["a", "b"], answer: 0, source: "2024" }
    ]
  }
  const merged = api.mergeBanks(base, extra)
  assert.deepStrictEqual(merged.map(q => q.id), [1, 9, 10])
  assert.strictEqual(merged[0].question, "기본")
  assert.strictEqual(merged[0].bundled, true)
  assert.strictEqual(api.sourceGroup(merged[0]), "기본 문제")
  assert.strictEqual(api.sourceGroup(merged[1]), "스터디")
  assert.strictEqual(api.sourceGroup(merged[2]), "기출")
  const studyByName = api.sourceGroup({ bundled: false, source: "황해민 정리", category: "" })
  assert.strictEqual(studyByName, "스터디")

  const partial = await api.loadBank({
    inApp: true,
    now: 5000,
    fetchJSON: async () => {
      const err = new Error("extra down")
      err.partialBase = base
      throw err
    },
    readCache: () => null,
    writeCache: value => { cache = value }
  })
  assert.strictEqual(partial.fromCache, false)
  assert.strictEqual(partial.error, "extra down")
  assert.strictEqual(partial.questions.length, 1)
  assert.strictEqual(partial.questions[0].bundled, true)
  const keepCache = await api.loadBank({
    inApp: true,
    now: 6000,
    fetchJSON: async () => {
      const err = new Error("extra down")
      err.partialBase = [{ id: 2, question: "다른 기본", options: ["a", "b"], answer: 0 }]
      throw err
    },
    readCache: () => cache,
    writeCache: () => { throw new Error("should keep cache") }
  })
  assert.strictEqual(keepCache.fromCache, true)
  assert.strictEqual(keepCache.questions[0].id, 1)
  const both = await api.loadBank({
    inApp: false,
    now: 7000,
    fetchJSON: async () => ({ base: base, extra: extra }),
    readCache: () => null,
    writeCache: () => {}
  })
  assert.deepStrictEqual(both.questions.map(q => q.id), [1, 9, 10])
  assert.strictEqual(both.questions[1].bundled, false)
}

const long = question({
  id: 8,
  core: true,
  subject: "국제인도법",
  source: "제3장",
  question: "[국제인도법] " + "가".repeat(80)
})
const when = new Date(0)
const inline = api.buildWidgetModel(long, "accessoryInline", { scriptName: "LockscreenQuiz", refreshAfterDate: when })
assert.strictEqual(inline.url, "scriptable:///run/LockscreenQuiz?qid=8")
assert.strictEqual(inline.lines[0].text.startsWith("★ "), true)
assert.ok(!inline.lines[0].text.includes("[국제인도법]"))
assert.strictEqual(Array.from(inline.lines[0].text).length, 24)
assert.strictEqual(inline.lines[0].lineLimit, 1)
assert.deepStrictEqual(inline.padding, [0, 0, 0, 0])

const rect = api.buildWidgetModel(long, "accessoryRectangular", { scriptName: "LockscreenQuiz", refreshAfterDate: when })
const meta = rect.lines.find(line => line.role === "meta").text
const body = rect.lines.find(line => line.role === "question")
assert.ok(meta.startsWith("★ "))
assert.ok(meta.includes("국제인도법"))
assert.ok(meta.includes("제3장"))
assert.strictEqual(body.lineLimit, 2)
assert.strictEqual(body.text, "가".repeat(80))

const plain = api.buildWidgetModel(question({ id: 4, core: false, subject: "규약", source: "제1장", question: "본문" }), "accessoryRectangular", { scriptName: "LockscreenQuiz" })
assert.ok(!plain.lines.find(line => line.role === "meta").text.includes("★"))

const circular = api.buildWidgetModel(long, "accessoryCircular", { scriptName: "내 퀴즈", refreshAfterDate: when })
assert.strictEqual(circular.lines[0].text, "#8")
assert.strictEqual(circular.lines[1].text, "★인도법")
assert.ok(circular.url.startsWith("scriptable:///run/"))
assert.ok(circular.url.endsWith("?qid=8"))
assert.ok(!circular.url.includes(" "))
assert.strictEqual(api.shortSubject("직원운영규정", false), "규정")
assert.strictEqual(api.shortSubject("가나다라마", false), "가나다라")
assert.strictEqual(api.shortSubject("", false), "퀴즈")

function mockWidget() {
  function pushText(list, text) {
    const node = {
      text: text,
      font: null,
      textColor: null,
      textOpacity: null,
      lineLimit: null,
      minimumScaleFactor: null,
      align: "left",
      leftAlignText() { this.align = "left" },
      centerAlignText() { this.align = "center" },
      rightAlignText() { this.align = "right" }
    }
    list.push(node)
    return node
  }
  return {
    texts: [],
    stacks: [],
    spacers: 0,
    url: null,
    refreshAfterDate: null,
    padding: null,
    backgroundColor: null,
    spacing: null,
    setPadding(a, b, c, d) { this.padding = [a, b, c, d] },
    addSpacer() { this.spacers += 1 },
    addText(text) { return pushText(this.texts, text) },
    addStack() {
      const stack = {
        texts: [],
        spacing: 0,
        layoutVertically() {},
        layoutHorizontally() {},
        centerAlignContent() {},
        addSpacer() {},
        addText(text) { return pushText(stack.texts, text) }
      }
      this.stacks.push(stack)
      return stack
    }
  }
}

global.Font = {
  boldSystemFont: size => ({ name: "bold", size: size }),
  semiboldSystemFont: size => ({ name: "semibold", size: size }),
  mediumSystemFont: size => ({ name: "medium", size: size }),
  systemFont: size => ({ name: "regular", size: size })
}
function Color(hex, alpha) {
  this.hex = hex
  this.alpha = alpha
}
Color.white = () => new Color("#FFFFFF", 1)
global.Color = Color

const families = ["accessoryInline", "accessoryRectangular", "accessoryCircular", "small", "medium", "large", "extraLarge"]
for (const family of families) {
  const model = api.buildWidgetModel(long, family, { scriptName: "LockscreenQuiz", refreshAfterDate: when })
  const widget = mockWidget()
  api.renderWidget(widget, model)
  assert.strictEqual(widget.url, model.url)
  assert.strictEqual(widget.refreshAfterDate, when)
  const nodes = family === "accessoryCircular" ? widget.stacks[0].texts : widget.texts
  assert.ok(nodes.length >= 1, family)
  if (model.accessory) {
    assert.strictEqual(widget.backgroundColor.alpha, 0)
    nodes.forEach(node => assert.strictEqual(node.textColor, null, family))
  } else {
    assert.strictEqual(widget.backgroundColor.hex, "#1C1C1E")
    assert.ok(nodes.some(node => node.textColor && node.textColor.hex === "#FFFFFF"))
    assert.deepStrictEqual(widget.padding, [12, 12, 12, 12])
  }
}

const small = mockWidget()
api.renderWidget(small, api.buildWidgetModel(long, "small", { scriptName: "LockscreenQuiz", refreshAfterDate: when }))
assert.ok(small.texts.some(node => node.text === "제3장"))

const emptyWidget = mockWidget()
api.renderWidget(emptyWidget, api.buildWidgetModel(null, "accessoryRectangular", { scriptName: "LockscreenQuiz", refreshAfterDate: when }))
assert.strictEqual(emptyWidget.url, "scriptable:///run/LockscreenQuiz")
assert.ok(emptyWidget.texts.some(node => node.text.includes("실행")))

assert.ok(api.pageScript().includes("quizbridge://msg?n="))
assert.ok(api.pageScript().includes("pagehide"))
assert.ok(!api.pageScript().includes("__poke"))
assert.ok(!src.includes("ARM_JS"))
assert.ok(!src.includes("while (!closed)"))

const bridgeState = api.blankState()
const bridgeWrites = []
const bridgeIO = {
  writeState(value) { bridgeWrites.push(JSON.parse(JSON.stringify(value))) }
}
assert.strictEqual(api.isBridgeURL("https://example.com"), false)
assert.strictEqual(api.isBridgeURL("quizbridge://msg?n=1&d=%5B%5D"), true)
assert.strictEqual(api.handleBridgeRequest(null, bridgeState, bridgeIO, { url: "about:blank" }, 1), true)
assert.strictEqual(api.handleBridgeRequest(null, bridgeState, bridgeIO, { url: "https://example.com/questions.json" }, 1), true)
assert.strictEqual(bridgeWrites.length, 0)
const bridgeBatch = [{
  kind: "state",
  touchAdvance: true,
  state: {
    wrong_3: 2,
    solved_3: 1,
    bookmarks: [3, 3],
    source: "subject",
    subject: "규약",
    refreshMinutes: 10,
    current: 3
  }
}]
const bridgeReq = { url: api.bridgeURL(bridgeBatch, 9) }
assert.deepStrictEqual(api.messagesFromBridgeURL(bridgeReq.url), bridgeBatch)
assert.strictEqual(api.handleBridgeRequest(null, bridgeState, bridgeIO, bridgeReq, 1234), false)
assert.strictEqual(bridgeState.wrong_3, 2)
assert.strictEqual(bridgeState.solved_3, 1)
assert.deepStrictEqual(bridgeState.bookmarks, [3])
assert.strictEqual(bridgeState.source, "subject")
assert.strictEqual(bridgeState.subject, "규약")
assert.strictEqual(bridgeState.refreshMinutes, 15)
assert.strictEqual(bridgeState.current, 3)
assert.strictEqual(bridgeState.lastAdvancedAt, 1234)
assert.strictEqual(bridgeWrites.length, 1)
assert.strictEqual(bridgeWrites[0].wrong_3, 2)
assert.strictEqual(api.handleBridgeRequest(null, bridgeState, bridgeIO, { url: "quizbridge://msg?d=%E0%A4%A" }, 1), false)

async function checkBridgeRefresh() {
  const state = api.blankState()
  const io = { writeState() {} }
  let evaluated = null
  const wv = {
    evaluateJavaScript(code) {
      evaluated = code
      return Promise.resolve(null)
    }
  }
  let loadReturned = false
  const ret = api.handleBridgeRequest(wv, state, io, {
    url: api.bridgeURL([{ kind: "cmd", type: "refreshBank" }], 7)
  }, 10, () => new Promise(resolve => {
    setTimeout(() => {
      loadReturned = true
      resolve({ questions: [], fetchedAt: 44, error: "offline" })
    }, 20)
  }))
  assert.strictEqual(ret, false)
  assert.strictEqual(loadReturned, false)
  assert.strictEqual(evaluated, null)
  await new Promise(resolve => setTimeout(resolve, 40))
  assert.strictEqual(loadReturned, true)
  assert.ok(evaluated && evaluated.indexOf("window.__applyBank") === 0)
  assert.ok(evaluated.indexOf("offline") >= 0)
  assert.strictEqual(state.bankFetchedAt, 44)
}

const html = api.buildHTML({
  questions: [question({
    id: 1,
    question: "<script>alert(1)</script>",
    explanation: "해설 <b>강조</b>",
    subject: "규약"
  })],
  state: Object.assign(api.blankState(), { wrong_1: 2, current: 1 }),
  openId: 1,
  subjects: ["규약"],
  fetchedAt: 0,
  fromCache: true,
  bankError: "offline",
  refreshChoices: api.REFRESH_CHOICES
})
assert.ok(html.includes("<!DOCTYPE html>"))
assert.ok(!html.includes("<script>alert"))
assert.ok(html.includes("\\u003cscript"))
const bootStart = html.indexOf("window.BOOT=") + "window.BOOT=".length
const bootEnd = html.indexOf(";</script>")
const boot = JSON.parse(html.slice(bootStart, bootEnd))
assert.strictEqual(boot.questions[0].question, "<script>alert(1)</script>")
assert.strictEqual(boot.questions[0].explanation, "해설 <b>강조</b>")
assert.strictEqual(boot.openId, 1)
assert.strictEqual(boot.state.wrong_1, 2)
assert.ok(html.includes("오답노트"))
assert.ok(html.includes("prefers-color-scheme: dark"))

const bankPath = path.join(root, "app", "src", "main", "assets", "questions.json")
const rawBank = JSON.parse(fs.readFileSync(bankPath, "utf8"))
const bank = api.normalizeQuestions(rawBank)
assert.strictEqual(bank.length, rawBank.length)
assert.ok(bank.length > 0)
const removedRevisionIds = [81, 82, 84, 86, 87, 88, 89, 90, 91, 92]
const bankIds = {}
bank.forEach(item => { bankIds[item.id] = true })
removedRevisionIds.forEach(id => {
  assert.ok(!bankIds[id], "revision-year question " + id + " must stay out of the quiz")
})
const bannedRevisionPhrases = [
  "전문개정된 연도",
  "가장 최근 개정된 연도",
  "법률 제3988호",
  "법률 제25호",
  "법률 제21065호",
  "제정·시행된 연도",
  "기금관리 시행규칙"
]
bank.forEach(item => {
  bannedRevisionPhrases.forEach(phrase => {
    assert.ok(item.question.indexOf(phrase) < 0, item.id + " still asks: " + phrase)
  })
})
let weightSum = 0
let coreCount = 0
bank.forEach(item => {
  const weight = api.weightOf(item, api.blankState())
  assert.strictEqual(weight, item.core ? 60 : 50)
  if (item.core) coreCount++
  weightSum += weight
  assert.ok(api.wrongCount({}, item.id) === 0)
})
assert.ok(coreCount > 0)
assert.strictEqual(weightSum, bank.length * 50 + coreCount * 10)
assert.ok(api.uniqueSubjects(bank).indexOf("국제인도법") >= 0)
const firstPick = api.pickWeighted(bank, api.blankState(), null, () => 0)
assert.strictEqual(firstPick.id, bank[0].id)
const pickedIds = {}
const bias = {}
bias["wrong_" + bank[0].id] = 2
bias["solved_" + bank[0].id] = 1
bias["seen_" + bank[0].id] = 1
for (let i = 0; i < 300; i++) {
  const picked = api.pickWeighted(bank, bias, null, Math.random)
  assert.ok(bank.some(item => item.id === picked.id))
  pickedIds[picked.id] = true
}
assert.ok(Object.keys(pickedIds).length > 1)

function decodeDump(text) {
  return String(text || "")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, "\"")
    .replace(/&#39;/g, "'")
    .replace(/&amp;/g, "&")
}

function runPageInChrome(html) {
  const driver = `<script>
(function () {
  window.__probeErrors = window.__probeErrors || [];
  var prevOnError = window.onerror;
  window.onerror = function (message, source, line, column) {
    window.__probeErrors.push(String(message) + " @" + line);
    if (typeof prevOnError === "function") return prevOnError.apply(this, arguments);
  };
  function viewText() {
    var node = document.getElementById("view");
    return node ? String(node.textContent || "").replace(/\\s+/g, " ").trim() : "";
  }
  function clickTab(name) {
    var buttons = document.querySelectorAll("nav button");
    for (var i = 0; i < buttons.length; i++) {
      if (buttons[i].getAttribute("data-tab") === name) buttons[i].click();
    }
  }
  var bootBanner = document.getElementById("net");
  var bootError = bootBanner && !bootBanner.hidden ? bootBanner.textContent : "";
  var steps = [];
  function snap(name) {
    var text = viewText();
    steps.push({
      name: name,
      length: text.length,
      sample: text.replace(/[<>&]/g, "").slice(0, 180)
    });
  }
  try {
    snap("quiz");
    var current = session.current;
    var wrongIndex = 0;
    if (current && current.options) {
      for (var i = 0; i < current.options.length; i++) {
        if (i !== current.answer) { wrongIndex = i; break; }
      }
    }
    var optionButtons = document.querySelectorAll("#view .opt");
    if (!optionButtons.length) throw new Error("no choices");
    optionButtons[wrongIndex].click();
    snap("answered");
    clickTab("wrong");
    snap("wrong");
    clickTab("book");
    snap("book");
    clickTab("settings");
    snap("settings");
  } catch (err) {
    window.__probeErrors.push(String(err && err.message || err));
  }
  var banner = document.getElementById("net");
  var bannerText = banner && !banner.hidden ? banner.textContent : "";
  var probe = document.createElement("pre");
  probe.id = "probe";
  probe.textContent = JSON.stringify({
    bootError: bootError,
    banner: bannerText,
    errors: window.__probeErrors,
    steps: steps
  });
  document.body.appendChild(probe);
})();
</script>`
  const file = path.join(os.tmpdir(), "lockscreen-quiz-chrome.html")
  const page = html.replace("</body>", driver + "\n</body>")
  fs.writeFileSync(file, page)
  const chrome = fs.existsSync("/usr/bin/google-chrome") ? "/usr/bin/google-chrome" : "google-chrome"
  const result = spawnSync(chrome, [
    "--headless=new",
    "--disable-gpu",
    "--no-sandbox",
    "--disable-dev-shm-usage",
    "--virtual-time-budget=8000",
    "--dump-dom",
    "file://" + file
  ], { encoding: "utf8", timeout: 30000, maxBuffer: 8 * 1024 * 1024 })
  if (result.error) throw result.error
  if (result.status !== 0) {
    throw new Error("chrome exit " + result.status + "\n" + (result.stderr || "") + "\n" + (result.stdout || "").slice(0, 500))
  }
  const dom = result.stdout || ""
  const match = dom.match(/<pre id="probe">([\s\S]*?)<\/pre>/)
  if (!match) {
    throw new Error("chrome dump has no probe\n" + (result.stderr || "").slice(0, 800) + "\n" + dom.slice(0, 800))
  }
  return JSON.parse(decodeDump(match[1]))
}

const liveHtml = api.buildHTML({
  questions: bank,
  state: api.exportSnapshot(api.blankState()),
  openId: null,
  subjects: api.uniqueSubjects(bank),
  fetchedAt: Date.now(),
  fromCache: false,
  bankError: "",
  refreshChoices: api.REFRESH_CHOICES
})
assert.ok(liveHtml.includes("window.onerror"))
const live = runPageInChrome(liveHtml)
assert.deepStrictEqual(live.errors, [], JSON.stringify(live))
assert.strictEqual(live.bootError, "", JSON.stringify(live))
assert.strictEqual(live.banner, "", JSON.stringify(live))
function stepNamed(name) {
  const found = live.steps.filter(step => step.name === name)[0]
  assert.ok(found, "missing step " + name + " " + JSON.stringify(live))
  assert.ok(found.length > 20, name + " view is blank: " + JSON.stringify(found))
  return found
}
const quizStep = stepNamed("quiz")
assert.ok(quizStep.sample.indexOf("다음 문제") >= 0, quizStep.sample)
const answered = stepNamed("answered")
assert.ok(answered.sample.indexOf("오답입니다") >= 0, answered.sample)
const wrongStep = stepNamed("wrong")
assert.ok(wrongStep.sample.indexOf("오답노트") >= 0, wrongStep.sample)
const bookStep = stepNamed("book")
assert.ok(bookStep.sample.indexOf("북마크") >= 0, bookStep.sample)
const settingsStep = stepNamed("settings")
assert.ok(settingsStep.sample.indexOf("새로고침") >= 0, settingsStep.sample)

checkCache().then(() => checkBridgeRefresh()).then(() => {
  console.log("smoke ok (" + bank.length + " questions, core " + coreCount + ")")
}).catch(err => {
  console.error(err)
  process.exit(1)
})
