// Variables used by Scriptable.
// icon-color: deep-blue;
// icon-glyph: graduation-cap;

// 승진고시 잠금화면 퀴즈.
// Scriptable에 이 파일 하나만 넣으면 잠금화면 위젯과 앱 안 퀴즈가 동작한다.
// 설치 절차는 scriptable/README.md 에 있다.
//
// 출제 가중치는 Android QuestionWeight.weight 와 같다. 10배 정수다.
//   base = core ? 20 : 10
//   한 번도 안 푼 문제(seen 0 이고 solved 0)는 +40
//   남은 오답 1개당 +30
//   연속 정답 1회마다 합을 2로 나눈다(>>>). 결과는 최소 1.
//   예: 안 푼 비핵심 50, 푼 비핵심 10, 오답 1개 40, 연속 1회 5.
// 틀리면 연속 정답은 0, 오답 +1. 맞히면 연속 +1, 정답 +1, 오답은 1 줄어 0 미만이 되지 않는다.
// seen 과 solved 는 답을 기록할 때마다 1 증가한다.
// 예전 상태 파일의 wrong_<id>, solved_<id> 는 그대로 읽는다. solved 가 있으면 안 푼 문제로 치지 않는다.
// 문제 은행은 기본(questions.json)과 추가(lockscreen-quiz.json)를 id 로 합친다.
// 추가 은행을 받지 못하면 기본 은행이나 저장본으로 계속한다.
// 위젯 범위(전체 / 오답 집중 / 과목, 출처)가 비면 더 넓은 범위로 돌아간다.

const BANK_URL = "https://raw.githubusercontent.com/zkdlcl/lockscreen-quiz/main/app/src/main/assets/questions.json"
const EXTRA_BANK_URL = "https://raw.githubusercontent.com/zkdlcl/regulation-study-app/main/site/data/export/lockscreen-quiz.json"
const BANK_MAX_AGE_MS = 6 * 60 * 60 * 1000
const REFRESH_CHOICES = [15, 30, 60, 120, 360]
const BANK_FILE = "lockscreen-quiz-bank.json"
const STATE_FILE = "lockscreen-quiz-state.json"
const BRIDGE_SCHEME = "quizbridge://"

function blankState() {
  return {
    bookmarks: [],
    current: null,
    source: "all",
    origin: "all",
    subject: "",
    refreshMinutes: 15,
    lastAdvancedAt: 0,
    bankFetchedAt: 0
  }
}

function clampRefresh(minutes) {
  const n = parseInt(minutes, 10)
  if (!(n >= 15)) return 15
  if (n > 24 * 60) return 24 * 60
  return n
}

function refreshMs(state) {
  return clampRefresh(state && state.refreshMinutes) * 60 * 1000
}

function wrongCount(state, id) {
  if (!state) return 0
  const n = state["wrong_" + id]
  if (typeof n !== "number" || !(n > 0)) return 0
  return n
}

function positiveCount(value) {
  if (typeof value !== "number" || !(value > 0)) return 0
  return Math.floor(value)
}

function isStatKey(key) {
  return key.indexOf("wrong_") === 0 || key.indexOf("solved_") === 0 ||
    key.indexOf("seen_") === 0 || key.indexOf("correct_") === 0 ||
    key.indexOf("streak_") === 0
}

function questionStats(state, id) {
  const bag = state || {}
  const answered = positiveCount(bag["solved_" + id])
  const seenKey = "seen_" + id
  const seen = typeof bag[seenKey] === "number" ? Math.max(0, Math.floor(bag[seenKey])) : answered
  return {
    seen: seen,
    correct: positiveCount(bag["correct_" + id]),
    wrong: wrongCount(bag, id),
    streak: positiveCount(bag["streak_" + id]),
    answered: answered
  }
}

function questionWeight(core, unseen, wrong, streak) {
  // Android QuestionWeight.weight. ushr 와 같이 31 이상이면 0으로 본 뒤 최소 1.
  const base = core ? 20 : 10
  const misses = wrong > 0 ? Math.floor(wrong) : 0
  const raw = base + (unseen ? 40 : 0) + misses * 30
  const shift = streak > 0 ? Math.floor(streak) : 0
  const decayed = shift >= 31 ? 0 : (raw >>> shift)
  return decayed > 0 ? decayed : 1
}

function weightOf(question, state) {
  const stats = questionStats(state, question && question.id)
  const unseen = stats.seen <= 0 && stats.answered <= 0
  return questionWeight(!!(question && question.core), unseen, stats.wrong, stats.streak)
}

function recordResult(state, id, isCorrect) {
  const stats = questionStats(state, id)
  const wrong = isCorrect ? Math.max(0, stats.wrong - 1) : stats.wrong + 1
  const streak = isCorrect ? stats.streak + 1 : 0
  state["solved_" + id] = stats.answered + 1
  state["seen_" + id] = stats.seen + 1
  if (wrong > 0) state["wrong_" + id] = wrong
  else delete state["wrong_" + id]
  if (streak > 0) state["streak_" + id] = streak
  else delete state["streak_" + id]
  if (isCorrect) state["correct_" + id] = stats.correct + 1
  return state
}

function uniqueIds(list) {
  const seen = {}
  const out = []
  const source = list || []
  for (let i = 0; i < source.length; i++) {
    const id = parseInt(source[i], 10)
    if (!(id > 0) || seen[id]) continue
    seen[id] = true
    out.push(id)
  }
  return out
}

function uniqueSubjects(questions) {
  const seen = {}
  const out = []
  const list = questions || []
  for (let i = 0; i < list.length; i++) {
    const subject = String(list[i].subject || "").trim()
    if (!subject || seen[subject]) continue
    seen[subject] = true
    out.push(subject)
  }
  return out
}

function toggleBookmark(state, id) {
  const ids = uniqueIds(state.bookmarks)
  const has = ids.indexOf(id) >= 0
  const next = has ? ids.filter(n => n !== id) : ids.concat([id])
  state.bookmarks = next.sort((a, b) => a - b)
  return !has
}

function resetStats(state) {
  Object.keys(state).forEach(key => {
    if (isStatKey(key)) delete state[key]
  })
  return state
}

function resetBookmarks(state) {
  state.bookmarks = []
  return state
}

function poolIndex(rand, size) {
  let idx = Math.floor(rand() * size)
  if (idx >= size) idx = size - 1
  if (idx < 0) idx = 0
  return idx
}

function pickWeighted(questions, state, avoidId, rng) {
  // 문항이 하나면 그대로 낸다. 직전 문항과 같으면 최대 10번 다시 뽑는다.
  const rand = typeof rng === "function" ? rng : Math.random
  const list = questions || []
  if (!list.length) return null
  if (list.length === 1) return list[0]
  const pool = []
  for (let i = 0; i < list.length; i++) {
    const question = list[i]
    const weight = weightOf(question, state)
    for (let n = 0; n < weight; n++) pool.push(question)
  }
  if (!pool.length) return list[0]
  let chosen = pool[poolIndex(rand, pool.length)]
  let attempts = 0
  while (avoidId != null && chosen.id === avoidId && attempts < 10) {
    chosen = pool[poolIndex(rand, pool.length)]
    attempts++
  }
  return chosen
}

function looksLikeStudy(source, sourceId) {
  const blob = String(source || "") + " " + String(sourceId || "")
  if (blob.indexOf("스터디") >= 0) return true
  if (blob.indexOf("전영민") >= 0 || blob.indexOf("이재길") >= 0 || blob.indexOf("황해민") >= 0) return true
  if (blob.indexOf("sen-") >= 0) return true
  return false
}

function sourceGroup(question) {
  if (!question) return "기출"
  if (question.bundled) return "기본 문제"
  const category = String(question.category || "").trim()
  if (category === "기출" || category === "스터디") return category
  if (looksLikeStudy(question.source, question.sourceId)) return "스터디"
  return "기출"
}

function filterPool(questions, state) {
  // 위젯 범위. 오답·과목·출처가 비면 더 넓은 범위로 돌아간다.
  const list = questions || []
  const source = state && state.source
  let pool = list
  if (source === "wrong") {
    pool = list.filter(q => wrongCount(state, q.id) > 0)
  } else if (source === "subject") {
    const subject = state.subject || ""
    pool = list.filter(q => (q.subject || "") === subject)
  }
  const origin = state && state.origin
  if (origin === "기본 문제" || origin === "기출" || origin === "스터디") {
    const narrowed = pool.filter(q => sourceGroup(q) === origin)
    if (narrowed.length) pool = narrowed
  }
  if (!pool.length) return list.slice()
  return pool
}

function isRefreshDue(state, now) {
  const last = state && state.lastAdvancedAt ? Number(state.lastAdvancedAt) : 0
  if (!(last > 0)) return true
  return now - last >= refreshMs(state)
}

function nextRefreshDate(state, now) {
  const interval = refreshMs(state)
  const last = state && state.lastAdvancedAt ? Number(state.lastAdvancedAt) : 0
  if (!(last > 0)) return new Date(now + interval)
  const due = last + interval
  if (due > now) return new Date(due)
  return new Date(now + interval)
}

function parseWidgetParameter(parameter) {
  const raw = String(parameter == null ? "" : parameter).trim()
  if (!raw) return null
  const key = raw.toLowerCase()
  if (key === "all" || raw === "전체") return { source: "all", subject: null }
  if (key === "wrong" || raw === "오답" || raw === "오답집중" || raw === "오답 집중") {
    return { source: "wrong", subject: null }
  }
  return { source: "subject", subject: raw }
}

function effectiveState(state, parameter) {
  const sourceState = state || blankState()
  const view = {}
  Object.keys(sourceState).forEach(key => {
    view[key] = sourceState[key]
  })
  if (Array.isArray(sourceState.bookmarks)) view.bookmarks = sourceState.bookmarks.slice()
  const over = parseWidgetParameter(parameter)
  if (!over) return view
  view.source = over.source
  if (over.subject != null) view.subject = over.subject
  return view
}

function questionForWidget(questions, state, now, rng) {
  const list = questions || []
  if (!list.length) return { question: null, advanced: false }
  const currentState = state || blankState()
  const pool = filterPool(list, currentState)
  if (!isRefreshDue(currentState, now) && currentState.current) {
    for (let i = 0; i < list.length; i++) {
      if (list[i].id === currentState.current) return { question: list[i], advanced: false }
    }
  }
  const chosen = pickWeighted(pool, currentState, currentState.current, rng)
  return { question: chosen, advanced: !!chosen }
}

function showQuestionState(session, question, mode) {
  if (mode) session.mode = mode
  session.current = question || null
  session.revealed = false
  session.chosenIndex = -1
  if (question && session.state) session.state.current = question.id
  return session
}

function answerQuestion(session, choiceIndex) {
  const question = session.current
  if (!question || session.revealed) return { correct: null, recorded: false }
  const options = question.options || []
  const choice = parseInt(choiceIndex, 10)
  if (!(choice >= 0) || choice >= options.length) return { correct: null, recorded: false }
  const correct = choice === question.answer
  recordResult(session.state, question.id, correct)
  session.revealed = true
  session.chosenIndex = choice
  session.state.current = question.id
  return { correct: correct, recorded: true }
}

function nextQuestion(session) {
  const questions = session.questions || []
  const state = session.state || {}
  const mode = session.mode || "quiz"
  const avoid = session.current && session.current.id != null ? session.current.id : null
  if (mode === "wrong") {
    const pool = questions.filter(q => wrongCount(state, q.id) > 0)
    if (!pool.length) return null
    return pickWeighted(pool, state, avoid, session.rng)
  }
  if (mode === "book") {
    const ids = uniqueIds(state.bookmarks).filter(id => questions.some(q => q.id === id))
    if (!ids.length) return null
    const pos = avoid == null ? -1 : ids.indexOf(avoid)
    const nid = ids[(pos + 1) % ids.length]
    for (let i = 0; i < questions.length; i++) {
      if (questions[i].id === nid) return questions[i]
    }
    return null
  }
  return pickWeighted(questions, state, avoid, session.rng)
}

function validOrigin(origin) {
  return origin === "기본 문제" || origin === "기출" || origin === "스터디" ? origin : "all"
}

function exportSnapshot(state) {
  const source = state.source === "wrong" || state.source === "subject" ? state.source : "all"
  const out = {
    bookmarks: uniqueIds(state.bookmarks).sort((a, b) => a - b),
    source: source,
    origin: validOrigin(state.origin),
    subject: state.subject || "",
    refreshMinutes: clampRefresh(state.refreshMinutes),
    current: state.current || null
  }
  Object.keys(state).forEach(key => {
    if (!isStatKey(key)) return
    if (typeof state[key] === "number" && state[key] > 0) out[key] = state[key]
  })
  return out
}

function mergeFromPage(state, msg, now) {
  const incoming = msg && msg.state ? msg.state : {}
  Object.keys(state).forEach(key => {
    if (isStatKey(key)) delete state[key]
  })
  Object.keys(incoming).forEach(key => {
    if (!isStatKey(key)) return
    const value = incoming[key]
    if (typeof value === "number" && value > 0) state[key] = Math.floor(value)
  })
  if (Array.isArray(incoming.bookmarks)) {
    state.bookmarks = uniqueIds(incoming.bookmarks).sort((a, b) => a - b)
  }
  if (incoming.source === "all" || incoming.source === "wrong" || incoming.source === "subject") {
    state.source = incoming.source
  }
  if (incoming.origin != null) state.origin = validOrigin(incoming.origin)
  if (typeof incoming.subject === "string") state.subject = incoming.subject
  if (incoming.refreshMinutes != null) state.refreshMinutes = clampRefresh(incoming.refreshMinutes)
  if (incoming.current) {
    const id = parseInt(incoming.current, 10)
    if (id > 0) state.current = id
  }
  if (msg && msg.resetAdvance) state.lastAdvancedAt = 0
  else if (msg && msg.touchAdvance) state.lastAdvancedAt = typeof now === "number" ? now : Date.now()
  return state
}

function applyMessages(state, messages, now) {
  const commands = []
  const list = messages || []
  for (let i = 0; i < list.length; i++) {
    const msg = list[i]
    if (!msg) continue
    if (msg.kind === "cmd") {
      if (msg.type) commands.push(msg.type)
      continue
    }
    if (msg.kind === "state") mergeFromPage(state, msg, now)
  }
  return { state: state, commands: commands }
}

function coerceState(raw) {
  const state = blankState()
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return state
  Object.keys(raw).forEach(key => {
    if (!isStatKey(key)) return
    const value = raw[key]
    if (typeof value === "number" && value > 0) state[key] = Math.floor(value)
  })
  if (Array.isArray(raw.bookmarks)) state.bookmarks = uniqueIds(raw.bookmarks).sort((a, b) => a - b)
  if (raw.source === "all" || raw.source === "wrong" || raw.source === "subject") state.source = raw.source
  if (raw.origin != null) state.origin = validOrigin(raw.origin)
  if (typeof raw.subject === "string") state.subject = raw.subject
  state.refreshMinutes = clampRefresh(raw.refreshMinutes == null ? 15 : raw.refreshMinutes)
  if (raw.current) {
    const id = parseInt(raw.current, 10)
    if (id > 0) state.current = id
  }
  if (raw.lastAdvancedAt) state.lastAdvancedAt = Number(raw.lastAdvancedAt) || 0
  if (raw.bankFetchedAt) state.bankFetchedAt = Number(raw.bankFetchedAt) || 0
  return state
}

function normalizeQuestions(data) {
  if (!Array.isArray(data)) return []
  const out = []
  for (let i = 0; i < data.length; i++) {
    const q = data[i]
    if (!q || typeof q.id !== "number" || !q.question || !Array.isArray(q.options)) continue
    if (typeof q.answer !== "number" || q.answer < 0 || q.answer >= q.options.length) continue
    out.push({
      id: q.id,
      question: String(q.question),
      options: q.options.map(option => String(option)),
      answer: q.answer,
      explanation: q.explanation ? String(q.explanation) : "",
      subject: q.subject ? String(q.subject) : "",
      source: q.source ? String(q.source) : "",
      sourceId: q.sourceId ? String(q.sourceId) : "",
      category: q.category ? String(q.category) : "",
      bundled: !!q.bundled,
      core: !!q.core
    })
  }
  return out
}

function unwrapQuestions(data) {
  if (Array.isArray(data)) return data
  if (data && Array.isArray(data.questions)) return data.questions
  return []
}

function mergeBanks(baseRaw, extraRaw) {
  const base = normalizeQuestions(unwrapQuestions(baseRaw))
  const extra = normalizeQuestions(unwrapQuestions(extraRaw))
  const seen = {}
  const out = []
  for (let i = 0; i < base.length; i++) {
    const question = base[i]
    if (seen[question.id]) continue
    seen[question.id] = true
    out.push(Object.assign({}, question, { bundled: true }))
  }
  for (let i = 0; i < extra.length; i++) {
    const question = extra[i]
    if (seen[question.id]) continue
    seen[question.id] = true
    out.push(Object.assign({}, question, { bundled: false }))
  }
  return out
}

function bankFromFetched(raw) {
  if (raw && typeof raw === "object" && !Array.isArray(raw) && (raw.base !== undefined || raw.extra !== undefined)) {
    return mergeBanks(raw.base, raw.extra)
  }
  return normalizeQuestions(unwrapQuestions(raw))
}

function shouldFetchBank(opts) {
  if (opts.inApp) return true
  if (!opts.hasCache) return true
  if (!opts.fetchedAt) return true
  return opts.now - opts.fetchedAt >= BANK_MAX_AGE_MS
}

async function loadBank(opts) {
  const now = opts.now || Date.now()
  const cachedRaw = opts.readCache ? opts.readCache() : null
  const cachedQuestions = cachedRaw && Array.isArray(cachedRaw.questions) ? normalizeQuestions(cachedRaw.questions) : []
  const hasCache = cachedQuestions.length > 0
  const fetchedAt = hasCache ? Number(cachedRaw.fetchedAt) || 0 : 0
  const need = shouldFetchBank({
    inApp: !!opts.inApp,
    hasCache: hasCache,
    fetchedAt: fetchedAt,
    now: now
  })
  if (!need) return { questions: cachedQuestions, fetchedAt: fetchedAt, fromCache: true, error: null }
  try {
    const raw = await opts.fetchJSON()
    const questions = bankFromFetched(raw)
    if (!questions.length) throw new Error("문제 은행이 비어 있습니다")
    if (opts.writeCache) {
      try { opts.writeCache({ fetchedAt: now, questions: questions }) } catch (err) {}
    }
    return { questions: questions, fetchedAt: now, fromCache: false, error: null }
  } catch (err) {
    const message = err && err.message ? err.message : String(err)
    if (err && err.partialBase !== undefined) {
      if (hasCache) return { questions: cachedQuestions, fetchedAt: fetchedAt, fromCache: true, error: message }
      const baseOnly = mergeBanks(err.partialBase, null)
      if (baseOnly.length) {
        if (opts.writeCache) {
          try { opts.writeCache({ fetchedAt: now, questions: baseOnly }) } catch (writeErr) {}
        }
        return { questions: baseOnly, fetchedAt: now, fromCache: false, error: message }
      }
    }
    if (hasCache) return { questions: cachedQuestions, fetchedAt: fetchedAt, fromCache: true, error: message }
    return { questions: [], fetchedAt: 0, fromCache: false, error: message }
  }
}

function stripBracket(text) {
  return String(text == null ? "" : text).replace(/^\[[^\]]+\]\s*/, "")
}

function truncate(text, maxChars) {
  const chars = Array.from(String(text == null ? "" : text))
  const max = maxChars | 0
  if (chars.length <= max) return chars.join("")
  if (max <= 1) return "…"
  return chars.slice(0, max - 1).join("") + "…"
}

function shortSubject(subject, core) {
  const map = {
    "국제인도법": "인도법",
    "직원운영규정": "규정"
  }
  const raw = subject ? String(subject) : ""
  let label = Object.prototype.hasOwnProperty.call(map, raw) ? map[raw] : (raw || "퀴즈")
  const chars = Array.from(label)
  if (chars.length > 4) label = chars.slice(0, 4).join("")
  return (core ? "★" : "") + label
}

function metaLine(question) {
  const head = (question.core ? "★ " : "") + (question.subject || "승진고시")
  if (question.source) return head + " · " + question.source
  return head
}

function inlineSummary(question) {
  const body = truncate(stripBracket(question.question), 22)
  return (question.core ? "★ " : "") + body
}

function widgetKind(family) {
  if (family === "accessoryInline") return "inline"
  if (family === "accessoryCircular") return "circular"
  if (family === "accessoryRectangular") return "rectangular"
  if (family === "medium" || family === "large" || family === "extraLarge") return "medium"
  if (family === "small") return "small"
  return "rectangular"
}

function lineMeta(question, size) {
  return {
    role: "meta",
    text: metaLine(question),
    font: "semibold",
    size: size,
    lineLimit: 1,
    scale: 0.8,
    align: "left",
    dim: true
  }
}

function lineQuestion(question, size, limit) {
  return {
    role: "question",
    text: stripBracket(question.question),
    font: "medium",
    size: size,
    lineLimit: limit,
    scale: 0.85,
    align: "left"
  }
}

function lineHint(question, size, limit) {
  return {
    role: "hint",
    text: question.source || "눌러서 풀어 보세요",
    font: "medium",
    size: size,
    lineLimit: limit,
    scale: 0.85,
    align: "left",
    dim: true
  }
}

function emptyLines(kind, emptyText) {
  if (kind === "inline") {
    return [{
      role: "question",
      text: truncate(emptyText, 22),
      font: "semibold",
      size: 12,
      lineLimit: 1,
      scale: 1,
      align: "center"
    }]
  }
  if (kind === "circular") {
    return [
      { role: "symbol", text: "퀴즈", font: "bold", size: 14, lineLimit: 1, scale: 0.6, align: "center" },
      { role: "meta", text: "받기", font: "medium", size: 11, lineLimit: 1, scale: 0.7, align: "center" }
    ]
  }
  if (kind === "rectangular") {
    return [
      { role: "meta", text: "승진고시", font: "semibold", size: 11, lineLimit: 1, scale: 0.8, align: "left", dim: true },
      { role: "question", text: emptyText, font: "medium", size: 13, lineLimit: 2, scale: 0.85, align: "left" }
    ]
  }
  return [
    { role: "meta", text: "승진고시", font: "semibold", size: 12, lineLimit: 1, scale: 0.8, align: "left", dim: true },
    { role: "question", text: "문제 은행이 없습니다", font: "medium", size: 14, lineLimit: 3, scale: 0.85, align: "left" },
    { role: "hint", text: emptyText, font: "medium", size: 12, lineLimit: 2, scale: 0.85, align: "left", dim: true }
  ]
}

function widgetRunURL(scriptName, qid) {
  const name = encodeURIComponent(scriptName || "LockscreenQuiz")
  let url = "scriptable:///run/" + name
  if (qid != null && qid !== "") url += "?qid=" + encodeURIComponent(String(qid))
  return url
}

function buildWidgetModel(question, family, opts) {
  const options = opts || {}
  const kind = widgetKind(family)
  const accessory = kind === "inline" || kind === "circular" || kind === "rectangular"
  const scriptName = options.scriptName || "LockscreenQuiz"
  const url = widgetRunURL(scriptName, question ? question.id : null)
  const refreshAfterDate = options.refreshAfterDate || new Date(Date.now() + 15 * 60 * 1000)
  const emptyText = options.emptyText || "앱에서 한 번 실행해 주세요"
  let lines = []
  if (!question) lines = emptyLines(kind, emptyText)
  else if (kind === "inline") {
    lines = [{
      role: "question",
      text: inlineSummary(question),
      font: "semibold",
      size: 12,
      lineLimit: 1,
      scale: 1,
      align: "center"
    }]
  } else if (kind === "circular") {
    lines = [
      { role: "symbol", text: "#" + question.id, font: "bold", size: 16, lineLimit: 1, scale: 0.6, align: "center" },
      { role: "meta", text: shortSubject(question.subject, question.core), font: "medium", size: 11, lineLimit: 1, scale: 0.7, align: "center" }
    ]
  } else if (kind === "rectangular") {
    lines = [
      lineMeta(question, 11),
      {
        role: "question",
        text: stripBracket(question.question),
        font: "medium",
        size: 13,
        lineLimit: 2,
        scale: 0.85,
        align: "left"
      }
    ]
  } else if (kind === "medium") {
    lines = [
      lineMeta(question, 13),
      lineQuestion(question, 16, 4),
      lineHint(question, 12, 2),
      { role: "footer", text: "누르면 이 문제를 풉니다", font: "medium", size: 12, lineLimit: 1, scale: 0.9, align: "left", dim: true }
    ]
  } else {
    lines = [lineMeta(question, 12), lineQuestion(question, 14, 4), lineHint(question, 11, 2)]
  }
  return {
    family: family || "accessoryRectangular",
    kind: kind,
    accessory: accessory,
    url: url,
    refreshAfterDate: refreshAfterDate,
    padding: accessory ? [0, 0, 0, 0] : [12, 12, 12, 12],
    spacing: kind === "inline" ? 0 : 2,
    lines: lines
  }
}

function fontNamed(kind, size) {
  const n = size || 12
  if (typeof Font === "undefined") return { kind: kind, size: n }
  if (kind === "bold" && Font.boldSystemFont) return Font.boldSystemFont(n)
  if (kind === "semibold" && Font.semiboldSystemFont) return Font.semiboldSystemFont(n)
  if (kind === "medium" && Font.mediumSystemFont) return Font.mediumSystemFont(n)
  if (Font.systemFont) return Font.systemFont(n)
  return { kind: kind, size: n }
}

function renderWidget(widget, model) {
  const accessory = !!model.accessory
  if (accessory) widget.backgroundColor = new Color("#000000", 0)
  else widget.backgroundColor = new Color("#1C1C1E")
  const pad = model.padding || (accessory ? [0, 0, 0, 0] : [12, 12, 12, 12])
  widget.setPadding(pad[0], pad[1], pad[2], pad[3])
  widget.spacing = model.spacing == null ? 2 : model.spacing
  widget.url = model.url
  widget.refreshAfterDate = model.refreshAfterDate

  let parent = widget
  if (model.kind === "circular") {
    widget.addSpacer()
    parent = widget.addStack()
    parent.layoutVertically()
    parent.centerAlignContent()
    parent.spacing = 1
  }

  const lines = model.lines || []
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i]
    const text = parent.addText(line.text)
    text.font = fontNamed(line.font, line.size)
    text.lineLimit = line.lineLimit || 1
    text.minimumScaleFactor = line.scale == null ? 0.85 : line.scale
    if (line.align === "center") text.centerAlignText()
    else text.leftAlignText()
    // 잠금화면은 색을 칠하지 않는다. iOS가 배경에 맞게 단색으로 그린다.
    if (!accessory) text.textColor = line.dim ? new Color("#AEAEB2") : Color.white()
    else if (line.dim) text.textOpacity = 0.8
  }

  if (model.kind === "circular") widget.addSpacer()
  else if (!accessory) widget.addSpacer()
}

function embedJSON(value) {
  return JSON.stringify(value)
    .replace(/</g, "\\u003c")
    .replace(/>/g, "\\u003e")
    .replace(/\u2028/g, "\\u2028")
    .replace(/\u2029/g, "\\u2029")
}

const PAGE_FN = {
  poolIndex: poolIndex,
  weightOf: weightOf,
  questionWeight: questionWeight,
  questionStats: questionStats,
  positiveCount: positiveCount,
  isStatKey: isStatKey,
  validOrigin: validOrigin,
  wrongCount: wrongCount,
  recordResult: recordResult,
  pickWeighted: pickWeighted,
  stripBracket: stripBracket,
  truncate: truncate,
  uniqueSubjects: uniqueSubjects,
  uniqueIds: uniqueIds,
  clampRefresh: clampRefresh,
  toggleBookmark: toggleBookmark,
  resetStats: resetStats,
  resetBookmarks: resetBookmarks,
  showQuestionState: showQuestionState,
  answerQuestion: answerQuestion,
  nextQuestion: nextQuestion,
  exportSnapshot: exportSnapshot
}

const PAGE_ROOTS = [
  "weightOf",
  "questionWeight",
  "questionStats",
  "isStatKey",
  "wrongCount",
  "recordResult",
  "pickWeighted",
  "stripBracket",
  "truncate",
  "uniqueSubjects",
  "uniqueIds",
  "clampRefresh",
  "toggleBookmark",
  "resetStats",
  "resetBookmarks",
  "showQuestionState",
  "answerQuestion",
  "nextQuestion",
  "exportSnapshot"
]

function pageDependencies(roots) {
  const seen = {}
  const order = []
  function visit(name) {
    if (seen[name] || !PAGE_FN[name]) return
    seen[name] = true
    const source = PAGE_FN[name].toString()
    Object.keys(PAGE_FN).forEach(dep => {
      if (dep === name) return
      const call = new RegExp("(?:^|[^A-Za-z0-9_$])" + dep + "\\s*\\(")
      if (call.test(source)) visit(dep)
    })
    order.push(name)
  }
  ;(roots || []).forEach(visit)
  return order
}

function pageScript() {
  const lines = pageDependencies(PAGE_ROOTS).map(name => {
    return "var " + name + " = " + PAGE_FN[name].toString() + ";"
  })
  return lines.join("\n") + "\n" + PAGE_BODY
}

const PAGE_BODY = `
var session = {
  questions: [],
  state: { bookmarks: [], source: "all", subject: "", refreshMinutes: 15, current: null },
  current: null,
  revealed: false,
  chosenIndex: -1,
  mode: "quiz"
};
var fetchedAt = 0;
var subjects = [];
var choices = [15, 30, 60, 120, 360];
var bankNote = "";
var currentTab = "quiz";

function postBridge(messages) {
  try {
    var frame = document.getElementById("quizbridge");
    if (!frame) {
      frame = document.createElement("iframe");
      frame.id = "quizbridge";
      frame.title = "bridge";
      frame.setAttribute("aria-hidden", "true");
      frame.style.cssText = "position:absolute;left:-9999px;width:1px;height:1px;border:0;opacity:0";
      document.body.appendChild(frame);
    }
    window.__bridgeSeq = (window.__bridgeSeq || 0) + 1;
    frame.src = "quizbridge://msg?n=" + window.__bridgeSeq + "&d=" + encodeURIComponent(JSON.stringify(messages));
  } catch (err) {
    if (typeof window.onerror === "function") window.onerror(String(err && err.message || err), "", 0, 0);
  }
}
function publish(opts) {
  postBridge([{
    kind: "state",
    touchAdvance: !!(opts && opts.touchAdvance),
    resetAdvance: !!(opts && opts.resetAdvance),
    state: exportSnapshot(session.state)
  }]);
}
function sendCommand(type) {
  postBridge([{ kind: "cmd", type: type }]);
}
function el(tag, className, text) {
  var node = document.createElement(tag);
  if (className) node.className = className;
  if (text != null) node.textContent = text;
  return node;
}
function button(className, text, onClick) {
  var node = el("button", className, text);
  node.type = "button";
  if (onClick) node.addEventListener("click", onClick);
  return node;
}
function clear(node) {
  while (node.firstChild) node.removeChild(node.firstChild);
}
function viewNode() {
  return document.getElementById("view");
}
function findQuestion(id) {
  for (var i = 0; i < session.questions.length; i++) {
    if (session.questions[i].id === id) return session.questions[i];
  }
  return null;
}
function hydrate(src) {
  var state = {
    bookmarks: uniqueIds(src.bookmarks || []),
    current: src.current || null,
    source: src.source === "wrong" || src.source === "subject" ? src.source : "all",
    origin: src.origin === "기본 문제" || src.origin === "기출" || src.origin === "스터디" ? src.origin : "all",
    subject: src.subject || "",
    refreshMinutes: clampRefresh(src.refreshMinutes)
  };
  Object.keys(src).forEach(function (key) {
    if (isStatKey(key)) state[key] = src[key];
  });
  return state;
}
function showNet(text) {
  var node = document.getElementById("net");
  if (!node) return;
  if (!text) {
    node.hidden = true;
    node.textContent = "";
    return;
  }
  node.hidden = false;
  node.textContent = text;
}
function updateStats() {
  var node = document.getElementById("stats");
  if (!node || !session.state) return;
  var wrongN = 0;
  var coreN = 0;
  session.questions.forEach(function (q) {
    if (q.core) coreN++;
    if (wrongCount(session.state, q.id) > 0) wrongN++;
  });
  node.textContent = "전체 " + session.questions.length + " · 핵심 " + coreN + " · 오답 " + wrongN + " · 북마크 " + session.state.bookmarks.length;
}
function highlight(tab) {
  currentTab = tab;
  var buttons = document.querySelectorAll("nav button");
  for (var i = 0; i < buttons.length; i++) {
    if (buttons[i].dataset.tab === tab) buttons[i].classList.add("on");
    else buttons[i].classList.remove("on");
  }
}
function formatTime(ts) {
  if (!ts) return "아직 없음";
  var d = new Date(ts);
  function p(n) { return (n < 10 ? "0" : "") + n; }
  return d.getFullYear() + "." + p(d.getMonth() + 1) + "." + p(d.getDate()) + " " + p(d.getHours()) + ":" + p(d.getMinutes());
}
function refreshLabel(mins) {
  if (mins < 60) return mins + "분";
  if (mins % 60 === 0) return (mins / 60) + "시간";
  return mins + "분";
}
function feedbackBox(q) {
  var correct = session.chosenIndex === q.answer;
  var box = el("div", "feedback");
  box.id = "feedback";
  box.appendChild(el("p", correct ? "ok" : "bad", correct ? "정답입니다" : ("오답입니다. 정답은 " + (q.answer + 1) + "번입니다.")));
  if (q.explanation) box.appendChild(el("p", "exp", q.explanation));
  if (q.source) box.appendChild(el("p", "src", q.source));
  return box;
}
function renderMessage(title, body, actionLabel, action) {
  var root = viewNode();
  if (!root) return;
  clear(root);
  var card = el("div", "card");
  card.appendChild(el("h2", null, title));
  card.appendChild(el("p", "empty", body));
  if (actionLabel) card.appendChild(button("primary wide", actionLabel, action));
  root.appendChild(card);
  updateStats();
}
function renderQuiz() {
  var root = viewNode();
  if (!root) return;
  if (!session.current) {
    renderMessage(
      "문제가 없습니다",
      session.questions.length ? "낼 문제가 없습니다." : "인터넷에 연결한 뒤 설정에서 문제 은행을 받아 주세요.",
      session.questions.length ? "" : "설정 열기",
      function () { selectTab("settings"); }
    );
    return;
  }
  clear(root);
  var q = session.current;
  var card = el("div", "card");
  if (session.mode === "wrong") card.appendChild(el("p", "mode", "오답노트"));
  if (session.mode === "book") card.appendChild(el("p", "mode", "북마크"));
  var meta = el("div", "meta");
  if (q.subject) meta.appendChild(el("span", "chip", q.subject));
  if (q.core) meta.appendChild(el("span", "chip", "★ 핵심"));
  var misses = wrongCount(session.state, q.id);
  if (misses > 0) meta.appendChild(el("span", "chip badchip", "오답 " + misses + "회"));
  var solved = session.state["solved_" + q.id] || 0;
  if (solved > 0) meta.appendChild(el("span", "chip", "풀이 " + solved + "회"));
  meta.appendChild(el("span", "chip", "#" + q.id));
  card.appendChild(meta);
  card.appendChild(el("p", "q", q.question));
  q.options.forEach(function (opt, i) {
    var choice = button("opt", null, function () { onChoose(i); });
    choice.appendChild(el("span", "num", String(i + 1)));
    choice.appendChild(el("span", "lab", opt));
    if (session.revealed) {
      choice.disabled = true;
      if (i === q.answer) choice.classList.add("good");
      else if (i === session.chosenIndex) choice.classList.add("bad");
      else choice.classList.add("off");
    }
    card.appendChild(choice);
  });
  if (session.revealed) card.appendChild(feedbackBox(q));
  var tools = el("div", "row");
  var marked = session.state.bookmarks.indexOf(q.id) >= 0;
  var star = button("ghost", marked ? "★ 북마크 해제" : "☆ 북마크", function () {
    toggleBookmark(session.state, q.id);
    publish({});
    renderQuiz();
  });
  star.setAttribute("aria-pressed", marked ? "true" : "false");
  tools.appendChild(star);
  if (session.mode === "wrong" || session.mode === "book") {
    tools.appendChild(button("ghost", "목록", function () {
      selectTab(session.mode === "book" ? "book" : "wrong");
    }));
  }
  card.appendChild(tools);
  card.appendChild(button("primary wide", "다음 문제", onNext));
  root.appendChild(card);
  updateStats();
}
function onChoose(index) {
  var result = answerQuestion(session, index);
  if (!result.recorded) return;
  publish({ touchAdvance: true });
  renderQuiz();
  var box = document.getElementById("feedback");
  if (box && box.scrollIntoView) box.scrollIntoView({ block: "nearest" });
}
function onNext() {
  var picked = nextQuestion(session);
  if (!picked) {
    if (session.mode === "wrong") {
      renderMessage("오답을 모두 맞혔습니다", "틀린 문제가 없습니다. 퀴즈에서 새 문제를 풀어 보세요.", "퀴즈로", function () { selectTab("quiz"); });
    } else if (session.mode === "book") {
      renderMessage("북마크가 없습니다", "문제를 풀 때 북마크를 눌러 저장하세요.", "퀴즈로", function () { selectTab("quiz"); });
    } else {
      renderMessage("문제가 없습니다", "문제 은행을 받지 못했습니다.", "설정 열기", function () { selectTab("settings"); });
    }
    return;
  }
  showQuestionState(session, picked, session.mode);
  publish({ touchAdvance: true });
  renderQuiz();
  window.scrollTo(0, 0);
}
function openQuestion(q, mode) {
  showQuestionState(session, q, mode);
  publish({ touchAdvance: true });
  highlight(mode === "book" ? "book" : (mode === "wrong" ? "wrong" : "quiz"));
  renderQuiz();
  window.scrollTo(0, 0);
}
function startPractice(mode) {
  session.mode = mode;
  session.current = null;
  var picked = nextQuestion(session);
  if (!picked) {
    selectTab(mode === "book" ? "book" : "wrong");
    return;
  }
  openQuestion(picked, mode);
}
function renderRows(items, mode) {
  var list = el("div", "list");
  items.forEach(function (q) {
    var label = (q.subject || "문제") + " · #" + q.id;
    var misses = wrongCount(session.state, q.id);
    if (misses > 0) label += " · 오답 " + misses + "회";
    var row = button("item", null, function () { openQuestion(q, mode); });
    row.appendChild(el("span", "t", truncate(stripBracket(q.question), 42)));
    row.appendChild(el("span", "s", label));
    list.appendChild(row);
  });
  return list;
}
function renderWrongList() {
  var root = viewNode();
  if (!root) return;
  clear(root);
  var items = session.questions.filter(function (q) { return wrongCount(session.state, q.id) > 0; });
  items.sort(function (a, b) {
    var diff = wrongCount(session.state, b.id) - wrongCount(session.state, a.id);
    if (diff) return diff;
    return a.id - b.id;
  });
  root.appendChild(el("h2", null, "오답노트 · " + items.length + "문항"));
  if (!items.length) {
    root.appendChild(el("p", "empty", "아직 오답이 없습니다. 퀴즈에서 틀린 문제가 여기에 모입니다."));
    updateStats();
    return;
  }
  root.appendChild(button("primary wide", "오답만 다시 풀기", function () { startPractice("wrong"); }));
  root.appendChild(renderRows(items, "wrong"));
  updateStats();
}
function renderBookList() {
  var root = viewNode();
  if (!root) return;
  clear(root);
  var items = [];
  uniqueIds(session.state.bookmarks).forEach(function (id) {
    var q = findQuestion(id);
    if (q) items.push(q);
  });
  root.appendChild(el("h2", null, "북마크 · " + items.length + "문항"));
  if (!items.length) {
    root.appendChild(el("p", "empty", "북마크가 없습니다. 문제를 풀 때 별표를 눌러 저장하세요."));
    updateStats();
    return;
  }
  root.appendChild(button("primary wide", "북마크부터 풀기", function () { startPractice("book"); }));
  root.appendChild(renderRows(items, "book"));
  updateStats();
}
function statLine(label, value) {
  var line = el("div", "line");
  line.appendChild(el("span", null, label));
  line.appendChild(el("span", "val", value));
  return line;
}
function onSource(source) {
  session.state.source = source;
  if (source === "subject" && !session.state.subject) session.state.subject = subjects[0] || "";
  publish({ resetAdvance: true });
  renderSettings();
}
function onOrigin(origin) {
  session.state.origin = origin === "기본 문제" || origin === "기출" || origin === "스터디" ? origin : "all";
  publish({ resetAdvance: true });
  renderSettings();
}
function renderSettings() {
  var root = viewNode();
  if (!root) return;
  clear(root);
  var coreN = 0;
  var wrongN = 0;
  session.questions.forEach(function (q) {
    if (q.core) coreN++;
    if (wrongCount(session.state, q.id) > 0) wrongN++;
  });
  root.appendChild(el("h2", null, "문제 은행"));
  var info = el("div", "group");
  var baseN = 0;
  var extraN = 0;
  session.questions.forEach(function (q) {
    if (q.bundled) baseN++;
    else extraN++;
  });
  info.appendChild(statLine("전체", session.questions.length + "문항"));
  info.appendChild(statLine("기본 / 추가", baseN + " / " + extraN));
  info.appendChild(statLine("핵심 빈출", coreN + "문항"));
  info.appendChild(statLine("오답", wrongN + "문항"));
  info.appendChild(statLine("북마크", session.state.bookmarks.length + "문항"));
  info.appendChild(statLine("마지막 받음", formatTime(fetchedAt)));
  root.appendChild(info);
  root.appendChild(el("h2", null, "잠금화면 위젯"));
  var box = el("div", "group");
  var seg = el("div", "seg");
  [["all", "전체"], ["wrong", "오답 집중"], ["subject", "과목"]].forEach(function (pair) {
    seg.appendChild(button(session.state.source === pair[0] ? "on" : "", pair[1], function () { onSource(pair[0]); }));
  });
  box.appendChild(seg);
  var originSeg = el("div", "seg");
  [["all", "전체"], ["기본 문제", "기본"], ["기출", "기출"], ["스터디", "스터디"]].forEach(function (pair) {
    originSeg.appendChild(button(session.state.origin === pair[0] ? "on" : "", pair[1], function () { onOrigin(pair[0]); }));
  });
  box.appendChild(originSeg);
  if (session.state.source === "subject") {
    var subjectLine = el("label", "line");
    subjectLine.appendChild(el("span", null, "과목"));
    var subjectSelect = document.createElement("select");
    subjects.forEach(function (subject) {
      var opt = document.createElement("option");
      opt.value = subject;
      opt.textContent = subject;
      if (subject === session.state.subject) opt.selected = true;
      subjectSelect.appendChild(opt);
    });
    subjectSelect.addEventListener("change", function () {
      session.state.subject = subjectSelect.value;
      publish({ resetAdvance: true });
    });
    subjectLine.appendChild(subjectSelect);
    box.appendChild(subjectLine);
  }
  var refreshLine = el("label", "line");
  refreshLine.appendChild(el("span", null, "새로고침"));
  var refresh = document.createElement("select");
  var choiceList = choices.slice();
  if (choiceList.indexOf(session.state.refreshMinutes) < 0) choiceList.push(session.state.refreshMinutes);
  choiceList.forEach(function (mins) {
    var opt = document.createElement("option");
    opt.value = String(mins);
    opt.textContent = refreshLabel(mins);
    if (mins === session.state.refreshMinutes) opt.selected = true;
    refresh.appendChild(opt);
  });
  refresh.addEventListener("change", function () {
    session.state.refreshMinutes = clampRefresh(refresh.value);
    publish({});
  });
  refreshLine.appendChild(refresh);
  box.appendChild(refreshLine);
  root.appendChild(box);
  root.appendChild(el("p", "help", "위쪽은 위젯 범위, 아래쪽은 출처입니다. 오답·과목·출처에 문제가 없으면 더 넓은 범위로 돌아갑니다. 퀴즈 탭의 다음 문제는 항상 전체 문항에서 나옵니다. 문제 은행 다시 받기는 기본 문제와 추가 문제를 함께 새로 받습니다."));
  root.appendChild(el("h2", null, "학습 기록"));
  var tools = el("div", "group");
  tools.appendChild(button("danger", "오답·풀이 기록 초기화", function () {
    if (!confirm("오답, 풀이, 연속 정답 기록을 모두 지울까요?")) return;
    resetStats(session.state);
    publish({});
    renderSettings();
    updateStats();
  }));
  tools.appendChild(button("danger", "북마크 모두 지우기", function () {
    if (!confirm("북마크를 모두 지울까요?")) return;
    resetBookmarks(session.state);
    publish({});
    renderSettings();
    updateStats();
  }));
  tools.appendChild(button("action", "문제 은행 다시 받기", function () {
    bankNote = "받는 중…";
    renderSettings();
    sendCommand("refreshBank");
  }));
  root.appendChild(tools);
  if (bankNote) root.appendChild(el("p", "help", bankNote));
  updateStats();
}
function selectTab(tab) {
  if (tab === "settings") {
    highlight("settings");
    renderSettings();
    return;
  }
  if (tab === "wrong") {
    highlight("wrong");
    renderWrongList();
    return;
  }
  if (tab === "book") {
    highlight("book");
    renderBookList();
    return;
  }
  session.mode = "quiz";
  if (!session.current && session.questions.length) {
    var picked = nextQuestion(session);
    if (picked) {
      showQuestionState(session, picked, "quiz");
      publish({ touchAdvance: true });
    }
  }
  highlight("quiz");
  renderQuiz();
}
function bindNav() {
  var buttons = document.querySelectorAll("nav button");
  for (var i = 0; i < buttons.length; i++) {
    buttons[i].addEventListener("click", function () {
      selectTab(this.dataset.tab);
    });
  }
}
window.__applyBank = function (payload) {
  payload = payload || {};
  if (payload.questions && payload.questions.length) {
    session.questions = payload.questions;
    fetchedAt = payload.fetchedAt || Date.now();
    subjects = uniqueSubjects(session.questions);
    if (session.current && !findQuestion(session.current.id)) session.current = null;
    bankNote = session.questions.length + "문항을 사용합니다.";
    if (payload.error) bankNote += " 추가 문제 은행은 받지 못했습니다.";
    showNet(payload.error ? "추가 문제 은행은 받지 못해 기본 문제 또는 저장본을 사용합니다." : "");
  } else {
    bankNote = "받지 못했습니다. " + (payload.error || "인터넷 연결을 확인해 주세요.");
  }
  if (currentTab === "settings") renderSettings();
  else updateStats();
};
function boot() {
  var data = window.BOOT || {};
  session.questions = data.questions || [];
  session.state = hydrate(data.state || {});
  fetchedAt = data.fetchedAt || 0;
  subjects = data.subjects && data.subjects.length ? data.subjects : uniqueSubjects(session.questions);
  if (data.refreshChoices && data.refreshChoices.length) choices = data.refreshChoices;
  if (data.bankError && data.fromCache && session.questions.length) {
    showNet("인터넷에 연결되지 않아 휴대폰에 저장해 둔 문제를 사용합니다.");
  } else if (data.bankError && session.questions.length) {
    showNet("추가 문제 은행은 받지 못해 기본 문제를 사용합니다.");
  } else if (!session.questions.length) {
    showNet("문제 은행을 받지 못했습니다. 인터넷에 연결한 뒤 설정에서 다시 받아 주세요.");
  }
  var opened = data.openId ? findQuestion(data.openId) : null;
  var fromLink = !!opened;
  if (!opened && session.state.current) opened = findQuestion(session.state.current);
  var pickedFresh = false;
  if (!opened && session.questions.length) {
    opened = nextQuestion(session);
    pickedFresh = !!opened;
  }
  if (opened) {
    showQuestionState(session, opened, "quiz");
    publish(fromLink || pickedFresh ? { touchAdvance: true } : {});
  }
  bindNav();
  selectTab("quiz");
  window.addEventListener("pagehide", function () { publish({}); });
}
boot();
`

function buildHTML(boot) {
  return `<!DOCTYPE html>
<html lang="ko">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="color-scheme" content="light dark">
<title>승진고시 퀴즈</title>
<style>
  :root {
    color-scheme: light dark;
    --bg: #f2f4f7;
    --card: #ffffff;
    --text: #1c1c1e;
    --muted: #636366;
    --line: #e5e5ea;
    --accent: #1d4e89;
    --accentText: #ffffff;
    --ok: #1b7f4e;
    --okbg: #e8f6ee;
    --bad: #b42318;
    --badbg: #fdecea;
    --opt: #f7f8fa;
    --num: #e8eef5;
    --chip: #e7f0f8;
    --warn: #8a5a00;
    --warnbg: #fff4d6;
  }
  @media (prefers-color-scheme: dark) {
    :root {
      --bg: #121212;
      --card: #1e1e1e;
      --text: #f5f5f5;
      --muted: #b0bec5;
      --line: #2e2e2e;
      --accent: #90caf9;
      --accentText: #0b1b2b;
      --ok: #81c784;
      --okbg: #1b3a24;
      --bad: #ef9a9a;
      --badbg: #3a2222;
      --opt: #262626;
      --num: #333a44;
      --chip: #243140;
      --warn: #ffe082;
      --warnbg: #3a3218;
    }
  }
  * { box-sizing: border-box; }
  html, body { margin: 0; padding: 0; background: var(--bg); color: var(--text); }
  body {
    font-family: -apple-system, BlinkMacSystemFont, "Apple SD Gothic Neo", "Noto Sans KR", sans-serif;
    padding: calc(12px + env(safe-area-inset-top)) 16px calc(76px + env(safe-area-inset-bottom));
    line-height: 1.4;
    -webkit-text-size-adjust: 100%;
  }
  button, select { font-family: inherit; touch-action: manipulation; -webkit-tap-highlight-color: transparent; }
  button:focus-visible, select:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
  header { margin-bottom: 12px; }
  header h1 { font-size: 22px; line-height: 1.3; margin: 0; }
  #stats { margin: 4px 0 0; color: var(--muted); font-size: 12px; }
  h2 { font-size: 13px; color: var(--muted); margin: 18px 4px 8px; font-weight: 600; }
  .card h2 { margin: 0 0 8px; color: var(--text); font-size: 17px; }
  .card { background: var(--card); border-radius: 16px; padding: 16px; }
  .banner { background: var(--warnbg); color: var(--warn); border-radius: 12px; padding: 10px 12px; font-size: 13px; margin: 0 0 12px; }
  .mode { margin: 0 0 8px; color: var(--accent); font-size: 12px; font-weight: 700; }
  .meta { display: flex; flex-wrap: wrap; gap: 6px; }
  .chip { font-size: 12px; color: var(--accent); background: var(--chip); border-radius: 999px; padding: 3px 8px; }
  .badchip { color: var(--bad); }
  .q { font-size: 18px; line-height: 1.45; font-weight: 600; margin: 12px 0; }
  .opt {
    display: flex; width: 100%; text-align: left; gap: 10px; align-items: center;
    border: 1px solid var(--line); background: var(--opt); color: var(--text);
    border-radius: 12px; padding: 12px; margin: 8px 0; font-size: 16px; min-height: 52px;
  }
  .num {
    flex: 0 0 28px; height: 28px; border-radius: 14px; background: var(--num);
    display: flex; align-items: center; justify-content: center; font-weight: 700;
  }
  .lab { flex: 1; }
  .opt.good { border-color: var(--ok); background: var(--okbg); }
  .opt.bad { border-color: var(--bad); background: var(--badbg); }
  .opt.off { opacity: 0.48; }
  .opt:disabled { opacity: 1; }
  .opt.off:disabled { opacity: 0.48; }
  .feedback { margin-top: 4px; padding: 12px; border-radius: 12px; background: var(--opt); }
  .feedback .ok, .feedback .bad { font-weight: 700; margin: 0; }
  .feedback .ok { color: var(--ok); }
  .feedback .bad { color: var(--bad); }
  .feedback .exp { margin: 8px 0 0; }
  .feedback .src { margin: 8px 0 0; color: var(--muted); font-size: 13px; }
  .row { display: flex; gap: 8px; margin-top: 12px; }
  .row .ghost { flex: 1; }
  .primary, .ghost { min-height: 48px; border-radius: 12px; font-size: 16px; font-weight: 700; }
  .primary { background: var(--accent); color: var(--accentText); border: 0; }
  .primary.wide { width: 100%; margin-top: 8px; }
  .ghost { background: transparent; color: var(--accent); border: 1px solid var(--line); padding: 0 12px; }
  .list { background: var(--card); border-radius: 16px; overflow: hidden; margin-top: 12px; }
  .item {
    width: 100%; text-align: left; background: transparent; color: var(--text);
    border: 0; border-bottom: 1px solid var(--line); padding: 12px; min-height: 52px;
  }
  .list .item:last-child { border-bottom: 0; }
  .item .t { display: block; font-size: 15px; line-height: 1.4; }
  .item .s { display: block; color: var(--muted); font-size: 12px; margin-top: 4px; }
  .empty { color: var(--muted); text-align: center; margin: 0; padding: 8px; }
  .group { background: var(--card); border-radius: 16px; padding: 8px 12px; }
  .line {
    display: flex; justify-content: space-between; gap: 12px; align-items: center;
    padding: 12px 4px; border-bottom: 1px solid var(--line); font-size: 15px;
  }
  .group .line:last-child { border-bottom: 0; }
  .val { color: var(--muted); }
  .seg { display: flex; gap: 4px; background: var(--bg); padding: 4px; border-radius: 12px; margin: 4px 0 8px; }
  .seg button {
    flex: 1; border: 0; background: transparent; color: var(--text);
    border-radius: 10px; min-height: 40px; font-size: 14px;
  }
  .seg button.on { background: var(--card); font-weight: 700; color: var(--accent); }
  select {
    font-size: 16px; color: var(--text); background: var(--bg);
    border: 1px solid var(--line); border-radius: 8px; padding: 8px; max-width: 64%;
  }
  .help { color: var(--muted); font-size: 12px; line-height: 1.55; margin: 8px 4px 0; }
  .danger, .action {
    display: block; width: 100%; text-align: left; background: transparent; border: 0;
    min-height: 48px; font-size: 15px; padding: 0 4px; border-bottom: 1px solid var(--line);
  }
  .danger { color: var(--bad); }
  .action { color: var(--accent); font-weight: 700; }
  .group .danger:last-child, .group .action:last-child { border-bottom: 0; }
  nav {
    position: fixed; left: 0; right: 0; bottom: 0; z-index: 2; display: flex;
    background: var(--card); border-top: 1px solid var(--line);
    padding-bottom: env(safe-area-inset-bottom);
  }
  nav button {
    flex: 1; border: 0; background: transparent; color: var(--muted);
    font-size: 11px; font-weight: 600; line-height: 1.2; min-height: 52px; padding: 8px 0;
  }
  nav button.on { color: var(--accent); }
</style>
</head>
<body>
<header>
  <h1>승진고시 퀴즈</h1>
  <p id="stats"></p>
</header>
<p id="net" class="banner" hidden></p>
<main id="view"></main>
<nav>
  <button type="button" data-tab="quiz">퀴즈</button>
  <button type="button" data-tab="wrong">오답노트</button>
  <button type="button" data-tab="book">북마크</button>
  <button type="button" data-tab="settings">설정</button>
</nav>
<script>
window.onerror = function (message, source, line, column) {
  try {
    var banner = document.getElementById("net");
    var text = "스크립트 오류: " + (message || "알 수 없는 오류");
    if (line) text += " (" + line + "행)";
    if (!banner && document.body) {
      banner = document.createElement("p");
      banner.id = "net";
      banner.className = "banner";
      document.body.insertBefore(banner, document.body.firstChild);
    }
    if (banner) {
      banner.hidden = false;
      banner.textContent = text;
    }
  } catch (e) {}
  return false;
};
</script>
<script>window.BOOT=${embedJSON(boot)};</script>
<script>
${pageScript()}
</script>
</body>
</html>`
}

function readJSONFile(fm, path) {
  try {
    if (!fm.fileExists(path)) return null
    const text = fm.readString(path)
    if (!text) return null
    return JSON.parse(text)
  } catch (err) {
    return null
  }
}

function writeJSONFile(fm, path, value, pretty) {
  fm.writeString(path, pretty ? JSON.stringify(value, null, 2) : JSON.stringify(value))
}

function fileDeps() {
  const fm = FileManager.local()
  const dir = fm.documentsDirectory()
  const bankPath = fm.joinPath(dir, BANK_FILE)
  const statePath = fm.joinPath(dir, STATE_FILE)
  return {
    readCache() { return readJSONFile(fm, bankPath) },
    writeCache(value) { writeJSONFile(fm, bankPath, value, false) },
    readState() { return readJSONFile(fm, statePath) },
    writeState(value) { writeJSONFile(fm, statePath, value, true) }
  }
}

function widgetRuntime() {
  try {
    return typeof config !== "undefined" && !!(config.runsInWidget || config.runsInAccessoryWidget)
  } catch (err) {
    return false
  }
}

function scriptDisplayName() {
  try {
    if (typeof Script !== "undefined" && Script.name) {
      const name = Script.name()
      if (name) return name
    }
  } catch (err) {}
  return "LockscreenQuiz"
}

function parseQid(value) {
  const n = parseInt(value, 10)
  return n > 0 ? n : null
}

function queryQid() {
  try {
    if (typeof args === "undefined" || !args.queryParameters) return null
    return parseQid(args.queryParameters.qid)
  } catch (err) {
    return null
  }
}

function widgetParam() {
  try {
    if (typeof args === "undefined" || args.widgetParameter == null) return ""
    return String(args.widgetParameter)
  } catch (err) {
    return ""
  }
}

function widgetFamily() {
  try {
    if (typeof config !== "undefined" && config.widgetFamily) return config.widgetFamily
  } catch (err) {}
  return "accessoryRectangular"
}

async function fetchJSONUrl(url) {
  const req = new Request(url)
  req.timeoutInterval = widgetRuntime() ? 12 : 20
  const text = await req.loadString()
  return JSON.parse(String(text).replace(/^\uFEFF/, ""))
}

async function fetchQuestionsJSON() {
  const base = await fetchJSONUrl(BANK_URL)
  try {
    const extra = await fetchJSONUrl(EXTRA_BANK_URL)
    return { base: base, extra: extra }
  } catch (err) {
    const wrapped = new Error(err && err.message ? err.message : String(err))
    wrapped.partialBase = base
    throw wrapped
  }
}

function sleep(ms) {
  return new Promise(resolve => {
    if (typeof Timer !== "undefined" && Timer.schedule) {
      Timer.schedule(ms, false, resolve)
      return
    }
    setTimeout(resolve, ms)
  })
}

function bridgeURL(messages, seq) {
  const n = seq == null ? Date.now() : seq
  return BRIDGE_SCHEME + "msg?n=" + n + "&d=" + encodeURIComponent(JSON.stringify(messages))
}

function messagesFromBridgeURL(url) {
  const text = String(url || "")
  const match = text.match(/[?&]d=([^&]*)/)
  if (!match) return []
  let raw = match[1]
  try { raw = decodeURIComponent(raw) } catch (err) {}
  const data = JSON.parse(raw)
  return Array.isArray(data) ? data : [data]
}

function isBridgeURL(url) {
  return String(url || "").slice(0, BRIDGE_SCHEME.length).toLowerCase() === BRIDGE_SCHEME
}

function pushBankToPage(wv, payload) {
  if (!wv || typeof wv.evaluateJavaScript !== "function") return
  const js = "window.__applyBank(" + embedJSON(payload) + ");"
  try {
    const pending = wv.evaluateJavaScript(js, false)
    if (pending && typeof pending.catch === "function") pending.catch(err => logRuntimeError(err))
  } catch (err) {
    logRuntimeError(err)
  }
}

function requestURL(req) {
  try {
    if (!req) return ""
    if (typeof req === "string") return req
    if (req.url != null) return String(req.url)
  } catch (err) {}
  return ""
}

function handleBridgeRequest(wv, state, io, req, now, load) {
  const url = requestURL(req)
  if (!isBridgeURL(url)) return true
  let messages = []
  try {
    messages = messagesFromBridgeURL(url)
    applyMessages(state, messages, typeof now === "number" ? now : Date.now())
    io.writeState(state)
  } catch (err) {
    logRuntimeError(err)
    return false
  }
  let refresh = false
  for (let i = 0; i < messages.length; i++) {
    if (messages[i] && messages[i].kind === "cmd" && messages[i].type === "refreshBank") refresh = true
  }
  if (refresh) {
    const task = load ? load() : loadBank({
      inApp: true,
      now: Date.now(),
      fetchJSON: fetchQuestionsJSON,
      readCache: io.readCache,
      writeCache: io.writeCache
    })
    Promise.resolve(task).then(bank => {
      if (bank && bank.fetchedAt) state.bankFetchedAt = bank.fetchedAt
      try { io.writeState(state) } catch (err) { logRuntimeError(err) }
      pushBankToPage(wv, {
        questions: bank && bank.questions ? bank.questions : [],
        fetchedAt: bank && bank.fetchedAt ? bank.fetchedAt : 0,
        error: bank && bank.error ? bank.error : ""
      })
    }).catch(err => logRuntimeError(err))
  }
  return false
}

async function readFinalSnapshot(wv, state, io) {
  try {
    const evalPromise = wv.evaluateJavaScript("completion(exportSnapshot(session.state))", true).catch(err => {
      logRuntimeError(err)
      return null
    })
    const snap = await Promise.race([
      evalPromise,
      sleep(1500).then(() => null)
    ])
    if (!snap || typeof snap !== "object" || Array.isArray(snap)) return
    applyMessages(state, [{ kind: "state", state: snap }], Date.now())
    io.writeState(state)
  } catch (err) {
    logRuntimeError(err)
  }
}

async function presentApp(html, state, io) {
  const wv = new WebView()
  wv.shouldAllowRequest = (req) => handleBridgeRequest(wv, state, io, req)
  await wv.loadHTML(html)
  console.log("presenting")
  await wv.present(true)
  console.log("closed")
  await readFinalSnapshot(wv, state, io)
}

async function runWidget() {
  const now = Date.now()
  const io = fileDeps()
  const bank = await loadBank({
    inApp: false,
    now: now,
    fetchJSON: fetchQuestionsJSON,
    readCache: io.readCache,
    writeCache: io.writeCache
  })
  const state = coerceState(io.readState())
  if (bank.fetchedAt) state.bankFetchedAt = bank.fetchedAt
  const decision = questionForWidget(bank.questions, effectiveState(state, widgetParam()), now)
  if (decision.question) {
    state.current = decision.question.id
    if (decision.advanced) state.lastAdvancedAt = now
  }
  try { io.writeState(state) } catch (err) {}
  const model = buildWidgetModel(decision.question, widgetFamily(), {
    scriptName: scriptDisplayName(),
    refreshAfterDate: nextRefreshDate(state, now),
    emptyText: bank.questions.length ? "앱에서 한 번 실행해 주세요" : "문제를 받지 못했습니다"
  })
  const widget = new ListWidget()
  renderWidget(widget, model)
  Script.setWidget(widget)
}

async function runApp() {
  const now = Date.now()
  const io = fileDeps()
  const bank = await loadBank({
    inApp: true,
    now: now,
    fetchJSON: fetchQuestionsJSON,
    readCache: io.readCache,
    writeCache: io.writeCache
  })
  const state = coerceState(io.readState())
  if (bank.fetchedAt) state.bankFetchedAt = bank.fetchedAt
  const qid = queryQid()
  if (qid && bank.questions.some(q => q.id === qid)) {
    state.current = qid
    state.lastAdvancedAt = now
  }
  try { io.writeState(state) } catch (err) {}
  const html = buildHTML({
    questions: bank.questions,
    state: exportSnapshot(state),
    openId: qid,
    subjects: uniqueSubjects(bank.questions),
    fetchedAt: state.bankFetchedAt || 0,
    fromCache: !!bank.fromCache,
    bankError: bank.error || "",
    refreshChoices: REFRESH_CHOICES.slice()
  })
  console.log("bank loaded " + bank.questions.length)
  console.log("html length " + html.length)
  await presentApp(html, state, io)
}

function errorText(err) {
  if (!err) return "알 수 없는 오류"
  const message = err.message ? String(err.message) : String(err)
  const stack = err.stack ? String(err.stack) : ""
  if (!stack) return message
  if (stack.indexOf(message) !== -1) return stack
  return message + "\n" + stack
}

function logRuntimeError(err) {
  const text = errorText(err)
  try { console.log(text) } catch (e) {}
  try { console.error(text) } catch (e) {}
  return text
}

function renderFailureWidget() {
  try {
    const model = buildWidgetModel(null, widgetFamily(), {
      scriptName: scriptDisplayName(),
      refreshAfterDate: new Date(Date.now() + 15 * 60 * 1000),
      emptyText: "퀴즈를 불러오지 못했습니다"
    })
    const widget = new ListWidget()
    renderWidget(widget, model)
    Script.setWidget(widget)
  } catch (err) {
    logRuntimeError(err)
  }
}

async function showErrorAlert(err) {
  const text = errorText(err)
  const shown = text.length > 900 ? text.slice(0, 900) : text
  try {
    const alert = new Alert()
    alert.title = "퀴즈를 열지 못했습니다"
    alert.message = shown
    alert.addAction("확인")
    await alert.present()
  } catch (alertErr) {
    logRuntimeError(alertErr)
  }
}

async function main() {
  try {
    if (widgetRuntime()) await runWidget()
    else await runApp()
  } catch (err) {
    logRuntimeError(err)
    if (widgetRuntime()) renderFailureWidget()
    else await showErrorAlert(err)
  } finally {
    try { Script.complete() } catch (err) { logRuntimeError(err) }
  }
}

// Scriptable는 importModule 때문에 전역 module.exports가 항상 있다.
// typeof module 로 Node를 가리면 앱과 위젯에서 main()이 호출되지 않는다.
function isNodeRuntime() {
  return typeof process !== "undefined" && !!(process.versions && process.versions.node)
}

const api = {
  BANK_URL,
  EXTRA_BANK_URL,
  BANK_MAX_AGE_MS,
  REFRESH_CHOICES,
  blankState,
  clampRefresh,
  wrongCount,
  weightOf,
  questionWeight,
  questionStats,
  sourceGroup,
  mergeBanks,
  recordResult,
  uniqueIds,
  uniqueSubjects,
  toggleBookmark,
  resetStats,
  resetBookmarks,
  pickWeighted,
  filterPool,
  isRefreshDue,
  nextRefreshDate,
  parseWidgetParameter,
  effectiveState,
  questionForWidget,
  showQuestionState,
  answerQuestion,
  nextQuestion,
  exportSnapshot,
  mergeFromPage,
  applyMessages,
  coerceState,
  normalizeQuestions,
  shouldFetchBank,
  loadBank,
  stripBracket,
  truncate,
  shortSubject,
  widgetRunURL,
  buildWidgetModel,
  renderWidget,
  pageScript,
  buildHTML,
  embedJSON,
  isNodeRuntime,
  errorText,
  pageDependencies,
  bridgeURL,
  messagesFromBridgeURL,
  isBridgeURL,
  requestURL,
  handleBridgeRequest
}

if (isNodeRuntime()) {
  module.exports = api
} else {
  try {
    await main()
  } catch (err) {
    logRuntimeError(err)
    try {
      const alert = new Alert()
      alert.title = "퀴즈를 열지 못했습니다"
      alert.message = errorText(err).slice(0, 900)
      alert.addAction("확인")
      await alert.present()
    } catch (alertErr) {
      logRuntimeError(alertErr)
    }
    try { Script.complete() } catch (completeErr) { logRuntimeError(completeErr) }
  }
}
