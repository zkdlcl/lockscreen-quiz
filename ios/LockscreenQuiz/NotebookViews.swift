import SwiftUI

struct WrongNotebookView: View {
    @EnvironmentObject private var session: QuizSession

    var body: some View {
        NavigationStack {
            questionList(
                title: "오답노트",
                questions: session.wrongQuestions,
                emptyTitle: "틀린 문제가 없습니다",
                emptyDetail: "퀴즈에서 틀린 문항이 여기 모입니다. 맞히면 Android와 같이 오답 횟수가 하나씩 줄어 0이 되면 목록에서 빠집니다.",
                countText: { "오답 \(session.wrongCount($0.id))회" }
            )
        }
    }
}

struct BookmarkListView: View {
    @EnvironmentObject private var session: QuizSession

    var body: some View {
        NavigationStack {
            questionList(
                title: "북마크",
                questions: session.bookmarkedQuestions,
                emptyTitle: "북마크가 없습니다",
                emptyDetail: "퀴즈 화면 오른쪽 위의 책갈피로 문항을 남겨 두면 여기서 다시 볼 수 있습니다.",
                countText: { question in
                    session.isBookmarked(question.id) ? "저장됨" : ""
                }
            )
        }
    }
}

private struct QuestionListContainer: View {
    let title: String
    let questions: [Question]
    let emptyTitle: String
    let emptyDetail: String
    let countText: (Question) -> String

    var body: some View {
        Group {
            if questions.isEmpty {
                VStack(spacing: 10) {
                    Text(emptyTitle)
                        .font(.headline)
                        .foregroundStyle(.white)
                    Text(emptyDetail)
                        .font(.subheadline)
                        .foregroundStyle(QuizTheme.muted)
                        .multilineTextAlignment(.center)
                }
                .padding(28)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(QuizTheme.background)
            } else {
                List(questions) { question in
                    NavigationLink {
                        QuizPlayView(mode: .playlist(ids: questions.map(\.id), startID: question.id))
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(question.subject ?? "과목 없음")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(QuizTheme.accent)
                                if question.core {
                                    Text("핵심")
                                        .font(.caption2.weight(.bold))
                                        .foregroundStyle(QuizTheme.gold)
                                }
                                Spacer()
                                Text(countText(question))
                                    .font(.caption)
                                    .foregroundStyle(QuizTheme.wrong)
                            }
                            Text(question.widgetQuestionText)
                                .font(.subheadline)
                                .foregroundStyle(.white)
                                .lineLimit(3)
                        }
                        .padding(.vertical, 4)
                    }
                    .listRowBackground(QuizTheme.card)
                }
                .scrollContentBackground(.hidden)
                .background(QuizTheme.background)
            }
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }
}

private extension WrongNotebookView {
    func questionList(
        title: String,
        questions: [Question],
        emptyTitle: String,
        emptyDetail: String,
        countText: @escaping (Question) -> String
    ) -> some View {
        QuestionListContainer(
            title: title,
            questions: questions,
            emptyTitle: emptyTitle,
            emptyDetail: emptyDetail,
            countText: countText
        )
    }
}

private extension BookmarkListView {
    func questionList(
        title: String,
        questions: [Question],
        emptyTitle: String,
        emptyDetail: String,
        countText: @escaping (Question) -> String
    ) -> some View {
        QuestionListContainer(
            title: title,
            questions: questions,
            emptyTitle: emptyTitle,
            emptyDetail: emptyDetail,
            countText: countText
        )
    }
}
