import SwiftUI
import WidgetKit

struct QuizEntry: TimelineEntry {
    let date: Date
    let questionID: Int?
    let questionText: String
    let category: String
    let hint: String
    let url: URL?

    static let placeholder = QuizEntry(
        date: Date(),
        questionID: nil,
        questionText: "승진고시 문제가 여기에 표시됩니다.",
        category: "승진고시",
        hint: "앱을 열면 문제 은행이 준비됩니다.",
        url: URL(string: "lockscreenquiz://")
    )

    static func make(advanceIfDue: Bool) -> QuizEntry {
        guard let question = QuizEngine.questionForWidget(advanceIfDue: advanceIfDue) else {
            return placeholder
        }
        return QuizEntry(
            date: Date(),
            questionID: question.id,
            questionText: question.widgetQuestionText,
            category: QuizEngine.categoryLine(for: question),
            hint: QuizEngine.hintLine(for: question),
            url: DeepLink.url(forQuestion: question.id)
        )
    }
}

struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> QuizEntry {
        .placeholder
    }

    func getSnapshot(in context: Context, completion: @escaping (QuizEntry) -> Void) {
        completion(.make(advanceIfDue: false))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<QuizEntry>) -> Void) {
        let entry = QuizEntry.make(advanceIfDue: !context.isPreview)
        let timeline = Timeline(entries: [entry], policy: .after(ProgressStore.nextRefreshDate()))
        completion(timeline)
    }
}

struct LockscreenQuizWidgetEntryView: View {
    @Environment(\.widgetFamily) private var family
    var entry: QuizEntry

    var body: some View {
        content
            .widgetURL(entry.url)
            .widgetContainerBackground()
    }

    @ViewBuilder
    private var content: some View {
        switch family {
        case .accessoryInline:
            Text("\(entry.category) · \(entry.questionText)")
                .lineLimit(1)
        case .accessoryCircular:
            circular
        case .accessoryRectangular:
            rectangular
        default:
            systemSmall
        }
    }

    private var circular: some View {
        VStack(spacing: 1) {
            Text(entry.questionID.map { "#\($0)" } ?? "퀴즈")
                .font(.headline.weight(.bold))
                .minimumScaleFactor(0.6)
            Text(shortCategory)
                .font(.system(size: 9))
                .lineLimit(2)
                .minimumScaleFactor(0.7)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var rectangular: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(entry.category)
                .font(.caption2.weight(.semibold))
                .lineLimit(1)
            Text(entry.questionText)
                .font(.caption2)
                .lineLimit(2)
            if #available(iOS 17.0, *) {
                NextQuestionButton()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private var systemSmall: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(entry.category)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
            Text(entry.questionText)
                .font(.footnote.weight(.semibold))
                .lineLimit(5)
            Text(entry.hint)
                .font(.caption2)
                .foregroundStyle(.secondary)
                .lineLimit(2)
            Spacer(minLength: 0)
            if #available(iOS 17.0, *) {
                NextQuestionButton()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private var shortCategory: String {
        let head = entry.category.split(separator: "·").first.map(String.init) ?? entry.category
        return head.trimmingCharacters(in: .whitespaces)
    }
}

struct LockscreenQuizWidget: Widget {
    let kind: String = WidgetKind.quiz

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: Provider()) { entry in
            LockscreenQuizWidgetEntryView(entry: entry)
        }
        .configurationDisplayName("승진고시 퀴즈")
        .description("잠금화면에 승진고시 문제와 과목을 보여 줍니다. 누르면 그 문제를 앱에서 풉니다.")
        .supportedFamilies([
            .accessoryRectangular,
            .accessoryInline,
            .accessoryCircular,
            .systemSmall
        ])
    }
}

@main
struct LockscreenQuizWidgetBundle: WidgetBundle {
    var body: some Widget {
        LockscreenQuizWidget()
    }
}

extension View {
    @ViewBuilder
    func widgetContainerBackground() -> some View {
        if #available(iOS 17.0, *) {
            containerBackground(for: .widget) {
                Color.clear
            }
        } else {
            self
        }
    }
}
