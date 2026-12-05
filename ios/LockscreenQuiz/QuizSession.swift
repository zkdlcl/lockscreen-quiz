import SwiftUI
import WidgetKit

@MainActor
final class QuizSession: ObservableObject {
    @Published var selectedTab: AppTab = .quiz
    @Published var focusQuestionID: Int?
    @Published private(set) var questions: [Question] = []
    @Published private(set) var yearFacts = YearFactsData()
    @Published private(set) var revision = 0

    init() {
        reloadBank()
    }

    func reloadBank() {
        questions = QuizDataLoader.loadQuestions()
        yearFacts = QuizDataLoader.loadYearFacts()
        revision += 1
    }

    var subjects: [String] {
        QuizEngine.uniqueSubjects(in: questions)
    }

    var factSubjects: [String] {
        QuizEngine.uniqueStrings(yearFacts.facts.map(\.subject))
    }

    var coreCount: Int {
        questions.filter(\.core).count
    }

    func wrongCount(_ id: Int) -> Int {
        ProgressStore.wrongCount(id)
    }

    func solvedCount(_ id: Int) -> Int {
        ProgressStore.solvedCount(id)
    }

    var wrongQuestions: [Question] {
        questions
            .filter { ProgressStore.wrongCount($0.id) > 0 }
            .sorted { ProgressStore.wrongCount($0.id) > ProgressStore.wrongCount($1.id) }
    }

    var bookmarkedQuestions: [Question] {
        let ids = ProgressStore.bookmarkedIDs
        return questions.filter { ids.contains($0.id) }
    }

    func isBookmarked(_ id: Int) -> Bool {
        ProgressStore.isBookmarked(id)
    }

    func toggleBookmark(_ id: Int) {
        ProgressStore.setBookmarked(id, !ProgressStore.isBookmarked(id))
        revision += 1
        WidgetCenter.shared.reloadAllTimelines()
    }

    func record(id: Int, isCorrect: Bool) {
        ProgressStore.recordResult(id: id, isCorrect: isCorrect)
        revision += 1
        WidgetCenter.shared.reloadAllTimelines()
    }

    func showOnWidget(_ id: Int) {
        ProgressStore.noteQuestionShown(id)
        WidgetCenter.shared.reloadAllTimelines()
    }

    func resetStats() {
        ProgressStore.resetStats(questionIDs: questions.map(\.id) + yearFacts.facts.map(\.id))
        revision += 1
        WidgetCenter.shared.reloadAllTimelines()
    }

    func clearBookmarks() {
        ProgressStore.clearBookmarks()
        revision += 1
    }

    func open(url: URL) {
        guard let id = DeepLink.questionID(from: url) else { return }
        guard questions.contains(where: { $0.id == id }) else { return }
        focusQuestionID = id
        selectedTab = .quiz
        showOnWidget(id)
    }

    func question(id: Int) -> Question? {
        questions.first { $0.id == id }
    }
}
