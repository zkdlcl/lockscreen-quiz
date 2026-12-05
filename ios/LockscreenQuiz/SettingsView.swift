import SwiftUI
import WidgetKit

struct SettingsView: View {
    @EnvironmentObject private var session: QuizSession
    @State private var source: WidgetQuestionSource = ProgressStore.widgetSource
    @State private var category: String = ProgressStore.widgetCategory
    @State private var refreshMinutes: Int = ProgressStore.refreshMinutes
    @State private var confirmReset = false

    var body: some View {
        NavigationStack {
            Form {
                Section("문제 은행") {
                    LabeledContent("전체", value: "\(session.questions.count)문항")
                    LabeledContent("핵심 빈출", value: "\(session.coreCount)문항")
                    LabeledContent("오답", value: "\(session.wrongQuestions.count)문항")
                    LabeledContent("북마크", value: "\(session.bookmarkedQuestions.count)문항")
                    LabeledContent("연도 팩트", value: "\(session.yearFacts.facts.count)개")
                    LabeledContent("보충", value: "\(session.yearFacts.notInQuiz.count)개")
                    NavigationLink("연도·법령 암기장") {
                        YearFactsView()
                    }
                }

                Section {
                    Picker("출제 범위", selection: $source) {
                        ForEach(WidgetQuestionSource.allCases) { item in
                            Text(item.label).tag(item)
                        }
                    }
                    if source == .category {
                        Picker("과목", selection: $category) {
                            ForEach(session.subjects, id: \.self) { subject in
                                Text(subject).tag(subject)
                            }
                        }
                    }
                    Picker("새로고침", selection: $refreshMinutes) {
                        ForEach(ProgressStore.refreshChoices, id: \.self) { minutes in
                            Text(refreshLabel(minutes)).tag(minutes)
                        }
                    }
                } header: {
                    Text("잠금화면 위젯")
                } footer: {
                    Text("범위에 맞는 문제를 가중 추첨합니다. 오답이 없거나 과목이 비어 있으면 전체 문항을 냅니다. iOS는 요청한 간격보다 늦게 위젯을 다시 그릴 수 있습니다. 위젯의 「다음 문제」는 iOS 17 이상에서 바로 넘깁니다.")
                }

                Section("학습 기록") {
                    Button("오답·풀이 기록 초기화", role: .destructive) {
                        confirmReset = true
                    }
                    Button("북마크 모두 지우기", role: .destructive) {
                        session.clearBookmarks()
                    }
                }

                Section("잠금화면에서 열기") {
                    Text("위젯을 누르면 lockscreenquiz://question/<번호> 로 그 문제가 열립니다. 잠금화면 전체를 퀴즈로 바꾸는 기능은 iOS에서 제공하지 않습니다.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    Text("위젯 추가: 잠금화면을 길게 눌러 사용자화 → 잠금화면 → 위젯 추가 → 승진고시 퀴즈. 사각형·한 줄·원형 또는 홈 화면 작은 위젯을 고릅니다.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .scrollContentBackground(.hidden)
            .background(QuizTheme.background)
            .navigationTitle("설정")
            .navigationBarTitleDisplayMode(.inline)
            .onAppear(perform: alignCategory)
            .onChange(of: source) { newValue in
                applySource(newValue)
            }
            .onChange(of: category) { newValue in
                guard source == .category else { return }
                guard newValue != ProgressStore.widgetCategory else { return }
                ProgressStore.setWidgetCategory(newValue)
                _ = QuizEngine.advanceCurrentQuestion()
                WidgetCenter.shared.reloadAllTimelines()
            }
            .onChange(of: refreshMinutes) { newValue in
                ProgressStore.setRefreshMinutes(newValue)
                WidgetCenter.shared.reloadAllTimelines()
            }
            .confirmationDialog(
                "오답 횟수와 풀이 횟수를 지울까요?",
                isPresented: $confirmReset,
                titleVisibility: .visible
            ) {
                Button("초기화", role: .destructive) {
                    session.resetStats()
                }
                Button("취소", role: .cancel) {}
            }
        }
    }

    private func alignCategory() {
        if category.isEmpty, let first = session.subjects.first {
            category = first
        }
        if !ProgressStore.refreshChoices.contains(refreshMinutes) {
            refreshMinutes = 30
        }
    }

    private func applySource(_ newValue: WidgetQuestionSource) {
        var chosen = category
        if newValue == .category, chosen.isEmpty, let first = session.subjects.first {
            chosen = first
        }
        ProgressStore.setWidgetSource(newValue)
        if newValue == .category {
            ProgressStore.setWidgetCategory(chosen)
        }
        if chosen != category {
            category = chosen
        }
        _ = QuizEngine.advanceCurrentQuestion()
        WidgetCenter.shared.reloadAllTimelines()
    }

    private func refreshLabel(_ minutes: Int) -> String {
        if minutes < 60 { return "\(minutes)분" }
        return "\(minutes / 60)시간"
    }
}
