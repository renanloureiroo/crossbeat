import SwiftUI

/// The frame of a screen: the night background, an optional Space Grotesk title and the blocks
/// of the screen in a scroll view. Tab roots pass a title and hide the navigation bar; pushed
/// screens pass `nil` and keep the bar.
struct Screen<Content: View>: View {
    let title: String?
    @ViewBuilder var content: Content

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Spacing.screen) {
                if let title {
                    Text(title)
                        .font(Theme.Typography.title())
                        .foregroundStyle(Theme.Palette.pulse)
                        .padding(.horizontal, Theme.Spacing.tight)
                        .accessibilityAddTraits(.isHeader)
                }
                content
            }
            .padding(.horizontal, Theme.Spacing.screen)
            .padding(.top, Theme.Spacing.item)
            .padding(.bottom, Theme.Spacing.card)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Theme.Palette.night)
        // Without a navigation bar the content would scroll under the status bar: cover it.
        .overlay(alignment: .top) {
            if title != nil {
                Theme.Palette.night
                    .ignoresSafeArea(edges: .top)
                    .frame(height: 0)
            }
        }
        .toolbar(title == nil ? .automatic : .hidden, for: .navigationBar)
        .toolbarBackground(Theme.Palette.night, for: .navigationBar, .tabBar)
    }
}

/// A free-form card.
struct Card<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.item) { content }
            .padding(Theme.Spacing.card)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.Palette.surface, in: RoundedRectangle(cornerRadius: Theme.Radius.card, style: .continuous))
    }
}

/// A card made of rows. Put a `RowDivider` between the rows.
struct RowCard<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(.horizontal, Theme.Spacing.rowCardHorizontal)
            .padding(.vertical, Theme.Spacing.rowCardVertical)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.Palette.surface, in: RoundedRectangle(cornerRadius: Theme.Radius.card, style: .continuous))
    }
}

struct RowDivider: View {
    var body: some View {
        Theme.Palette.outline
            .frame(height: Theme.Size.divider)
            .accessibilityHidden(true)
    }
}

/// A label on the left and anything on the right.
struct Row<Trailing: View>: View {
    let title: String
    var titleColor = Theme.Palette.pulse
    var minHeight = Theme.Size.row
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: Theme.Spacing.item) {
            Text(title)
                .font(Theme.Typography.row)
                .foregroundStyle(titleColor)
            Spacer(minLength: Theme.Spacing.small)
            trailing
        }
        .frame(minHeight: minHeight)
    }
}

/// The value on the right of a `Row`.
struct RowValue: View {
    let text: String
    var color = Theme.Palette.textSecondary
    var font = Theme.Typography.secondary

    var body: some View {
        Text(text)
            .font(font)
            .foregroundStyle(color)
            .multilineTextAlignment(.trailing)
    }
}

/// A section: an uppercase label, its content and an optional note below.
struct SectionBlock<Accessory: View, Content: View>: View {
    let title: String
    var note: String?
    @ViewBuilder var accessory: Accessory
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.label) {
            HStack(spacing: Theme.Spacing.small) {
                Text(title.uppercased())
                    .font(Theme.Typography.sectionLabel)
                    .tracking(Theme.Typography.sectionLabelTracking)
                    .foregroundStyle(Theme.Palette.textTertiary)
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityLabel(title)
                Spacer(minLength: 0)
                accessory
            }
            .padding(.horizontal, Theme.Spacing.tight)
            content
            if let note { Note(text: note) }
        }
    }
}

extension SectionBlock where Accessory == EmptyView {
    init(title: String, note: String? = nil, @ViewBuilder content: () -> Content) {
        self.init(title: title, note: note, accessory: { EmptyView() }, content: content)
    }
}

/// Small explanatory text under a card.
struct Note: View {
    let text: String

    var body: some View {
        Text(text)
            .font(Theme.Typography.note)
            .foregroundStyle(Theme.Palette.textSecondary)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, Theme.Spacing.tight)
    }
}

/// A warning or an error: a colored icon and the message in the secondary text color, so the
/// text keeps its contrast whatever the color of the icon.
struct Notice: View {
    enum Kind {
        case warning, error

        var symbol: String {
            switch self {
            case .warning: "exclamationmark.triangle.fill"
            case .error: "xmark.octagon.fill"
            }
        }

        var color: Color {
            switch self {
            case .warning: Theme.Palette.orange
            case .error: Theme.Palette.danger
            }
        }

        var accessibilityPrefix: String {
            switch self {
            case .warning: "Atenção"
            case .error: "Erro"
            }
        }
    }

    let kind: Kind
    let text: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.small) {
            Image(systemName: kind.symbol)
                .foregroundStyle(kind.color)
                .accessibilityHidden(true)
            Text(text)
                .foregroundStyle(Theme.Palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .font(Theme.Typography.note)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(kind.accessibilityPrefix): \(text)")
    }
}

/// A filled button: dark text on a brand color.
struct FilledButtonStyle: ButtonStyle {
    var fill = Theme.Palette.blue
    var height = Theme.Size.button
    var font = Theme.Typography.button
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Radius.button, style: .continuous)
        configuration.label
            .font(font)
            .multilineTextAlignment(.center)
            .foregroundStyle(isEnabled ? Theme.Palette.night : Theme.Palette.textTertiary)
            .padding(.horizontal, Theme.Spacing.screen)
            .padding(.vertical, Theme.Spacing.small)
            .frame(maxWidth: .infinity, minHeight: height)
            .background(isEnabled ? fill : Theme.Palette.surfaceRaised, in: shape)
            .contentShape(shape)
            .opacity(configuration.isPressed ? 0.75 : 1)
    }
}

/// A neutral button: light text on the raised surface.
struct NeutralButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Radius.button, style: .continuous)
        configuration.label
            .font(Theme.Typography.button)
            .multilineTextAlignment(.center)
            .foregroundStyle(isEnabled ? Theme.Palette.blueLight : Theme.Palette.textTertiary)
            .padding(.horizontal, Theme.Spacing.screen)
            .padding(.vertical, Theme.Spacing.small)
            .frame(maxWidth: .infinity, minHeight: Theme.Size.button)
            .background(Theme.Palette.surfaceRaised, in: shape)
            .contentShape(shape)
            .opacity(configuration.isPressed ? 0.75 : 1)
    }
}

/// A whole row that acts as a button.
struct RowButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.6 : 1)
    }
}

/// Two or three exclusive choices side by side (the source of a health type).
struct SegmentedChoice<Value: Hashable>: View {
    struct Option: Identifiable {
        let value: Value
        /// Short text shown in the segment.
        let label: String
        /// Full name read by VoiceOver.
        let accessibilityLabel: String

        var id: Value { value }
    }

    /// What is being chosen, for VoiceOver.
    let title: String
    let options: [Option]
    @Binding var selection: Value

    private static var inset: CGFloat { 3 }

    var body: some View {
        HStack(spacing: 0) {
            ForEach(options) { option in
                let isSelected = option.value == selection
                Button {
                    selection = option.value
                } label: {
                    Text(option.label)
                        .font(Theme.Typography.segment)
                        .foregroundStyle(isSelected ? Theme.Palette.night : Theme.Palette.textSecondary)
                        .padding(.horizontal, Theme.Spacing.control)
                        .frame(minHeight: Theme.Size.touch - Self.inset * 2)
                        .background(
                            isSelected ? Theme.Palette.blue : Theme.Palette.blue.opacity(0),
                            in: RoundedRectangle(cornerRadius: Theme.Radius.segment, style: .continuous)
                        )
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(title): \(option.accessibilityLabel)")
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .padding(Self.inset)
        .background(Theme.Palette.night, in: RoundedRectangle(cornerRadius: Theme.Radius.control, style: .continuous))
    }
}
