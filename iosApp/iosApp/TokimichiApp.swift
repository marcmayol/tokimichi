import SwiftUI
import ComposeApp

@main
struct TokimichiApp: App {
    init() {
        // Antes de pintar nada: si la app se abre tocando un aviso, iOS lo entrega ahora.
        MainViewControllerKt.startTokimichi()
    }

    var body: some Scene {
        WindowGroup {
            // Compose pinta hasta los bordes y se aparta solo de la isla, la barra y el teclado.
            ComposeView().ignoresSafeArea()
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
