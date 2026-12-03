import SwiftUI

/// Dates from the API are UTC ISO 8601. Preserve unknown formats instead of guessing.
func swDisplayDate(_ value: String) -> String {
    guard !value.isEmpty else { return value }
    let parser = ISO8601DateFormatter()
    parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    var date = parser.date(from: value)
    if date == nil {
        parser.formatOptions = [.withInternetDateTime]
        date = parser.date(from: value)
    }
    guard let date = date else { return value }
    let formatter = DateFormatter()
    formatter.dateStyle = .medium; formatter.timeStyle = .short
    return formatter.string(from: date)
}

/// Shared primitives deliberately use native text styles and controls so Dynamic Type,
/// VoiceOver and system interaction feedback continue to work.
struct SWIdentity: View {
    let name: String
    var subtitle: String = ""
    var body: some View {
        HStack(alignment: .center, spacing: SWTokens.spaceMd) {
            Text(String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1)).uppercased())
                .font(SWType.section).foregroundStyle(SWTokens.textPrimary)
                .frame(width: SWTokens.sizeAvatar, height: SWTokens.sizeAvatar)
                .background(SWTokens.surfaceMuted, in: Circle())
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                Text(name).font(SWType.subsection).fixedSize(horizontal: false, vertical: true)
                if !subtitle.isEmpty {
                    Text(subtitle).font(SWType.metadata).foregroundStyle(SWTokens.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Compact discovery identity; the server controls whether a location is present.
struct SWPersonIdentity: View {
    let name: String
    let username: String
    let location: String
    var body: some View {
        HStack(alignment: .top, spacing: SWTokens.spaceMd) {
            Text(String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1)).uppercased())
                .font(SWType.section).foregroundStyle(SWTokens.textPrimary)
                .frame(width: SWTokens.sizeAvatar, height: SWTokens.sizeAvatar)
                .background(SWTokens.surfaceMuted, in: Circle()).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                Text(name).font(SWType.section).fixedSize(horizontal: false, vertical: true)
                if !username.isEmpty { Text("@\(username)").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary) }
                if !location.isEmpty { Text(location).font(SWType.supporting).foregroundStyle(SWTokens.textSecondary) }
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Discovery keeps relationship state visible without implying that a request is already accepted.
struct SWPeopleCard: View {
    let name: String
    let username: String
    let location: String
    let status: String
    let busy: Bool
    let onFollow: () -> Void
    let onBlock: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            SWPersonIdentity(name: name, username: username, location: location)
            if status == "pending" { SWStatus(text: "Follow request pending") }
            else if status == "accepted" { SWStatus(text: "Following") }
            if status.isEmpty {
                Button("Follow", action: onFollow).buttonStyle(SWPrimaryButtonStyle()).disabled(busy)
                    .accessibilityLabel("Follow \(name)")
            } else {
                Button(status == "pending" ? "Cancel request" : "Unfollow", action: onFollow).disabled(busy)
                    .accessibilityLabel("\(status == "pending" ? "Cancel request to" : "Unfollow") \(name)")
            }
            Button("Block", role: .destructive, action: onBlock).disabled(busy)
                .accessibilityLabel("Block \(name)")
        }
    }
}

/// A text-only post: identity and real content stay primary; the like action is native.
struct SWPost: View {
    let author: String
    let timestamp: String
    let content: String
    let likes: Int
    let busy: Bool
    let onLike: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceMd) {
            SWIdentity(name: author, subtitle: timestamp)
            Text(content).font(SWType.body).fixedSize(horizontal: false, vertical: true)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: SWTokens.spaceMd) {
                    Text(likes == 1 ? "1 like" : "\(likes) likes").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
                    Spacer(minLength: SWTokens.spaceSm)
                    Button(action: onLike) { Label("Like", systemImage: "heart") }.disabled(busy).accessibilityLabel("Like post by \(author)")
                }
                VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                    Text(likes == 1 ? "1 like" : "\(likes) likes").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
                    Button(action: onLike) { Label("Like", systemImage: "heart") }.disabled(busy).accessibilityLabel("Like post by \(author)")
                }
            }.buttonStyle(.borderless)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A content summary uses only supplied information; empty metadata is omitted.
struct SWListingSummary: View {
    let title: String
    let detail: String
    let metadata: [String]
    var titleAccessibilityName: String? = nil
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            Text(title).font(SWType.section).fixedSize(horizontal: false, vertical: true)
                .accessibilityLabel(titleAccessibilityName ?? title)
            ForEach(Array(metadata.filter { !$0.isEmpty }.enumerated()), id: \.offset) { _, value in
                Text(value).font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if !detail.isEmpty { Text(detail).font(SWType.body).fixedSize(horizontal: false, vertical: true) }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Show only server-provided event details; cancellation is a text state, not a colour cue.
struct SWEventSummary: View {
    let title: String
    let detail: String
    let start: String
    let location: String
    let confirmedCount: Int?
    let isCancelled: Bool
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            if isCancelled { SWStatus(text: "Event cancelled") }
            SWListingSummary(title: title, detail: detail,
                             metadata: [start, location, confirmedCount.map { "\($0) confirmed" } ?? ""])
        }
    }
}

/// A server-provided registration summary, including redacted event titles when necessary.
struct SWRegistrationRow: View {
    let title: String
    let start: String
    let status: String
    let position: Int
    let busy: Bool
    let onCancel: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            SWListingSummary(title: title, detail: "", metadata: [start], titleAccessibilityName: "Registration \(position): \(title)")
            SWStatus(text: status.capitalized)
            Button("Cancel registration", role: .destructive, action: onCancel).disabled(busy)
                .accessibilityLabel("Cancel registration \(position) for \(title)")
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A secondary native action for repeated listing rows; the screen's main CTA stays primary.
struct SWOutlinedAction: View {
    let title: String
    let accessibilityName: String
    let enabled: Bool
    let action: () -> Void
    var body: some View {
        Button(title, action: action).buttonStyle(.bordered).buttonBorderShape(.capsule)
            .controlSize(.large).frame(minHeight: SWTokens.sizeControl)
            .disabled(!enabled).accessibilityLabel(accessibilityName)
    }
}

/// The draft row keeps local, unconfirmed and server-confirmed states distinct.
struct SWDraftRow: View {
    let content: String
    let state: String
    let error: String
    let position: Int
    let busy: Bool
    let onEdit: () -> Void
    let onSubmit: () -> Void
    let onRemove: () -> Void

    private var status: String {
        switch state {
        case "confirmed": return "Published · server confirmed"
        case "draft": return "Local draft · not sent"
        case "sending": return "Submission outcome unknown · retry safely"
        case "conflict": return "Needs attention · cannot retry this operation"
        default: return "Not confirmed · retry safely"
        }
    }
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            Text(content).font(SWType.body).fixedSize(horizontal: false, vertical: true)
                .accessibilityLabel("Local copy \(position): \(content)")
            SWStatus(text: status)
            if !error.isEmpty {
                Text(error).font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if state != "confirmed" && state != "conflict" {
                let action = state == "draft" ? "Submit" : "Retry"
                SWOutlinedAction(title: action, accessibilityName: "\(action) local draft \(position)", enabled: !busy, action: onSubmit)
            }
            if state == "draft" {
                Button("Edit", action: onEdit).disabled(busy).accessibilityLabel("Edit local draft \(position)")
            }
            Button("Remove local copy", role: .destructive, action: onRemove).disabled(busy)
                .accessibilityLabel("Remove local copy of draft \(position)")
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A pending ownership offer keeps its decision actions distinct from the club identity.
struct SWOwnershipOffer: View {
    let clubName: String
    let isCandidate: Bool
    let busy: Bool
    let onReview: () -> Void
    let onDecline: () -> Void
    let onCancel: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            Text(clubName).font(SWType.section).fixedSize(horizontal: false, vertical: true)
            Text(isCandidate ? "You have been invited to become owner." : "Waiting for the invited member to decide.")
                .font(SWType.body).fixedSize(horizontal: false, vertical: true)
            if isCandidate {
                SWOutlinedAction(title: "Review and accept", accessibilityName: "Review ownership offer for \(clubName)", enabled: !busy, action: onReview)
                Button("Decline", role: .destructive, action: onDecline).disabled(busy)
                    .accessibilityLabel("Decline ownership offer for \(clubName)")
            } else {
                Button("Cancel offer", role: .destructive, action: onCancel).disabled(busy)
                    .accessibilityLabel("Cancel ownership offer for \(clubName)")
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A notification keeps its native read action separate from its text content.
struct SWNotification: View {
    let title: String
    let message: String
    let timestamp: String
    let isRead: Bool
    let busy: Bool
    let onMarkRead: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            if !isRead { SWStatus(text: "Unread") }
            Text(title).font(SWType.subsection).fixedSize(horizontal: false, vertical: true)
            if !message.isEmpty { Text(message).font(SWType.body).fixedSize(horizontal: false, vertical: true) }
            if !timestamp.isEmpty {
                Text(timestamp).font(SWType.metadata).foregroundStyle(SWTokens.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if !isRead {
                Button("Mark as read", action: onMarkRead)
                    .frame(minHeight: SWTokens.sizeControl).disabled(busy)
                    .accessibilityLabel("Mark \(title) as read")
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A quiet state treatment for empty and unavailable content, without decorative imagery.
struct SWContentState: View {
    let message: String
    var loading = false
    var retry: (() -> Void)? = nil
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
            if loading { ProgressView(message) }
            else {
                Text(message).font(SWType.body).foregroundStyle(SWTokens.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                if let retry = retry { Button("Try again", action: retry).frame(minHeight: SWTokens.sizeControl) }
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The profile header displays only the account data the server supplied.
struct SWProfileHeader: View {
    let name: String
    let username: String
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceLg) {
            Text(String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1)).uppercased())
                .font(SWType.screen).foregroundStyle(SWTokens.identityText)
                .frame(width: SWTokens.sizeProfileAvatar, height: SWTokens.sizeProfileAvatar)
                .background(SWTokens.identityMark, in: Circle())
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                Text(name).font(SWType.display).foregroundStyle(SWTokens.identityText)
                    .fixedSize(horizontal: false, vertical: true)
                if !username.isEmpty {
                    Text("@\(username)").font(SWType.supporting).foregroundStyle(SWTokens.identitySecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(SWTokens.spaceXl)
        .background(SWTokens.identitySurface, in: RoundedRectangle(cornerRadius: SWTokens.radiusLarge))
    }
}

struct SWPrimaryButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(SWType.button)
            .frame(maxWidth: .infinity, minHeight: SWTokens.sizeControl)
            .foregroundStyle(SWTokens.onAction)
            .background(SWTokens.actionPrimary, in: Capsule())
            .opacity(!enabled ? 0.45 : configuration.isPressed ? 0.75 : 1)
    }
}

struct SWCardRow: ViewModifier {
    func body(content: Content) -> some View {
        content
            .buttonStyle(.borderless)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(SWTokens.spaceLg)
            .background(SWTokens.surface, in: RoundedRectangle(cornerRadius: SWTokens.radiusLarge))
            .overlay(RoundedRectangle(cornerRadius: SWTokens.radiusLarge).stroke(SWTokens.border, lineWidth: SWTokens.borderStandard).allowsHitTesting(false))
            .listRowInsets(EdgeInsets(top: SWTokens.spaceXs, leading: SWTokens.spaceLg, bottom: SWTokens.spaceXs, trailing: SWTokens.spaceLg))
            .listRowBackground(Color.clear)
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
    var error: String? = nil
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
            Text(title).font(SWType.label).foregroundStyle(SWTokens.textSecondary)
                .accessibilityHidden(true)
            content.accessibilityLabel(title).accessibilityHint(error ?? "")
            if let error = error {
                Text(error).font(SWType.supporting).foregroundStyle(SWTokens.error)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }.padding(.vertical, SWTokens.spaceXs)
    }
}

struct SWStatus: View {
    let text: String
    var body: some View {
        Text(text).font(SWType.label)
            .foregroundStyle(SWTokens.textPrimary)
            .padding(.horizontal, SWTokens.spaceSm)
            .padding(.vertical, SWTokens.spaceXs)
            .background(SWTokens.surfaceMuted, in: Capsule())
            .fixedSize(horizontal: false, vertical: true)
    }
}

extension View {
    func swScreen() -> some View { modifier(SWScreen()) }
    func swInputSurface() -> some View {
        self.padding(.horizontal, SWTokens.spaceLg)
            .padding(.vertical, SWTokens.spaceSm)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(SWTokens.surfaceMuted, in: RoundedRectangle(cornerRadius: SWTokens.radiusMedium))
    }
}

#if DEBUG
struct SWComponents_Previews: PreviewProvider {
    static var previews: some View {
        ForEach([ColorScheme.light, .dark], id: \.self) { scheme in
            VStack(alignment: .leading, spacing: SWTokens.spaceLg) {
                SWIdentity(name: "SWOLO")
                SWPersonIdentity(name: "SWOLO", username: "swolo", location: "")
                SWContentState(message: "No notifications")
                SWStatus(text: "Membership request pending")
                SWProfileHeader(name: "SWOLO", username: "swolo")
                SWField(title: "Post", error: "Write a post of up to 3000 characters") { TextField("Post", text: .constant("")) }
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

struct SWFeedPreview: PreviewProvider {
    static var previews: some View {
        ForEach([ColorScheme.light, .dark], id: \.self) { scheme in
            VStack(alignment: .leading, spacing: SWTokens.spaceLg) {
                SWPost(author: "Community member", timestamp: "1 Jun 2027, 18:30", content: "Preview post content", likes: 1, busy: false, onLike: {})
                SWEventSummary(title: "Community event", detail: "Preview description", start: "1 Jun 2027, 18:30", location: "", confirmedCount: 1, isCancelled: false)
                SWOutlinedAction(title: "Register", accessibilityName: "Register for preview event", enabled: true, action: {})
                SWEventSummary(title: "Preview cancelled event", detail: "", start: "1 Jun 2027, 18:30", location: "", confirmedCount: nil, isCancelled: true)
                SWDraftRow(content: "Preview local draft", state: "draft", error: "", position: 1, busy: false, onEdit: {}, onSubmit: {}, onRemove: {})
                SWDraftRow(content: "Preview pending draft", state: "sending", error: "", position: 2, busy: false, onEdit: {}, onSubmit: {}, onRemove: {})
                SWOwnershipOffer(clubName: "Preview club", isCandidate: true, busy: false, onReview: {}, onDecline: {}, onCancel: {})
                SWOwnershipOffer(clubName: "Preview club", isCandidate: false, busy: false, onReview: {}, onDecline: {}, onCancel: {})
                SWRegistrationRow(title: "Unavailable event", start: "", status: "confirmed", position: 1, busy: false, onCancel: {})
                SWPeopleCard(name: "Community member", username: "member", location: "", status: "", busy: false, onFollow: {}, onBlock: {})
                SWNotification(title: "Preview notification", message: "Preview message", timestamp: "1 Jun 2027, 18:30", isRead: false, busy: false, onMarkRead: {})
                SWNotification(title: "Preview notification", message: "Preview message", timestamp: "1 Jun 2027, 18:30", isRead: true, busy: false, onMarkRead: {})
            }
            .padding(SWTokens.spaceLg).background(SWTokens.surface)
            .preferredColorScheme(scheme)
            .previewLayout(.sizeThatFits)
        }
    }
}

struct SWLargeTextPreview: PreviewProvider {
    static var previews: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: SWTokens.spaceLg) {
                SWProfileHeader(name: "SWOLO community member", username: "swolo")
                SWPeopleCard(name: "SWOLO community member", username: "swolo", location: "", status: "pending", busy: false, onFollow: {}, onBlock: {})
                SWDraftRow(content: "Preview draft with longer text to exercise wrapping at an accessibility text size.", state: "draft", error: "", position: 1, busy: false, onEdit: {}, onSubmit: {}, onRemove: {})
                SWOwnershipOffer(clubName: "A preview club with a long name", isCandidate: true, busy: false, onReview: {}, onDecline: {}, onCancel: {})
                SWRegistrationRow(title: "Preview community event with a long title", start: "1 Jun 2027, 18:30", status: "waitlisted", position: 1, busy: false, onCancel: {})
                SWField(title: "Email (required)", error: "Enter an email address") { TextField("Email", text: .constant("")) }.swInputSurface()
                SWContentState(message: "Could not load. Try again.", retry: {})
                SWNotification(title: "Preview notification with a long title", message: "Preview message", timestamp: "1 Jun 2027, 18:30", isRead: false, busy: false, onMarkRead: {})
            }.padding(SWTokens.spaceLg)
        }
        .background(SWTokens.background)
        .environment(\.dynamicTypeSize, .accessibility3)
        .previewDisplayName("Large text")
    }
}
#endif
