import SwiftUI
import MhsCore

/// The app's tabs: Now (Simple mode), Today (the day's schedule), Classes, Settings.
struct RootView: View {
    @EnvironmentObject var model: AppModel

    var body: some View {
        TabView {
            SimpleView().tabItem { Label("Now", systemImage: "clock") }
            TodayView().tabItem { Label("Today", systemImage: "calendar.day.timeline.left") }
            ClassesView().tabItem { Label("Classes", systemImage: "books.vertical") }
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape") }
        }
        .tint(Palette.accent(model.snap.options.accent, theme: "black"))
    }
}
