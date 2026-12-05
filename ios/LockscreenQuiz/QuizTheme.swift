import SwiftUI

enum QuizTheme {
    static let background = Color(red: 0.071, green: 0.071, blue: 0.071)
    static let card = Color(red: 0.118, green: 0.118, blue: 0.118)
    static let accent = Color(red: 0.565, green: 0.792, blue: 0.976)
    static let correct = Color(red: 0.298, green: 0.686, blue: 0.314)
    static let correctFill = Color(red: 0.106, green: 0.200, blue: 0.125)
    static let wrong = Color(red: 0.898, green: 0.224, blue: 0.208)
    static let wrongFill = Color(red: 0.231, green: 0.102, blue: 0.102)
    static let muted = Color(red: 0.690, green: 0.745, blue: 0.773)
    static let gold = Color(red: 1.0, green: 0.835, blue: 0.310)
}

enum AppTab: Hashable {
    case quiz
    case wrong
    case bookmarks
    case settings
}

enum QuizPlayMode {
    /// 전체 은행에서 가중 추첨으로 다음 문제를 고른다.
    case continuous
    /// 오답 노트·북마크처럼 정해진 문항만 순서대로 다시 푼다.
    case playlist(ids: [Int], startID: Int)
}
