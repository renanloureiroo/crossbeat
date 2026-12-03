import SwiftUI

/// The Crossbeat mark: two crossed rings (blue for the iPhone, orange for Android) and a pulse
/// line across them. Drawn with shapes in the 1024-unit grid of the identity, so it is sharp at
/// any size and needs no image asset.
struct CrossbeatMark: View {
    var size: CGFloat = Theme.Size.mark
    /// Draws the rounded tile behind the mark, as on the app icon.
    var showsTile = true

    var body: some View {
        let scale = size / MarkGeometry.grid
        ZStack {
            if showsTile {
                RoundedRectangle(cornerRadius: size * Theme.Radius.markTileRatio, style: .continuous)
                    .fill(Theme.Palette.surfaceRaised)
            }
            MarkRing(centerX: MarkGeometry.leftRingX)
                .stroke(Theme.Palette.blue, lineWidth: MarkGeometry.ringStroke * scale)
            MarkRing(centerX: MarkGeometry.rightRingX)
                .stroke(Theme.Palette.orange, lineWidth: MarkGeometry.ringStroke * scale)
            MarkPulse()
                .stroke(
                    Theme.Palette.white,
                    style: StrokeStyle(lineWidth: MarkGeometry.pulseStroke * scale, lineCap: .round, lineJoin: .round)
                )
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// Coordinates of the mark in its 1024 x 1024 grid.
private enum MarkGeometry {
    static let grid: CGFloat = 1024
    static let centerY: CGFloat = 512
    static let leftRingX: CGFloat = 412
    static let rightRingX: CGFloat = 612
    static let ringRadius: CGFloat = 236
    static let ringStroke: CGFloat = 64
    static let pulseStroke: CGFloat = 56
    /// M150 512 H392 L436 418 L494 640 L548 330 L596 580 L628 512 H874
    static let pulse: [CGPoint] = [
        CGPoint(x: 150, y: 512), CGPoint(x: 392, y: 512), CGPoint(x: 436, y: 418),
        CGPoint(x: 494, y: 640), CGPoint(x: 548, y: 330), CGPoint(x: 596, y: 580),
        CGPoint(x: 628, y: 512), CGPoint(x: 874, y: 512),
    ]
}

private struct MarkRing: Shape {
    let centerX: CGFloat

    func path(in rect: CGRect) -> Path {
        let scale = rect.width / MarkGeometry.grid
        let radius = MarkGeometry.ringRadius * scale
        let center = CGPoint(x: rect.minX + centerX * scale, y: rect.minY + MarkGeometry.centerY * scale)
        return Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2))
    }
}

private struct MarkPulse: Shape {
    func path(in rect: CGRect) -> Path {
        let scale = rect.width / MarkGeometry.grid
        var path = Path()
        path.addLines(MarkGeometry.pulse.map { CGPoint(x: rect.minX + $0.x * scale, y: rect.minY + $0.y * scale) })
        return path
    }
}
