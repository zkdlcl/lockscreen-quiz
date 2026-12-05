import SwiftUI

@main
struct LockscreenQuizApp: App {
    @StateObject private var session = QuizSession()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(session)
                .preferredColorScheme(.dark)
                .onOpenURL { url in
                    session.open(url: url)
                }
        }
    }
}
