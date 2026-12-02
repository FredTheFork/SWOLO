import SwiftUI

/// Shared primitives deliberately use native text styles and controls so Dynamic Type,
/// VoiceOver and system interaction feedback continue to work.
struct SWIdentity: View {
    let name: String
    var body: some View {
        HStack(spacing: SWTokens.spaceMd) {
            Text(String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1)).uppercased())
                .font(.headline).foregroundStyle(SWTokens.textPrimary)
                .frame(width: SWTokens.sizeAvatar, height: SWTokens.sizeAvatar)
                .background(SWTokens.surfaceMuted, in: Circle())
                .accessibilityHidden(true)
            Text(name).font(.headline)
        }
    }
}

struct SWPrimaryButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.headline)
            .frame(maxWidth: .infinity, minHeight: SWTokens.sizeControl)
            .foregroundStyle(SWTokens.onAction)
            .background(SWTokens.actionPrimary, in: Capsule())
            .opacity(!enabled ? 0.45 : configuration.isPressed ? 0.75 : 1)
    }
}

struct SWCardRow: ViewModifier {
    func body(content: Content) -> some View {
        content.padding(.vertical, SWTokens.spaceSm)
            .listRowBackground(SWTokens.surface)
            .listRowSeparator(.hidden)
    }
}
extension View {
    func swCardRow() -> some View { modifier(SWCardRow()) }
}

/// A common canvas for native lists and forms; row behavior remains system-native.
struct SWScreen: ViewModifier {
    func body(content: Content) -> some View {
        content.scrollContentBackground(.hidden)
            .background(SWTokens.background)
    }
}

/// Persistent field labels remain visible after the user enters text.
struct SWField<Content: View>: View {
    let title: String
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
            Text(title).font(.caption).foregroundStyle(SWTokens.textSecondary)
                .accessibilityHidden(true)
            content.accessibilityLabel(title)
        }.padding(.vertical, SWTokens.spaceXs)
    }
}

struct SWStatus: View {
    let text: String
    var body: some View {
        Text(text).font(.caption.weight(.medium))
            .foregroundStyle(SWTokens.textPrimary)
            .padding(.horizontal, SWTokens.spaceSm)
            .padding(.vertical, SWTokens.spaceXs)
            .background(SWTokens.surfaceMuted, in: Capsule())
            .fixedSize(horizontal: false, vertical: true)
    }
}

extension View {
    func swScreen() -> some View { modifier(SWScreen()) }
}

#if DEBUG
struct SWComponents_Previews: PreviewProvider {
    static var previews: some View {
        ForEach([ColorScheme.light, .dark], id: \.self) { scheme in
            VStack(alignment: .leading, spacing: SWTokens.spaceLg) {
                SWIdentity(name: "SWOLO")
                SWStatus(text: "Membership request pending")
                SWField(title: "Email") { TextField("Email", text: .constant("")) }
                Button("Sign in") {}.buttonStyle(SWPrimaryButtonStyle())
            }
            .padding(SWTokens.spaceXl)
            .background(SWTokens.background)
            .preferredColorScheme(scheme)
            .previewLayout(.sizeThatFits)
        }
    }
}
#endif
