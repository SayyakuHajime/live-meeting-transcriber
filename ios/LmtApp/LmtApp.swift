import SwiftUI
import LmtProtocol

@main
struct LmtApp: App {
    @State private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            RootTabView(model: model)
                .preferredColorScheme(.dark)
                .tint(Tokens.paper)
                .onOpenURL { url in
                    model.handleIncomingURL(url)
                }
        }
    }
}

struct RootTabView: View {
    @Bindable var model: AppModel

    var body: some View {
        TabView(selection: $model.selectedTab) {
            HomeView(model: model)
                .tabItem {
                    Label("Home", systemImage: "waveform")
                }
                .tag(AppTab.home)

            MeetingsView(model: model)
                .tabItem {
                    Label("Meetings", systemImage: "doc.text")
                }
                .tag(AppTab.meetings)

            SettingsView(model: model)
                .tabItem {
                    Label("Settings", systemImage: "slider.horizontal.3")
                }
                .tag(AppTab.settings)
        }
        .toolbarBackground(Tokens.sumiRaised, for: .tabBar)
        .toolbarBackground(.visible, for: .tabBar)
        .fullScreenCover(isPresented: $model.showLiveSheet) {
            LiveView(model: model)
        }
        .sheet(isPresented: $model.showPairSheet) {
            PairView(model: model, initialLink: model.pendingDeepLink)
        }
    }
}
