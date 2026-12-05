import Foundation

/// `questions.json` 한 요소. 키 이름은 Android `Question` / Gson과 같다.
/// `answer`는 `options`의 0부터 시작하는 인덱스다.
struct Question: Codable, Identifiable, Hashable, Sendable {
    let id: Int
    let question: String
    let options: [String]
    let answer: Int
    let explanation: String
    let subject: String?
    let source: String?
    let core: Bool

    enum CodingKeys: String, CodingKey {
        case id, question, options, answer, explanation, subject, source, core
    }

    init(
        id: Int,
        question: String,
        options: [String],
        answer: Int,
        explanation: String,
        subject: String?,
        source: String?,
        core: Bool
    ) {
        self.id = id
        self.question = question
        self.options = options
        self.answer = answer
        self.explanation = explanation
        self.subject = subject
        self.source = source
        self.core = core
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(Int.self, forKey: .id)
        question = try container.decode(String.self, forKey: .question)
        options = try container.decode([String].self, forKey: .options)
        answer = try container.decode(Int.self, forKey: .answer)
        explanation = try container.decodeIfPresent(String.self, forKey: .explanation) ?? ""
        subject = try container.decodeIfPresent(String.self, forKey: .subject)
        source = try container.decodeIfPresent(String.self, forKey: .source)
        core = try container.decodeIfPresent(Bool.self, forKey: .core) ?? false
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(id, forKey: .id)
        try container.encode(question, forKey: .question)
        try container.encode(options, forKey: .options)
        try container.encode(answer, forKey: .answer)
        try container.encode(explanation, forKey: .explanation)
        try container.encodeIfPresent(subject, forKey: .subject)
        try container.encodeIfPresent(source, forKey: .source)
        try container.encode(core, forKey: .core)
    }

    /// 위젯처럼 좁은 자리에서는 지문 앞의 `[과목]`을 빼 본문을 더 보여 준다.
    var widgetQuestionText: String {
        guard let subject, !subject.isEmpty else { return question }
        let prefix = "[\(subject)]"
        guard question.hasPrefix(prefix) else { return question }
        return String(question.dropFirst(prefix.count)).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var answerText: String {
        guard options.indices.contains(answer) else { return "" }
        return options[answer]
    }
}

/// `ihl_years_facts.json`의 `facts` 요소. Android `YearFact`와 같은 키.
struct YearFact: Codable, Identifiable, Hashable, Sendable {
    let id: Int
    let yearText: String
    let subject: String
    let event: String
    let explanation: String
    let source: String
    let core: Bool
    let inRepo: Bool

    enum CodingKeys: String, CodingKey {
        case id, yearText, subject, event, explanation, source, core, inRepo
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(Int.self, forKey: .id)
        yearText = try container.decodeIfPresent(String.self, forKey: .yearText) ?? ""
        subject = try container.decodeIfPresent(String.self, forKey: .subject) ?? ""
        event = try container.decodeIfPresent(String.self, forKey: .event) ?? ""
        explanation = try container.decodeIfPresent(String.self, forKey: .explanation) ?? ""
        source = try container.decodeIfPresent(String.self, forKey: .source) ?? ""
        core = try container.decodeIfPresent(Bool.self, forKey: .core) ?? false
        inRepo = try container.decodeIfPresent(Bool.self, forKey: .inRepo) ?? true
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(id, forKey: .id)
        try container.encode(yearText, forKey: .yearText)
        try container.encode(subject, forKey: .subject)
        try container.encode(event, forKey: .event)
        try container.encode(explanation, forKey: .explanation)
        try container.encode(source, forKey: .source)
        try container.encode(core, forKey: .core)
        try container.encode(inRepo, forKey: .inRepo)
    }
}

/// `ihl_years_facts.json`의 `notInQuiz` 요소. Android `NotInQuizFact`와 같은 키.
struct NotInQuizFact: Codable, Hashable, Sendable {
    let yearText: String
    let event: String
    let source: String
    let note: String
}

/// Android `YearFactsData`. `facts` / `notInQuiz`가 없어도 빈 배열로 읽는다.
struct YearFactsData: Codable, Equatable, Sendable {
    var facts: [YearFact]
    var notInQuiz: [NotInQuizFact]

    init(facts: [YearFact] = [], notInQuiz: [NotInQuizFact] = []) {
        self.facts = facts
        self.notInQuiz = notInQuiz
    }

    enum CodingKeys: String, CodingKey {
        case facts, notInQuiz
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        facts = try container.decodeIfPresent([YearFact].self, forKey: .facts) ?? []
        notInQuiz = try container.decodeIfPresent([NotInQuizFact].self, forKey: .notInQuiz) ?? []
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(facts, forKey: .facts)
        try container.encode(notInQuiz, forKey: .notInQuiz)
    }
}

enum WidgetQuestionSource: String, CaseIterable, Identifiable, Sendable {
    case all
    case wrong
    case category

    var id: String { rawValue }

    var label: String {
        switch self {
        case .all: return "전체"
        case .wrong: return "오답 집중"
        case .category: return "과목 지정"
        }
    }
}
