import CoreText
import SwiftUI
import UIKit

/// The Crossbeat visual identity (spec 006, FR-001): every color, radius, spacing and font the
/// screens use is defined here. Views never write a literal color. The app is dark only.
enum Theme {
    // MARK: Colors

    enum Palette {
        /// Noite: the background.
        static let night = Color(rgb: 0x0B0F1A)
        /// Superfície: cards.
        static let surface = Color(rgb: 0x141A2B)
        /// Superfície 2: neutral buttons, chips and the tile behind the mark.
        static let surfaceRaised = Color(rgb: 0x1C2438)
        /// Contorno: dividers.
        static let outline = Color(rgb: 0x2A3247)
        /// Azul: the iPhone, the main action.
        static let blue = Color(rgb: 0x4F8CFF)
        /// Azul claro: highlighted text and links on the dark background, and the tab bar tint.
        static let blueLight = Color(rgb: 0x8DB4FF)
        /// Laranja: Android, highlights (find the watch) and warnings.
        static let orange = Color(rgb: 0xFF7A45)
        /// Pulso: main text.
        static let pulse = Color(rgb: 0xF2F4F8)
        /// Texto 2: secondary text. 9.1:1 on `surface`, 10:1 on `night`.
        static let textSecondary = Color(rgb: 0xB4BCCB)
        /// Texto 3: section labels (13 pt semibold or larger). 6.6:1 on `night`, 6:1 on `surface`.
        static let textTertiary = Color(rgb: 0x8F98AA)
        /// Sucesso: allowed, active.
        static let success = Color(rgb: 0x3DD68C)
        /// Perigo: errors. Only 4.4:1 as text on `surface`, so it is used for icons and fills
        /// (with `night` text on top, 4.9:1), never for small text.
        static let danger = Color(rgb: 0xE5484D)
        /// The pulse line of the mark and the camera shutter.
        static let white = Color(rgb: 0xFFFFFF)
        /// Behind the camera preview.
        static let black = Color(rgb: 0x000000)
    }

    // MARK: Metrics

    enum Radius {
        static let card: CGFloat = 24
        static let button: CGFloat = 20
        static let control: CGFloat = 12
        static let segment: CGFloat = 10
        static let thumbnail: CGFloat = 8
        /// Corner radius of the tile behind the mark, as a fraction of its side (230 / 1024).
        static let markTileRatio: CGFloat = 230.0 / 1024.0
    }

    enum Spacing {
        /// Side margin of a screen and the gap between its blocks.
        static let screen: CGFloat = 20
        /// Padding of a free-form card.
        static let card: CGFloat = 24
        /// Horizontal and vertical padding of a card made of rows.
        static let rowCardHorizontal: CGFloat = 20
        static let rowCardVertical: CGFloat = 8
        /// Gap between the elements of a card.
        static let item: CGFloat = 16
        /// Gap between a section label and its card.
        static let label: CGFloat = 10
        /// Horizontal padding inside a small control (a segment).
        static let control: CGFloat = 12
        static let small: CGFloat = 8
        static let tight: CGFloat = 4
    }

    enum Size {
        /// Smallest touch target.
        static let touch: CGFloat = 44
        static let row: CGFloat = 56
        static let prominentButton: CGFloat = 64
        static let button: CGFloat = 52
        static let mark: CGFloat = 56
        static let divider: CGFloat = 1
    }

    // MARK: Type

    /// Titles use Space Grotesk; everything else is the system font, by text style, so both
    /// follow Dynamic Type.
    enum Typography {
        /// Screen title: Space Grotesk 700, or the bold system font if the font is missing.
        static func title(size: CGFloat = 34, relativeTo style: Font.TextStyle = .largeTitle) -> Font {
            TitleFont.isAvailable
                ? .custom(TitleFont.name, size: size, relativeTo: style)
                : .system(style, weight: .bold)
        }

        /// A big number that does not scale with Dynamic Type (the camera countdown).
        static func display(size: CGFloat) -> Font {
            TitleFont.isAvailable
                ? .custom(TitleFont.name, fixedSize: size)
                : .system(size: size, weight: .bold)
        }

        static let cardTitle = Font.title3.weight(.semibold)
        static let headline = Font.headline
        static let row = Font.callout
        static let rowValue = Font.callout.weight(.semibold)
        static let secondary = Font.subheadline
        static let secondaryStrong = Font.subheadline.weight(.semibold)
        static let sectionLabel = Font.footnote.weight(.semibold)
        static let note = Font.footnote
        static let segment = Font.footnote.weight(.semibold)
        static let prominentButton = Font.body.weight(.bold)
        static let button = Font.callout.weight(.semibold)
        /// Letter spacing of the uppercase section labels.
        static let sectionLabelTracking: CGFloat = 0.5
    }

    // MARK: UIKit bars

    /// Colors of the bars SwiftUI draws through UIKit. Call once, before the first view appears.
    @MainActor
    static func applyBarAppearance() {
        let night = UIColor(Palette.night)
        let pulse = UIColor(Palette.pulse)

        let tabBar = UITabBarAppearance()
        tabBar.configureWithOpaqueBackground()
        tabBar.backgroundColor = night
        tabBar.shadowColor = UIColor(Palette.outline)
        let layouts = [tabBar.stackedLayoutAppearance, tabBar.inlineLayoutAppearance, tabBar.compactInlineLayoutAppearance]
        for layout in layouts {
            layout.normal.iconColor = UIColor(Palette.textTertiary)
            layout.normal.titleTextAttributes = [.foregroundColor: UIColor(Palette.textTertiary)]
            layout.selected.iconColor = UIColor(Palette.blueLight)
            layout.selected.titleTextAttributes = [.foregroundColor: UIColor(Palette.blueLight)]
        }
        UITabBar.appearance().standardAppearance = tabBar
        UITabBar.appearance().scrollEdgeAppearance = tabBar

        let navigationBar = UINavigationBarAppearance()
        navigationBar.configureWithOpaqueBackground()
        navigationBar.backgroundColor = night
        navigationBar.shadowColor = .clear
        navigationBar.titleTextAttributes = [.foregroundColor: pulse]
        navigationBar.largeTitleTextAttributes = [.foregroundColor: pulse]
        UINavigationBar.appearance().standardAppearance = navigationBar
        UINavigationBar.appearance().scrollEdgeAppearance = navigationBar
        UINavigationBar.appearance().compactAppearance = navigationBar
    }
}

/// Space Grotesk (SIL Open Font License 1.1, `Resources/Fonts/OFL.txt`), a variable font with
/// one weight axis. iOS lists its named instances under PostScript names derived from the
/// default one ("SpaceGrotesk-Light_Bold"), so the 700 instance is found by its weight instead
/// of by a fixed name.
private enum TitleFont {
    private static let family = "Space Grotesk"
    private static let fileName = "SpaceGrotesk"
    private static let weight: Double = 700
    /// The `wght` variation axis.
    private static let weightAxis = NSNumber(value: 0x7767_6874)

    /// PostScript name of the 700 instance, or `nil` when the font cannot be used: the titles
    /// then use the system font. `UIAppFonts` registers the file at launch; if that failed, try
    /// to register it once by hand.
    static let resolvedName: String? = {
        if let name = boldInstance() { return name }
        guard let url = Bundle.main.url(forResource: fileName, withExtension: "ttf") else { return nil }
        CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        return boldInstance()
    }()

    static var isAvailable: Bool { resolvedName != nil }
    static var name: String { resolvedName ?? "" }

    private static func boldInstance() -> String? {
        UIFont.fontNames(forFamilyName: family).first { name in
            guard let font = UIFont(name: name, size: 12) else { return false }
            let variation = CTFontCopyVariation(font as CTFont) as? [NSNumber: NSNumber]
            return variation?[weightAxis]?.doubleValue == weight
        }
    }
}

private extension Color {
    /// An opaque sRGB color from `0xRRGGBB`. Private to this file: tokens are the only colors.
    init(rgb: UInt32) {
        self.init(
            .sRGB,
            red: Double((rgb >> 16) & 0xFF) / 255,
            green: Double((rgb >> 8) & 0xFF) / 255,
            blue: Double(rgb & 0xFF) / 255,
            opacity: 1
        )
    }
}
