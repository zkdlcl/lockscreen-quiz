import SwiftUI

struct QuizPlayView: View {
    @EnvironmentObject private var session: QuizSession
    let mode: QuizPlayMode

    @State private var questionID: Int?
    @State private var playlist: [Int] = []
    @State private var selected: Int?
    @State private var submitted = false
    @State private var didStart = false

    var body: some View {
        let question = questionID.flatMap { session.question(id: $0) }
        ZStack {
            QuizTheme.background.ignoresSafeArea()
            if let question {
                questionBody(question)
            } else {
                emptyState
            }
        }
        .navigationTitle(navigationTitle)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                if let questionID {
                    Button {
                        session.toggleBookmark(questionID)
                    } label: {
                        Image(systemName: session.isBookmarked(questionID) ? "bookmark.fill" : "bookmark")
                    }
                    .accessibilityLabel(session.isBookmarked(questionID) ? "북마크 해제" : "북마크")
                }
            }
        }
        .onAppear(perform: startIfNeeded)
        .onChange(of: session.focusQuestionID) { newValue in
            guard case .continuous = mode, let newValue else { return }
            session.focusQuestionID = nil
            show(newValue, syncWidget: true)
        }
    }

    private var navigationTitle: String {
        switch mode {
        case .continuous:
            return "퀴즈"
        case .playlist:
            return "다시 풀기"
        }
    }

    private var emptyState: some View {
        VStack(spacing: 12) {
            Text("문제를 불러오지 못했습니다.")
                .foregroundStyle(.white)
            Text("문제 은행 JSON이 앱 번들에 들어 있는지 확인해 주세요.")
                .font(.footnote)
                .foregroundStyle(QuizTheme.muted)
                .multilineTextAlignment(.center)
        }
        .padding(24)
    }

    private func questionBody(_ question: Question) -> some View {
        VStack(spacing: 0) {
            header(question)
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text(question.question)
                        .font(.title3.weight(.bold))
                        .foregroundStyle(.white)
                        .fixedSize(horizontal: false, vertical: true)

                    ForEach(Array(question.options.enumerated()), id: \.offset) { index, option in
                        optionButton(question: question, index: index, option: option)
                    }

                    if submitted {
                        explanationCard(question)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 16)
            }
            nextBar
        }
    }

    private func header(_ question: Question) -> some View {
        HStack(alignment: .center, spacing: 8) {
            Text("문제 #\(question.id) · \(session.questions.count)문항")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(QuizTheme.accent)
            if question.core {
                badge("핵심빈출", color: QuizTheme.gold)
            }
            if let subject = question.subject, !subject.isEmpty {
                badge(subject, color: QuizTheme.muted)
            }
            Spacer(minLength: 4)
            let wrong = session.wrongCount(question.id)
            if wrong > 0 {
                Text("오답 \(wrong)회")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(QuizTheme.wrong)
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
    }

    private func badge(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.caption2.weight(.bold))
            .foregroundStyle(color)
            .padding(.horizontal, 6)
            .padding(.vertical, 3)
            .background(color.opacity(0.15), in: RoundedRectangle(cornerRadius: 6))
    }

    private func optionButton(question: Question, index: Int, option: String) -> some View {
        let isCorrect = index == question.answer
        let isSelected = selected == index
        let border: Color = {
            guard submitted else { return isSelected ? QuizTheme.accent : Color(white: 0.2) }
            if isCorrect { return QuizTheme.correct }
            if isSelected { return QuizTheme.wrong }
            return Color(white: 0.17)
        }()
        let fill: Color = {
            guard submitted else { return QuizTheme.card }
            if isCorrect { return QuizTheme.correctFill }
            if isSelected { return QuizTheme.wrongFill }
            return QuizTheme.card
        }()

        return Button {
            guard !submitted else { return }
            selected = index
            submitted = true
            session.record(id: question.id, isCorrect: isCorrect)
        } label: {
            HStack(alignment: .top, spacing: 8) {
                Text("\(index + 1).")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(border)
                Text(option)
                    .font(.body)
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(14)
            .background(fill, in: RoundedRectangle(cornerRadius: 10))
            .overlay(
                RoundedRectangle(cornerRadius: 10)
                    .strokeBorder(border, lineWidth: 2)
            )
        }
        .buttonStyle(.plain)
        .disabled(submitted)
        .accessibilityLabel("\(index + 1)번 \(option)")
    }

    private func explanationCard(_ question: Question) -> some View {
        let correct = selected == question.answer
        return VStack(alignment: .leading, spacing: 8) {
            Text(correct ? "정답입니다" : "오답입니다")
                .font(.headline)
                .foregroundStyle(correct ? QuizTheme.correct : QuizTheme.wrong)
            if !correct {
                Text("정답 \(question.answer + 1)번 · \(question.answerText)")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
            }
            Text(question.explanation)
                .font(.subheadline)
                .foregroundStyle(Color(white: 0.93))
                .fixedSize(horizontal: false, vertical: true)
            if let source = question.source, !source.isEmpty {
                Text("출처: \(source)")
                    .font(.caption)
                    .foregroundStyle(QuizTheme.muted)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(red: 0.149, green: 0.196, blue: 0.220), in: RoundedRectangle(cornerRadius: 12))
    }

    private var nextBar: some View {
        Button(action: goToNext) {
            Text("다음 문제")
                .font(.body.weight(.bold))
                .foregroundStyle(Color.black.opacity(0.88))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
        }
        .buttonStyle(.borderedProminent)
        .tint(QuizTheme.accent)
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .background(QuizTheme.background)
    }

    private func startIfNeeded() {
        guard !didStart else { return }
        didStart = true
        switch mode {
        case .continuous:
            if let focus = session.focusQuestionID {
                session.focusQuestionID = nil
                show(focus, syncWidget: true)
            } else if let current = ProgressStore.currentQuestionID, session.question(id: current) != nil {
                show(current, syncWidget: false)
            } else if let next = QuizEngine.nextStudyQuestion(avoiding: nil) {
                show(next.id, syncWidget: true)
            }
        case .playlist(let ids, let startID):
            playlist = ids
            show(startID, syncWidget: true)
        }
    }

    private func show(_ id: Int, syncWidget: Bool) {
        questionID = id
        selected = nil
        submitted = false
        if syncWidget {
            session.showOnWidget(id)
        }
    }

    private func goToNext() {
        switch mode {
        case .continuous:
            let next = QuizEngine.nextStudyQuestion(avoiding: questionID)
            if let next {
                show(next.id, syncWidget: true)
            }
        case .playlist:
            guard !playlist.isEmpty else { return }
            let current = questionID.flatMap { playlist.firstIndex(of: $0) } ?? -1
            let nextIndex = (current + 1) % playlist.count
            show(playlist[nextIndex], syncWidget: true)
        }
    }
}
