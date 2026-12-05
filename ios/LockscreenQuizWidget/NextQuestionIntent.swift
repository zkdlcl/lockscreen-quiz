import AppIntents
import SwiftUI
import WidgetKit

/// 잠금화면 위젯 안의 「다음 문제」. 인터랙티브 위젯 버튼은 iOS 17부터라
/// 배포 타깃은 16을 유지하고, 이 타입은 17 이상에서만 쓴다.
@available(iOS 17.0, *)
struct NextQuestionIntent: AppIntent {
    static var title: LocalizedStringResource = "다음 문제"
    static var description = IntentDescription("잠금화면 퀴즈를 다음 문제로 넘깁니다.")
    static var openAppWhenRun: Bool = false
    static var isDiscoverable: Bool = false

    func perform() async throws -> some IntentResult {
        _ = QuizEngine.advanceCurrentQuestion()
        WidgetCenter.shared.reloadTimelines(ofKind: WidgetKind.quiz)
        return .result()
    }
}

@available(iOS 17.0, *)
struct NextQuestionButton: View {
    var body: some View {
        Button(intent: NextQuestionIntent()) {
            Text("다음 문제")
                .font(.caption2.weight(.semibold))
        }
        .buttonStyle(.plain)
    }
}
