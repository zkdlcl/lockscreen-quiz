import SwiftUI

struct YearFactsView: View {
    @EnvironmentObject private var session: QuizSession
    @State private var filter = "전체"

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(filters, id: \.self) { name in
                        Button {
                            filter = name
                        } label: {
                            Text(name)
                                .font(.caption.weight(filter == name ? .bold : .regular))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(filter == name ? Color(red: 0.098, green: 0.463, blue: 0.824) : QuizTheme.card)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
            }
            List {
                if filter == "보충" {
                    ForEach(Array(session.yearFacts.notInQuiz.enumerated()), id: \.offset) { _, item in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.yearText)
                                .font(.headline)
                                .foregroundStyle(QuizTheme.gold)
                            Text(item.event)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                            Text(item.note)
                                .font(.footnote)
                                .foregroundStyle(QuizTheme.muted)
                            Text("출처: \(item.source)")
                                .font(.caption2)
                                .foregroundStyle(QuizTheme.muted)
                        }
                        .padding(.vertical, 4)
                        .listRowBackground(QuizTheme.card)
                    }
                } else {
                    ForEach(filteredFacts) { fact in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(fact.yearText)
                                    .font(.headline)
                                    .foregroundStyle(QuizTheme.accent)
                                Text(fact.subject)
                                    .font(.caption)
                                    .foregroundStyle(QuizTheme.muted)
                                if fact.core {
                                    Text("핵심")
                                        .font(.caption2.weight(.bold))
                                        .foregroundStyle(QuizTheme.gold)
                                }
                                Spacer()
                                let wrong = session.wrongCount(fact.id)
                                if wrong > 0 {
                                    Text("오답 \(wrong)회")
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(QuizTheme.wrong)
                                }
                            }
                            Text(fact.event)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                            Text(fact.explanation)
                                .font(.footnote)
                                .foregroundStyle(Color(white: 0.86))
                            Text("출처: \(fact.source)")
                                .font(.caption2)
                                .foregroundStyle(QuizTheme.muted)
                        }
                        .padding(.vertical, 4)
                        .listRowBackground(QuizTheme.card)
                    }
                }
            }
            .scrollContentBackground(.hidden)
        }
        .background(QuizTheme.background)
        .navigationTitle("연도·법령 암기장")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var filters: [String] {
        var items = ["전체", "핵심빈출", "오답노트"]
        for subject in session.factSubjects where !items.contains(subject) {
            items.append(subject)
        }
        items.append("보충")
        return items
    }

    private var filteredFacts: [YearFact] {
        switch filter {
        case "핵심빈출":
            return session.yearFacts.facts.filter(\.core)
        case "오답노트":
            return session.yearFacts.facts.filter { session.wrongCount($0.id) > 0 }
        case "전체", "보충":
            return session.yearFacts.facts
        default:
            return session.yearFacts.facts.filter { $0.subject == filter }
        }
    }
}
