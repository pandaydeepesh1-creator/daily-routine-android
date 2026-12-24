# Daily Routine — iPhone version

This is a separate native SwiftUI iOS app. Android source files remain unchanged.

## Build
The Xcode project is generated from `project.yml` with XcodeGen. Open `DailyRoutine.xcodeproj` after generation in Xcode, or use the GitHub Actions workflow to build for the iOS Simulator.

## iPhone behaviour
iOS does not permit an app to force-open over the lock screen like the Android overlay. The app uses local notifications; the user taps a notification to open the checklist. Tasks and preferences are stored locally on this iPhone and are independent of the Android installation.

App Store / TestFlight distribution requires Apple signing and an Apple Developer account. No credentials are stored in this repository.
