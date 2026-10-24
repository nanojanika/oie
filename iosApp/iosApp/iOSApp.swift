import SwiftUI
import FirebaseCore
import Shared

@main
struct iOSApp: App {
    init() {
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil {
            FirebaseApp.configure()
        }
        MainViewControllerKt.startIosApp(debug: debugBuild)
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
