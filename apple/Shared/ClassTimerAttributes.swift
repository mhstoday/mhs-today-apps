import ActivityKit
import Foundation

/// The class timer's Live Activity: the class you're in and a countdown to the bell. The countdown ticks by itself
/// (it is a timer text), so the activity only needs an update when the class changes (at each bell).
struct ClassTimerAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var title: String          // "Chemistry", "B Lunch", "Passing period"
        var subtitle: String       // "Hour 3 · Day C"
        var next: String?          // "Next: Spanish 2 · 10:56 AM"
        var start: Date            // when this block began (for the progress bar)
        var end: Date              // the bell
        var blockColor: UInt32?    // the block's color dot
        var hasProgress: Bool      // false for passing periods and lunches
    }
    var school = "MHS Today"
}
