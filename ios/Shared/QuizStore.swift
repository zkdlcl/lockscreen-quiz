import Foundation

enum AppGroup {
    static let identifier = "group.com.zkdlcl.lockscreenquiz"
    static let bankDirectoryName = "QuizBank"

    static var defaults: UserDefaults {
        UserDefaults(suiteName: identifier) ?? .standard
    }

    static var containerURL: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: identifier)
    }

    static var quizBankDirectory: URL? {
        containerURL?.appendingPathComponent(bankDirectoryName, isDirectory: true)
    }
}

enum QuizBankFile: String, CaseIterable {
    case questions = "questions.json"
    case yearFacts = "ihl_years_facts.json"
}

enum DeepLink {
    static let scheme = "lockscreenquiz"

    static func url(forQuestion id: Int) -> URL? {
        URL(string: "\(scheme)://question/\(id)")
    }

    /// `lockscreenquiz://question/<id>` 에서 문항 id를 꺼낸다.
    static func questionID(from url: URL) -> Int? {
        guard url.scheme?.lowercased() == scheme else { return nil }
        let parts = url.pathComponents.filter { $0 != "/" }
        if url.host?.lowercased() == "question", let first = parts.first, let id = Int(first), id > 0 {
            return id
        }
        if parts.count >= 2, parts[0].lowercased() == "question", let id = Int(parts[1]), id > 0 {
            return id
        }
        return nil
    }
}

enum WidgetKind {
    static let quiz = "LockscreenQuizWidget"
}

enum ProgressStore {
    static let minimumRefreshMinutes = 15
    static let refreshChoices = [15, 30, 60, 120, 360]

    private enum Key {
        static let bookmarks = "bookmarked_ids"
        static let currentQuestion = "current_question_id"
        static let lastAdvanced = "widget_last_advanced_at"
        static let source = "widget_question_source"
        static let category = "widget_category"
        static let refreshMinutes = "widget_refresh_minutes"

        static func wrong(_ id: Int) -> String { "wrong_\(id)" }
        static func solved(_ id: Int) -> String { "solved_\(id)" }
    }

    private static var defaults: UserDefaults { AppGroup.defaults }

    static func wrongCount(_ id: Int) -> Int {
        max(0, defaults.integer(forKey: Key.wrong(id)))
    }

    static func solvedCount(_ id: Int) -> Int {
        max(0, defaults.integer(forKey: Key.solved(id)))
    }

    /// Android `QuizRepository.recordResult`와 같다.
    /// 풀이 횟수는 항상 1 증가하고, 오답이면 오답 횟수 +1, 정답이면 오답 횟수를 1 줄인다.
    static func recordResult(id: Int, isCorrect: Bool) {
        let wrong = wrongCount(id)
        let solved = solvedCount(id)
        defaults.set(solved + 1, forKey: Key.solved(id))
        if !isCorrect {
            defaults.set(wrong + 1, forKey: Key.wrong(id))
        } else if wrong > 0 {
            defaults.set(wrong - 1, forKey: Key.wrong(id))
        }
        persist()
    }

    static func resetStats(questionIDs: [Int]) {
        for id in questionIDs {
            defaults.removeObject(forKey: Key.wrong(id))
            defaults.removeObject(forKey: Key.solved(id))
        }
        persist()
    }

    static var bookmarkedIDs: Set<Int> {
        let raw = defaults.array(forKey: Key.bookmarks) ?? []
        let ids = raw.compactMap { element -> Int? in
            if let value = element as? Int { return value }
            if let number = element as? NSNumber { return number.intValue }
            return nil
        }
        return Set(ids)
    }

    static func isBookmarked(_ id: Int) -> Bool {
        bookmarkedIDs.contains(id)
    }

    static func setBookmarked(_ id: Int, _ bookmarked: Bool) {
        var ids = bookmarkedIDs
        if bookmarked {
            ids.insert(id)
        } else {
            ids.remove(id)
        }
        defaults.set(ids.sorted(), forKey: Key.bookmarks)
        persist()
    }

    static func clearBookmarks() {
        defaults.removeObject(forKey: Key.bookmarks)
        persist()
    }

    static var currentQuestionID: Int? {
        guard defaults.object(forKey: Key.currentQuestion) != nil else { return nil }
        let id = defaults.integer(forKey: Key.currentQuestion)
        return id > 0 ? id : nil
    }

    static func setCurrentQuestionID(_ id: Int?) {
        if let id, id > 0 {
            defaults.set(id, forKey: Key.currentQuestion)
        } else {
            defaults.removeObject(forKey: Key.currentQuestion)
        }
        persist()
    }

    static var lastAdvancedAt: TimeInterval {
        defaults.double(forKey: Key.lastAdvanced)
    }

    static func markAdvancedNow() {
        defaults.set(Date().timeIntervalSince1970, forKey: Key.lastAdvanced)
        persist()
    }

    static var widgetSource: WidgetQuestionSource {
        let raw = defaults.string(forKey: Key.source) ?? WidgetQuestionSource.all.rawValue
        return WidgetQuestionSource(rawValue: raw) ?? .all
    }

    static func setWidgetSource(_ source: WidgetQuestionSource) {
        defaults.set(source.rawValue, forKey: Key.source)
        persist()
    }

    static var widgetCategory: String {
        defaults.string(forKey: Key.category) ?? ""
    }

    static func setWidgetCategory(_ category: String) {
        defaults.set(category, forKey: Key.category)
        persist()
    }

    static var refreshMinutes: Int {
        let stored = defaults.integer(forKey: Key.refreshMinutes)
        if stored <= 0 { return 30 }
        return max(minimumRefreshMinutes, stored)
    }

    static func setRefreshMinutes(_ minutes: Int) {
        defaults.set(max(minimumRefreshMinutes, minutes), forKey: Key.refreshMinutes)
        persist()
    }

    static func isRefreshDue(at now: Date = Date()) -> Bool {
        let last = lastAdvancedAt
        if last <= 0 { return true }
        return now.timeIntervalSince1970 - last >= TimeInterval(refreshMinutes * 60)
    }

    static func nextRefreshDate(at now: Date = Date()) -> Date {
        let interval = TimeInterval(refreshMinutes * 60)
        let last = lastAdvancedAt
        let anchor = last <= 0 ? now : Date(timeIntervalSince1970: last)
        let due = anchor.addingTimeInterval(interval)
        if due > now { return due }
        return now.addingTimeInterval(interval)
    }

    /// 지금 보고 있는 문항을 위젯과 맞추고, 간격이 지나기 전에는 타임라인이 다른 문제로 넘기지 않게 한다.
    static func noteQuestionShown(_ id: Int) {
        setCurrentQuestionID(id)
        markAdvancedNow()
    }

    private static func persist() {
        defaults.synchronize()
    }
}

enum QuizDataLoader {
    static func loadQuestions() -> [Question] {
        syncBundleToContainer()
        guard let data = data(for: .questions) else { return [] }
        return (try? JSONDecoder().decode([Question].self, from: data)) ?? []
    }

    static func loadYearFacts() -> YearFactsData {
        syncBundleToContainer()
        guard let data = data(for: .yearFacts) else { return YearFactsData() }
        return (try? JSONDecoder().decode(YearFactsData.self, from: data)) ?? YearFactsData()
    }

    /// 번들 JSON을 App Group `QuizBank/`로 복사한다.
    /// 컨테이너가 없으면(서명에 앱 그룹이 없는 빌드) 아무 것도 하지 않고, 호출측은 번들을 읽는다.
    static func syncBundleToContainer() {
        guard let directory = AppGroup.quizBankDirectory else { return }
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        } catch {
            return
        }
        for file in QuizBankFile.allCases {
            guard let source = bundleURL(for: file) else { continue }
            let destination = directory.appendingPathComponent(file.rawValue)
            if let sourceData = try? Data(contentsOf: source),
               let destinationData = try? Data(contentsOf: destination),
               sourceData == destinationData {
                continue
            }
            if FileManager.default.fileExists(atPath: destination.path) {
                try? FileManager.default.removeItem(at: destination)
            }
            try? FileManager.default.copyItem(at: source, to: destination)
        }
    }

    private static func data(for file: QuizBankFile) -> Data? {
        if let directory = AppGroup.quizBankDirectory {
            let url = directory.appendingPathComponent(file.rawValue)
            if let data = try? Data(contentsOf: url), !data.isEmpty {
                return data
            }
        }
        guard let url = bundleURL(for: file) else { return nil }
        return try? Data(contentsOf: url)
    }

    private static func bundleURL(for file: QuizBankFile) -> URL? {
        let name = (file.rawValue as NSString).deletingPathExtension
        let ext = (file.rawValue as NSString).pathExtension
        return Bundle.main.url(forResource: name, withExtension: ext)
    }
}

enum QuizEngine {
    static func uniqueSubjects(in questions: [Question]) -> [String] {
        uniqueStrings(questions.map { $0.subject ?? "" })
    }

    static func uniqueStrings(_ values: [String]) -> [String] {
        var seen: [String] = []
        for value in values {
            let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty || seen.contains(trimmed) { continue }
            seen.append(trimmed)
        }
        return seen
    }

    static func filteredPool(from questions: [Question]) -> [Question] {
        switch ProgressStore.widgetSource {
        case .all:
            return questions
        case .wrong:
            return questions.filter { ProgressStore.wrongCount($0.id) > 0 }
        case .category:
            let subject = ProgressStore.widgetCategory
            return questions.filter { $0.subject == subject }
        }
    }

    static func question(id: Int, in questions: [Question]) -> Question? {
        questions.first { $0.id == id }
    }

    /// 위젯이 지금 보여 줄 문항. 간격이 지났고 `advanceIfDue`일 때만 다음 문제로 넘긴다.
    static func questionForWidget(advanceIfDue: Bool) -> Question? {
        let questions = QuizDataLoader.loadQuestions()
        guard !questions.isEmpty else { return nil }
        let pool = filteredPool(from: questions)
        let source = pool.isEmpty ? questions : pool
        if advanceIfDue && ProgressStore.isRefreshDue() {
            return advance(in: source)
        }
        if let id = ProgressStore.currentQuestionID, let current = question(id: id, in: questions) {
            return current
        }
        return advance(in: source)
    }

    @discardableResult
    static func advanceCurrentQuestion() -> Question? {
        let questions = QuizDataLoader.loadQuestions()
        guard !questions.isEmpty else { return nil }
        let pool = filteredPool(from: questions)
        return advance(in: pool.isEmpty ? questions : pool)
    }

    /// 앱 퀴즈 탭의 「다음 문제」. Android와 같이 전체 은행에서 가중 추첨한다.
    static func nextStudyQuestion(avoiding lastID: Int?) -> Question? {
        let questions = QuizDataLoader.loadQuestions()
        return pickWeighted(from: questions, avoiding: lastID)
    }

    static func categoryLine(for question: Question) -> String {
        var parts: [String] = []
        if let subject = question.subject, !subject.isEmpty {
            parts.append(subject)
        }
        if question.core {
            parts.append("핵심빈출")
        }
        return parts.isEmpty ? "승진고시" : parts.joined(separator: " · ")
    }

    static func hintLine(for question: Question) -> String {
        if let source = question.source, !source.isEmpty {
            return source
        }
        return "보기 \(question.options.count)개"
    }

    @discardableResult
    private static func advance(in pool: [Question]) -> Question? {
        let next = pickWeighted(from: pool, avoiding: ProgressStore.currentQuestionID)
        if let next {
            ProgressStore.noteQuestionShown(next.id)
        }
        return next
    }

    /// `baseWeight = core ? 2 : 1`, `weight = baseWeight + wrongCount * 3`.
    static func pickWeighted(from questions: [Question], avoiding lastID: Int?) -> Question? {
        if questions.isEmpty { return nil }
        if questions.count == 1 { return questions[0] }

        var pool: [Question] = []
        pool.reserveCapacity(questions.count * 2)
        for question in questions {
            let weight = (question.core ? 2 : 1) + ProgressStore.wrongCount(question.id) * 3
            if weight > 0 {
                pool.append(contentsOf: repeatElement(question, count: weight))
            }
        }
        guard var chosen = pool.randomElement() else { return questions[0] }
        if let lastID {
            var attempts = 0
            while chosen.id == lastID && attempts < 10 {
                guard let another = pool.randomElement() else { break }
                chosen = another
                attempts += 1
            }
        }
        return chosen
    }
}
