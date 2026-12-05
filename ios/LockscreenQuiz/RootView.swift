import SwiftUI

struct RootView: View {
    @EnvironmentObject private var session: QuizSession

    var body: some View {
        TabView(selection: $session.selectedTab) {
            NavigationStack {
                QuizPlayView(mode: .continuous)
            }
            .tabItem { Label("퀴즈", systemImage: "questionmark.circle") }
            .tag(AppTab.quiz)
            WrongNotebookView()
                .tabItem { Label("오답", systemImage: "xmark.circle") }
                .tag(AppTab.wrong)
            BookmarkListView()
                .tabItem { Label("북마크", systemImage: "bookmark") }
                .tag(AppTab.bookmarks)
            SettingsView()
                .tabItem { Label("설정", systemImage: "gearshape") }
                .tag(AppTab.settings)
        }
        .tint(QuizTheme.accent)
    }
}
