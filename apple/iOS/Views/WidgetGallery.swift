#if DEBUG
import SwiftUI
import MhsCore

/// Debug builds only (`-screen widgets`, `-wpage 2`): the home screen widgets drawn at their real sizes, to look at
/// them in a simulator that can't place widgets. With `-at` and `-theme` it shows any moment and look.
struct WidgetGallery: View {
    @EnvironmentObject var model: AppModel

    private var content: WidgetContent {
        let now = Date()
        guard let tl = model.snap.timeline(now: now), let e = tl.entries.first else { return .waiting(now, options: model.snap.options) }
        return .make(e, mode: tl.mode, options: model.snap.options, now: now)
    }

    var body: some View {
        let c = content
        let page = UserDefaults.standard.integer(forKey: "wpage")
        ScrollView {
            VStack(spacing: 14) {
                if page <= 1 {
                    HStack(spacing: 14) {
                        tile(170, 170, c) { NowSmallView(c: c) }
                        tile(170, 170, c) { WeekSmallView(c: c) }
                    }
                    tile(364, 170, c) { NowMediumView(c: c) }
                    tile(364, 170, c) { ScheduleMediumView(c: c) }
                    tile(364, 170, c) { WeekMediumView(c: c) }
                } else {
                    tile(364, 382, c) { ScheduleLargeView(c: c) }
                }
            }.padding(.vertical, 12).frame(maxWidth: .infinity)
        }.background(Color(white: 0.45).ignoresSafeArea())
    }

    private func tile<V: View>(_ w: CGFloat, _ h: CGFloat, _ c: WidgetContent, @ViewBuilder _ view: () -> V) -> some View {
        view().padding(16).frame(width: w, height: h)
            .background(Palette.background(c.options.theme)).clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}
#endif
