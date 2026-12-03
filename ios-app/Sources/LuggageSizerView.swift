import SwiftUI
import ARKit
import RealityKit

/// AR Luggage Sizer (ARKit + RealityKit).
///
/// Point the camera at your bag, let ARKit find surfaces, then tap the
/// bag's corners: two taps for LENGTH, two for WIDTH, two for HEIGHT.
/// Each pair's real-world distance comes from the raycast hit positions,
/// then the bag (largest side to largest limit) is checked against the
/// selected airline's carry-on limits.
///
/// AR tracking drift of ~1 cm is normal — a result within half an inch
/// of the limit is too close to call.
struct LuggageSizerView: View {
    struct AirlineLimit: Identifiable, Hashable {
        let id = UUID()
        let name: String
        let l, w, h: Double // inches
    }

    static let limits: [AirlineLimit] = [
        .init(name: "United / American / Delta (carry-on)", l: 22, w: 14, h: 9),
        .init(name: "Southwest (carry-on)", l: 24, w: 16, h: 10),
        .init(name: "Spirit / Frontier (personal item)", l: 18, w: 14, h: 8),
        .init(name: "JetBlue (carry-on)", l: 22, w: 14, h: 9)
    ]

    @State private var limit = LuggageSizerView.limits[0]
    @State private var points: [SIMD3<Float>] = []
    @State private var dimsInches: [String: Double] = [:]
    private let steps = ["LENGTH", "WIDTH", "HEIGHT"]

    private var nextStep: String? { steps.first { dimsInches[$0] == nil } }

    private var statusText: String {
        if let verdict { return verdict }
        let taps = 2 - (points.count % 2)
        return "Tap both ends of the bag's \(nextStep ?? "") (\(taps) tap(s) to go). Move slowly and keep the bag in good light."
    }

    private var verdict: String? {
        guard let l = dimsInches["LENGTH"], let w = dimsInches["WIDTH"], let h = dimsInches["HEIGHT"]
        else { return nil }
        let sorted = [l, w, h].sorted(by: >)
        let fits = sorted[0] <= limit.l && sorted[1] <= limit.w && sorted[2] <= limit.h
        return String(format: "📏 Your bag: %.1f × %.1f × %.1f in\nLimit (%@): %.0f × %.0f × %.0f in\n%@",
                      sorted[0], sorted[1], sorted[2], limit.name, limit.l, limit.w, limit.h,
                      fits ? "✅ FITS as a carry-on."
                           : "❌ TOO BIG for this airline's carry-on — check it or pick a smaller bag.")
    }

    var body: some View {
        ZStack(alignment: .top) {
            ARMeasureView { worldPos in
                points.append(worldPos)
                if points.count % 2 == 0 {
                    let a = points[points.count - 2]
                    let b = points[points.count - 1]
                    let cm = Double(simd_distance(a, b)) * 100.0
                    if let step = nextStep { dimsInches[step] = cm / 2.54 }
                }
            }
            VStack(spacing: 8) {
                Text(statusText)
                    .padding(12)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
                Picker("Airline", selection: $limit) {
                    ForEach(Self.limits) { l in Text(l.name).tag(l) }
                }
                .pickerStyle(.menu)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 10))
                if !points.isEmpty {
                    Button("Start over") { points = []; dimsInches = [:] }
                        .buttonStyle(.borderedProminent)
                }
            }
            .padding()
        }
        .navigationTitle("AR Luggage Sizer")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// RealityKit AR view that reports world positions for taps on real surfaces.
struct ARMeasureView: UIViewRepresentable {
    var onTapWorldPosition: (SIMD3<Float>) -> Void

    func makeUIView(context: Context) -> ARView {
        let arView = ARView(frame: .zero)
        let config = ARWorldTrackingConfiguration()
        config.planeDetection = [.horizontal, .vertical]
        arView.session.run(config)
        arView.addGestureRecognizer(
            UITapGestureRecognizer(target: context.coordinator,
                                   action: #selector(Coordinator.handleTap(_:))))
        context.coordinator.arView = arView
        context.coordinator.onTap = onTapWorldPosition
        return arView
    }

    func updateUIView(_ uiView: ARView, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator() }

    final class Coordinator: NSObject {
        weak var arView: ARView?
        var onTap: ((SIMD3<Float>) -> Void)?

        @objc func handleTap(_ sender: UITapGestureRecognizer) {
            guard let arView else { return }
            let location = sender.location(in: arView)
            guard let result = arView.raycast(from: location,
                                              allowing: .estimatedPlane,
                                              alignment: .any).first else { return }
            let t = result.worldTransform.columns.3
            let pos = SIMD3<Float>(t.x, t.y, t.z)

            // Drop a small sphere marker where the user tapped.
            let sphere = ModelEntity(
                mesh: .generateSphere(radius: 0.008),
                materials: [SimpleMaterial(color: .orange, isMetallic: false)])
            let anchor = AnchorEntity(world: pos)
            anchor.addChild(sphere)
            arView.scene.addAnchor(anchor)

            onTap?(pos)
        }
    }
}
