import HafxUi
import SwiftUI

@main
struct HafxStudioApp: App {
    var body: some Scene {
        WindowGroup {
            StudioView()
                .ignoresSafeArea() // The shared screens keep clear of the notch and the keyboard themselves.
                .background(Color("LaunchBackground").ignoresSafeArea())
                .onOpenURL { Studio.shared.open(url: $0) }
        }
    }
}

/// Everything on screen is shared with the Android and desktop apps; see ui/src/iosMain.
private struct StudioView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        StudioKt.StudioViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
