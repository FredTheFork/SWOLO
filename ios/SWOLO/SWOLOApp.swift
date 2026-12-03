import SwiftUI

@main struct SWOLOApp: App {
    @StateObject private var api = API()
    var body: some Scene { WindowGroup { RootView().environmentObject(api).tint(SWTokens.interactive) } }
}

@MainActor final class API: ObservableObject {
    @Published var base = "http://localhost:8000"
    @Published var token = ""
    var accountID = ""
    var draftScope: String { base.trimmingCharacters(in: CharacterSet(charactersIn: "/")) + "|" + accountID }
    @Published var error = ""
    @Published var busy = false
    private var activeRequests = 0
    @Published var posts: [[String: Any]] = []
    @Published var clubs: [[String: Any]] = []
    @Published var events: [[String: Any]] = []
    @Published var hasLoadedCommunity = false
    func request(_ path: String, method: String = "GET", body: [String: Any]? = nil, idempotencyKey: String? = nil) async throws -> Any {
        guard let url = URL(string: base.trimmingCharacters(in: CharacterSet(charactersIn: "/")) + path), ["http", "https"].contains(url.scheme ?? "") else { throw ApiError.message("Invalid API address") }
        let sessionToken = token
        var req = URLRequest(url: url); req.httpMethod = method
        if !sessionToken.isEmpty { req.setValue("Bearer \(sessionToken)", forHTTPHeaderField: "Authorization") }
        if let key = idempotencyKey { req.setValue(key, forHTTPHeaderField: "Idempotency-Key") }
        if let body = body { req.httpBody = try JSONSerialization.data(withJSONObject: body); req.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        let result: (Data, URLResponse)
        do { result = try await URLSession.shared.data(for: req) }
        catch is URLError { throw ApiError.message("Could not reach the server. Check the API address and that the test server is running. Appetize needs a reachable HTTPS address, not localhost.") }
        let (data, response) = result
        guard sessionToken == token else { throw ApiError.message("Session changed. Please try again.") }
        guard let http = response as? HTTPURLResponse else { throw ApiError.message("Invalid response") }
        let json = (try? JSONSerialization.jsonObject(with: data)) ?? [:]
        guard (200..<300).contains(http.statusCode) else {
            let unavailable = [502, 503, 504].contains(http.statusCode)
            let message = unavailable ? "Server unavailable (HTTP \(http.statusCode)). Check the API address and that the test server is running. Appetize needs a reachable HTTPS address." : safeServerMessage(json, status: http.statusCode)
            throw ApiError.http(http.statusCode, message)
        }
        return json
    }
    func runAwait(_ action: @escaping () async throws -> Void) async {
        activeRequests += 1; busy = true; error = ""
        defer { activeRequests -= 1; busy = activeRequests > 0 }
        do { try await action() } catch { self.error = error.localizedDescription }
    }
    func run(_ action: @escaping () async throws -> Void) {
        Task { await runAwait(action) }
    }
    func refresh() async throws {
        let newPosts = try await request("/v1/posts") as? [[String: Any]] ?? []
        let newClubs = try await request("/v1/clubs") as? [[String: Any]] ?? []
        let newEvents = try await request("/v1/events") as? [[String: Any]] ?? []
        posts = newPosts; clubs = newClubs; events = newEvents; hasLoadedCommunity = true
    }
    func invalidateCommunity() { posts = []; clubs = []; events = []; hasLoadedCommunity = false }
    func forgetSession() { token = ""; accountID = ""; invalidateCommunity() }
    func signOut() throws {
        let scope = draftScope
        defer { forgetSession() }
        if !accountID.isEmpty { try DraftStore().clear(scope: scope) }
    }
}
enum ApiError: LocalizedError { case message(String), http(Int, String); var errorDescription: String? { switch self { case .message(let value): return value; case .http(_,let value): return value } } }
/// FastAPI validation errors include submitted input; only display the field and message.
func safeServerMessage(_ body: Any, status: Int) -> String {
    let fallback = "Request failed (\(status))"
    guard let detail = (body as? [String: Any])?["detail"] else { return fallback }
    if let message = detail as? String, !message.isEmpty { return message }
    guard let entries = detail as? [[String: Any]] else { return fallback }
    let messages = entries.prefix(3).compactMap { item -> String? in
        guard let message = item["msg"] as? String, !message.isEmpty else { return nil }
        let field = (item["loc"] as? [String])?.last ?? ""
        return field.isEmpty || field == "body" ? message : "\(field.replacingOccurrences(of: "_", with: " ")): \(message)"
    }
    return messages.isEmpty ? fallback : messages.joined(separator: "\n")
}
func text(_ item: [String: Any], _ key: String) -> String { item[key] as? String ?? "" }

struct RootView: View {
    @EnvironmentObject var api: API
    var body: some View {
        Group { if api.token.isEmpty { LoginView() } else { HomeView() } }
            .overlay(alignment: .bottom) { if api.busy { ProgressView().padding(SWTokens.spaceLg).background(.regularMaterial, in: RoundedRectangle(cornerRadius: SWTokens.radiusMedium)).accessibilityLabel("Loading") } }
            .alert("Notice", isPresented: Binding(get: { !api.error.isEmpty }, set: { if !$0 { api.error = "" } })) { Button("OK") { api.error = "" } } message: { Text(api.error) }
    }
}
struct LoginView: View {
    @EnvironmentObject var api: API
    @State private var email = ""
    @State private var password = ""
    @State private var username = ""
    @State private var name = ""
    @State private var register = false
    @State private var validateFields = false
    private var baseError: String? { api.base.isEmpty ? "Enter an API address" : nil }
    private var emailError: String? { email.isEmpty ? "Enter an email address" : nil }
    private var passwordError: String? {
        if password.isEmpty { return "Enter a password" }
        if password.unicodeScalars.count > 128 || (register && password.unicodeScalars.count < 10) {
            return register ? "Password must be 10 to 128 characters" : "Password must be 128 characters or fewer"
        }
        return nil
    }
    private var usernameError: String? { username.unicodeScalars.count < 3 || username.unicodeScalars.count > 30 ? "Username must be 3 to 30 characters" : nil }
    private var nameError: String? { name.unicodeScalars.count < 1 || name.unicodeScalars.count > 100 ? "Display name must be 1 to 100 characters" : nil }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: SWTokens.spaceLg) {
                    VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
                        Text("SWOLO").font(SWType.display)
                        Text("Connect with your fitness community").font(.title3).foregroundStyle(SWTokens.textSecondary)
                    }.padding(.vertical, SWTokens.spaceLg)
                    VStack(spacing: SWTokens.spaceMd) {
                        SWField(title: "API address (required)", error: validateFields ? baseError : nil) { TextField("API address", text: $api.base).textInputAutocapitalization(.never).keyboardType(.URL).autocorrectionDisabled() }.swInputSurface()
                        SWField(title: "Email (required)", error: validateFields ? emailError : nil) { TextField("Email", text: $email).textContentType(.emailAddress).textInputAutocapitalization(.never).keyboardType(.emailAddress).autocorrectionDisabled() }.swInputSurface()
                        SWField(title: "Password (required)", error: validateFields ? passwordError : nil) { SecureField("Password", text: $password).textContentType(register ? .newPassword : .password) }.swInputSurface()
                        if register {
                            SWField(title: "Username (required)", error: validateFields ? usernameError : nil) { TextField("Username", text: $username).textContentType(.username).textInputAutocapitalization(.never).autocorrectionDisabled() }.swInputSurface()
                            SWField(title: "Display name (required)", error: validateFields ? nameError : nil) { TextField("Display name", text: $name).textContentType(.name) }.swInputSurface()
                        }
                    }.disabled(api.busy)
                    Button(api.busy ? "Working…" : (register ? "Create account" : "Sign in")) {
                        validateFields = true
                        guard baseError == nil, emailError == nil, passwordError == nil,
                              (!register || (usernameError == nil && nameError == nil)) else { return }
                        api.run {
                            var body: [String: Any] = ["email":email,"password":password]
                            if register { body["username"] = username; body["display_name"] = name }
                            let result = try await api.request(register ? "/v1/auth/register" : "/v1/auth/login", method: "POST", body: body) as? [String: Any]
                            guard let token = result?["access_token"] as? String, let account = result?["user"] as? [String: Any], let id = account["id"] as? String, !id.isEmpty else { throw ApiError.message("Invalid sign-in response") }
                            api.accountID = id; api.token = token
                            try await api.refresh()
                        }
                    }.buttonStyle(SWPrimaryButtonStyle()).disabled(api.busy)
                    Button(register ? "Already have an account? Sign in" : "Create an account") { register.toggle(); validateFields = false }
                        .disabled(api.busy).frame(minHeight: SWTokens.sizeControl)
                    Text("Development preview. Use only a trusted backend; production requires HTTPS.")
                        .font(SWType.metadata).foregroundStyle(SWTokens.textSecondary)
                }
                .frame(maxWidth: SWTokens.sizeContentMax)
                .padding(SWTokens.spaceXl)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(SWTokens.background)
            .navigationTitle("")
        }
    }
}
struct HomeView: View {
    @EnvironmentObject var api: API
    @State private var sheet: String? = nil
    @State private var cancellationEvent: [String:Any]?
    var body: some View {
        TabView {
            NavigationStack { List {
                NavigationLink("Local post drafts") { DraftsView() }
                if !api.hasLoadedCommunity {
                    SWContentState(message: api.busy ? "Loading…" : "Could not load. Try again.", loading: api.busy, retry: { api.run { try await api.refresh() } }).swCardRow()
                } else if api.posts.isEmpty { SWContentState(message: "No posts yet. Start the conversation.").swCardRow() }
                ForEach(api.posts.indices, id: \.self) { i in
                    let post = api.posts[i]
                    SWPost(author: (post["author"] as? [String: Any]).map { text($0,"display_name") } ?? "Member",
                           timestamp: swDisplayDate(text(post,"created_at")), content: text(post,"content"), likes: post["likes"] as? Int ?? 0, busy: api.busy) {
                        api.run { _ = try await api.request("/v1/posts/\(text(post,"id"))/like", method:"POST"); try await api.refresh() }
                    }.swCardRow()
                }
            }.swScreen().listStyle(.insetGrouped).navigationTitle("Community").toolbar { ToolbarItem(placement:.primaryAction) { Button("New post") { sheet = "post" } }; ToolbarItem(placement:.secondaryAction) { SignOutButton() } }.refreshable { await api.runAwait { try await api.refresh() } } }
                .tabItem { Label("Feed", systemImage:"house") }
            NavigationStack { List {
                if !api.hasLoadedCommunity {
                    SWContentState(message: api.busy ? "Loading…" : "Could not load. Try again.", loading: api.busy, retry: { api.run { try await api.refresh() } }).swCardRow()
                } else if api.clubs.isEmpty { SWContentState(message: "No clubs yet.").swCardRow() }
                ForEach(api.clubs.indices, id:\.self) { i in let club = api.clubs[i]; VStack(alignment:.leading, spacing:SWTokens.spaceSm) {
                    SWListingSummary(title: text(club,"name"), detail: text(club,"description"), metadata: [text(club,"location_general")])
                    if let membership = club["membership"] as? String {
                        SWStatus(text: "Member · \(membership)")
                        if membership == "owner" || membership == "admin" { NavigationLink("Membership requests") { ClubRequestsView(clubID:text(club,"id")) } }
                        if membership == "owner" { NavigationLink("Offer club ownership") { ClubTransferMembersView(clubID:text(club,"id")) } }
                    } else if text(club,"membership_status") == "pending" { SWStatus(text: "Membership request pending") }
                    else { SWOutlinedAction(title: "Join / request", accessibilityName: "Join or request to join \(text(club,"name"))", enabled: !api.busy) { api.run { let result = try await api.request("/v1/clubs/\(text(club,"id"))/join", method:"POST") as? [String:Any]; if text(result ?? [:],"status") == "pending" { api.error = "Request submitted; an administrator must approve it." }; try await api.refresh() } } }
                }.swCardRow() }
            }.swScreen().listStyle(.insetGrouped).navigationTitle("Clubs").toolbar { Button("New club") { sheet = "club" } }.refreshable { await api.runAwait { try await api.refresh() } } }.tabItem { Label("Clubs",systemImage:"person.3") }
            NavigationStack { List {
                if !api.hasLoadedCommunity {
                    SWContentState(message: api.busy ? "Loading…" : "Could not load. Try again.", loading: api.busy, retry: { api.run { try await api.refresh() } }).swCardRow()
                } else if api.events.isEmpty { SWContentState(message: "No events yet.").swCardRow() }
                ForEach(api.events.indices,id:\.self) { i in let event = api.events[i]; VStack(alignment:.leading,spacing:SWTokens.spaceSm) {
                    SWEventSummary(title: text(event,"title"), detail: text(event,"description"), start: swDisplayDate(text(event,"starts_at")), location: text(event,"location_general"), confirmedCount: event["confirmed_count"] as? Int, isCancelled: (event["is_cancelled"] as? Bool) == true)
                    if let status = event["registration"] as? String, status != "cancelled" {
                        SWStatus(text: status.capitalized)
                        Button("Cancel registration") { cancellationEvent = event }.disabled(api.busy).accessibilityLabel("Cancel registration for \(text(event,"title"))")
                    }
                    else { SWOutlinedAction(title: "Register", accessibilityName: "Register for \(text(event,"title"))", enabled: !api.busy && (event["is_cancelled"] as? Bool) != true) { api.run { _ = try await api.request("/v1/events/\(text(event,"id"))/register",method:"POST"); try await api.refresh() } } }
                }.swCardRow() }
            }.swScreen().listStyle(.insetGrouped).navigationTitle("Events").toolbar { Button("New event") { sheet = "event" } }.refreshable { await api.runAwait { try await api.refresh() } } }.tabItem { Label("Events",systemImage:"calendar") }
            NavigationStack { PeopleView() }.tabItem { Label("People", systemImage:"person.2") }
            NavigationStack { AccountView() }.tabItem { Label("Account", systemImage:"person.crop.circle") }
        }.task { api.run { try await api.refresh() } }
        .sheet(isPresented: Binding(get: { sheet != nil }, set: { if !$0 { sheet = nil } })) { CreateView(kind: sheet ?? "post", dismiss: { sheet = nil }) }
        .confirmationDialog("Cancel registration for \(text(cancellationEvent ?? [:],"title"))? A confirmed place may be offered to someone on the waitlist.",isPresented:Binding(get:{ cancellationEvent != nil },set:{ if !$0 { cancellationEvent = nil } }),titleVisibility:.visible) {
            Button("Cancel registration",role:.destructive) { if let event = cancellationEvent { api.run {
                _ = try await api.request("/v1/events/\(text(event,"id"))/registration",method:"DELETE")
                cancellationEvent = nil; api.invalidateCommunity(); try await api.refresh()
            } } }
        }
    }
}
struct CreateView: View {
    @EnvironmentObject var api: API
    let kind: String
    let dismiss: () -> Void
    @State private var title = ""
    @State private var description = ""
    @State private var username = ""
    @State private var location = ""
    @State private var capacity = ""
    @State private var date = Date().addingTimeInterval(86400)
    @State private var postError: String?
    @State private var validateFields = false
    private var titleError: String? { title.unicodeScalars.count < 1 || title.unicodeScalars.count > 200 ? "Enter a name of 1 to 200 characters" : nil }
    private var usernameError: String? {
        let valid = username.range(of: "^[a-z0-9_]{3,50}$", options: .regularExpression) != nil
        return valid ? nil : "Use 3 to 50 lowercase letters, numbers or underscores"
    }
    private var descriptionError: String? { description.unicodeScalars.count > 3000 ? "Description must be 3000 characters or fewer" : nil }
    private var locationError: String? {
        let limit = kind == "club" ? 100 : 200
        return location.unicodeScalars.count > limit ? "Location must be \(limit) characters or fewer" : nil
    }
    private var capacityError: String? {
        if capacity.isEmpty { return nil }
        guard let n = Int(capacity), (1...10000).contains(n) else { return "Capacity must be between 1 and 10000" }
        return nil
    }
    var body: some View { NavigationStack { Form {
        if kind == "post" {
            Text("This is a local draft. Nothing is published until you submit it from Local post drafts.").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
            SWField(title: "Your post (required)", error: postError) {
                TextField("Share a community moment", text:$description, axis:.vertical)
                    .onChange(of: description) { _ in postError = nil }
            }.swInputSurface()
        }
        else {
            SWField(title: kind == "club" ? "Club name (required)" : "Event title (required)", error: validateFields ? titleError : nil) { TextField(kind == "club" ? "Club name" : "Event title",text:$title) }.swInputSurface()
            if kind == "club" { SWField(title: "Club username (required; lowercase, underscores)", error: validateFields ? usernameError : nil) { TextField("Club username",text:$username).textInputAutocapitalization(.never).autocorrectionDisabled() }.swInputSurface() }
            SWField(title: "Description", error: validateFields ? descriptionError : nil) { TextField("Description",text:$description,axis:.vertical) }.swInputSurface(); SWField(title: "Town or general area", error: validateFields ? locationError : nil) { TextField("Town or general area",text:$location) }.swInputSurface()
            if kind == "event" { DatePicker("Start (required)",selection:$date).swInputSurface(); SWField(title: "Capacity (optional)", error: validateFields ? capacityError : nil) { TextField("Capacity (optional)",text:$capacity).keyboardType(.numberPad) }.swInputSurface() }
        }
    }.disabled(api.busy).swScreen().navigationTitle("New \(kind)").toolbar {
        ToolbarItem(placement:.cancellationAction) { Button("Cancel", action:dismiss).disabled(api.busy) }
        ToolbarItem(placement:.confirmationAction) { Button(api.busy ? "Working…" : (kind == "post" ? "Save draft" : "Publish")) {
            if kind == "post" && (description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || description.count > 3000 || description.contains("\0")) {
                postError = "Write a post of up to 3000 characters"; return
            }
            if kind != "post" {
                validateFields = true
                guard titleError == nil, descriptionError == nil, locationError == nil,
                      (kind != "club" || usernameError == nil), (kind != "event" || capacityError == nil) else { return }
            }
            api.run {
            var body:[String:Any]
            if kind == "post" {
                guard !description.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty, description.count <= 3000, !description.contains("\0") else { throw ApiError.message("Write a post of up to 3000 characters") }
                try DraftStore().create(scope:api.draftScope,content:description); dismiss(); return
            }
            else if kind == "club" { body = ["name":title,"username":username,"description":description,"location_general":location] }
            else { body = ["title":title,"description":description,"location_general":location,"starts_at":ISO8601DateFormatter().string(from:date)]; if !capacity.isEmpty { guard let n = Int(capacity), n > 0 else { throw ApiError.message("Capacity must be a positive number") }; body["max_attendance"] = n } }
            _ = try await api.request("/v1/\(kind == "post" ? "posts" : kind == "club" ? "clubs" : "events")",method:"POST",body:body); dismiss(); try await api.refresh()
        } }.disabled(api.busy) }
    }.interactiveDismissDisabled(api.busy) } }
}

struct AccountView: View {
    @EnvironmentObject var api: API
    @State private var name = ""
    @State private var username = ""
    @State private var bio = ""
    @State private var location = ""
    @State private var isPrivate = false
    @State private var showLocation = false
    @State private var restrictDiscovery = false
    @State private var loaded = false
    @State private var profileSaved = false
    @State private var validateProfile = false
    private var nameError: String? { name.isEmpty || name.unicodeScalars.count > 100 ? "Display name must be 1 to 100 characters" : nil }
    private var bioError: String? { bio.unicodeScalars.count > 1000 ? "Biography must be 1000 characters or fewer" : nil }
    private var locationError: String? { location.unicodeScalars.count > 100 ? "General location must be 100 characters or fewer" : nil }
    @State private var deleting = false
    @State private var password = ""
    @State private var confirmation = ""
    @State private var summary: [String: Any] = [:]
    func loadProfile() async throws {
        let result = try await api.request("/v1/me") as? [String: Any] ?? [:]
        name = text(result,"display_name"); username = text(result,"username"); bio = text(result,"bio"); location = text(result,"location_general"); isPrivate = result["is_private"] as? Bool ?? false; showLocation = result["show_location"] as? Bool ?? false; restrictDiscovery = result["restrict_discovery"] as? Bool ?? false; loaded = true
    }
    var body: some View {
        Form {
            if loaded {
                Section {
                    SWProfileHeader(name: name, username: username)
                        .listRowBackground(Color.clear)
                }
                Section("Profile") {
                    SWField(title: "Display name (required)", error: validateProfile ? nameError : nil) { TextField("Display name", text: $name).textContentType(.name) }.swInputSurface()
                    SWField(title: "Biography", error: validateProfile ? bioError : nil) { TextField("Biography", text: $bio, axis: .vertical) }.swInputSurface()
                    SWField(title: "General location", error: validateProfile ? locationError : nil) { TextField("General location", text: $location) }.swInputSurface()
                }.disabled(api.busy)
                Section("Privacy") {
                    Toggle("Private account", isOn: $isPrivate)
                    Toggle("Show general location on profile", isOn: $showLocation)
                    Toggle("Hide from people discovery", isOn: $restrictDiscovery)
                }.disabled(api.busy)
                Section {
                    Button(api.busy ? "Working…" : "Save profile") {
                        profileSaved = false; validateProfile = true
                        guard nameError == nil, bioError == nil, locationError == nil else { return }
                        api.run {
                            _ = try await api.request("/v1/me", method: "PUT", body: ["display_name":name,"bio":bio,"location_general":location,"is_private":isPrivate,"show_location":showLocation,"restrict_discovery":restrictDiscovery])
                            profileSaved = true
                        }
                    }.buttonStyle(SWPrimaryButtonStyle()).disabled(api.busy)
                    if profileSaved { Text("Profile saved").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary) }
                }.disabled(api.busy)
                Section("Account") {
                    NavigationLink("Notifications") { NotificationsView() }
                    NavigationLink("Club ownership offers") { ClubOwnershipOffersView() }
                    NavigationLink("My registrations") { MyRegistrationsView() }
                    SignOutButton()
                    Button("Delete account", role: .destructive) { api.run {
                        summary = try await api.request("/v1/me/deletion-summary") as? [String: Any] ?? [:]
                        deleting = true
                    } }.disabled(api.busy)
                }
            } else if api.busy { ProgressView("Loading profile…") }
            else { Button("Retry loading profile") { api.run { try await loadProfile() } } }
        }.swScreen().navigationTitle("Account").task {
            api.run { try await loadProfile() }
        }
        .onChange(of: name) { _ in profileSaved = false }
        .onChange(of: bio) { _ in profileSaved = false }
        .onChange(of: location) { _ in profileSaved = false }
        .onChange(of: isPrivate) { _ in profileSaved = false }
        .onChange(of: showLocation) { _ in profileSaved = false }
        .onChange(of: restrictDiscovery) { _ in profileSaved = false }
        .sheet(isPresented: $deleting, onDismiss: { password = ""; confirmation = "" }) {
            NavigationStack { Form {
                Section("Permanent deletion") {
                    Text(text(summary,"warning"))
                    Text("Owned clubs: \(summary["owned_clubs"] as? Int ?? 0). Organised events: \(summary["organised_events"] as? Int ?? 0). Posts: \(summary["posts"] as? Int ?? 0).")
                    SWField(title: "Password (required)") { SecureField("Password", text: $password).textContentType(.password) }.swInputSurface()
                    SWField(title: "Type DELETE to confirm (required)") { TextField("Type DELETE to confirm", text: $confirmation).textInputAutocapitalization(.characters).autocorrectionDisabled() }.swInputSurface()
                    Button(api.busy ? "Working…" : "Permanently delete account", role: .destructive) {
                        api.run {
                            _ = try await api.request("/v1/me/delete", method: "POST", body: ["password":password,"confirmation":confirmation])
                            password = ""; deleting = false; try api.signOut()
                        }
                    }.disabled(confirmation != "DELETE" || password.isEmpty || api.busy)
                }.disabled(api.busy)
            }.swScreen().navigationTitle("Delete account").toolbar { ToolbarItem(placement:.cancellationAction) { Button("Cancel") { password = ""; confirmation = ""; deleting = false }.disabled(api.busy) } }.interactiveDismissDisabled(api.busy) }
        }
    }
}

struct PeopleView: View {
    @EnvironmentObject var api: API
    @State private var people: [[String: Any]] = []
    @State private var requests: [[String: Any]] = []
    @State private var blocks: [[String: Any]] = []
    @State private var loaded = false
    @State private var pendingBlock: [String: Any]?
    func reload() async throws {
        let newPeople = try await api.request("/v1/people") as? [[String: Any]] ?? []
        let newRequests = try await api.request("/v1/follow-requests") as? [[String: Any]] ?? []
        let newBlocks = try await api.request("/v1/blocks") as? [[String: Any]] ?? []
        people = newPeople; requests = newRequests; blocks = newBlocks; loaded = true
    }
    var body: some View {
        List {
            if !loaded {
                if api.busy { ProgressView("Loading people…") }
                else { Button("Retry loading people") { api.run { try await reload() } } }
            }
            Section("Follow requests") {
                if requests.isEmpty && loaded { SWContentState(message: "No follow requests") }
                ForEach(requests.indices, id: \.self) { i in
                    let person = requests[i]
                    VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                        SWIdentity(name: text(person,"display_name"))
                        Button("Approve") { api.run {
                            _ = try await api.request("/v1/people/\(text(person,"id"))/approve-follower", method:"POST"); try await reload()
                        } }.disabled(api.busy).accessibilityLabel("Approve follow request from \(text(person,"display_name"))")
                    }.swCardRow()
                }
            }
            Section("Discover people") {
                if people.isEmpty && loaded { SWContentState(message: "No people found") }
                ForEach(people.indices, id: \.self) { i in
                    let person = people[i]
                    let status = text(person,"following_status")
                    SWPeopleCard(name: text(person,"display_name"), username: text(person,"username"), location: text(person,"location_general"), status: status, busy: api.busy, onFollow: {
                        api.run { _ = try await api.request("/v1/people/\(text(person,"id"))/follow", method:status.isEmpty ? "POST" : "DELETE"); try await reload() }
                    }, onBlock: { pendingBlock = person }).swCardRow()
                }
            }
            Section("Blocked accounts") {
                if blocks.isEmpty && loaded { SWContentState(message: "No blocked accounts") }
                ForEach(blocks.indices, id: \.self) { i in let person = blocks[i]
                    VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                        SWIdentity(name: text(person,"display_name"))
                        Button("Unblock") { api.run {
                            _ = try await api.request("/v1/people/\(text(person,"id"))/block", method:"DELETE"); try await reload()
                        } }.disabled(api.busy).accessibilityLabel("Unblock \(text(person,"display_name"))")
                    }.swCardRow()
                }
            }
        }.buttonStyle(.borderless).swScreen().navigationTitle("People").task { api.run { try await reload() } }
        .refreshable { await api.runAwait { try await reload() } }
        .confirmationDialog("Block this account? Both follow relationships will be removed.", isPresented: Binding(get:{ pendingBlock != nil },set:{ if !$0 { pendingBlock = nil } }), titleVisibility:.visible) {
            Button("Block", role:.destructive) { if let person = pendingBlock { api.run {
                _ = try await api.request("/v1/people/\(text(person,"id"))/block",method:"POST")
                pendingBlock = nil; people = []; requests = []; blocks = []; loaded = false; api.invalidateCommunity()
                try await reload(); try await api.refresh()
            } } }
        }
    }
}

struct NotificationsView: View {
    @EnvironmentObject var api: API
    @State private var notifications: [[String: Any]] = []
    @State private var loaded = false
    func reload() async throws {
        notifications = try await api.request("/v1/notifications") as? [[String: Any]] ?? []; loaded = true
    }
    var body: some View {
        List {
            if !loaded {
                if api.busy { ProgressView("Loading notifications…") }
                else { Button("Retry loading notifications") { api.run { try await reload() } } }
            }
            if loaded && notifications.isEmpty { SWContentState(message: "No notifications") }
            ForEach(notifications.indices, id: \.self) { i in let item = notifications[i]
                SWNotification(title: text(item,"title"), message: text(item,"body"), timestamp: swDisplayDate(text(item,"created_at")),
                               isRead: item["is_read"] as? Bool ?? false, busy: api.busy) {
                    api.run { _ = try await api.request("/v1/notifications/\(text(item,"id"))/read",method:"POST"); try await reload() }
                }.swCardRow()
            }
        }.swScreen().navigationTitle("Notifications").task { api.run { try await reload() } }.refreshable { await api.runAwait { try await reload() } }
    }
}

struct ClubRequestsView: View {
    @EnvironmentObject var api: API
    let clubID: String
    @State private var requests: [[String: Any]] = []
    @State private var loaded = false
    func reload() async throws { requests = try await api.request("/v1/clubs/\(clubID)/requests") as? [[String: Any]] ?? []; loaded = true }
    var body: some View {
        List {
            if !loaded {
                if api.busy { ProgressView("Loading requests…") }
                else { Button("Retry loading requests") { api.run { try await reload() } } }
            }
            if loaded && requests.isEmpty { SWContentState(message: "No membership requests") }
            ForEach(requests.indices, id: \.self) { i in let person = requests[i]
                VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                    SWIdentity(name: text(person,"display_name"))
                    Button("Approve") { api.run {
                        _ = try await api.request("/v1/clubs/\(clubID)/members/\(text(person,"id"))/approve",method:"POST"); try await reload(); try await api.refresh()
                    } }.disabled(api.busy).accessibilityLabel("Approve membership request from \(text(person,"display_name"))")
                }.swCardRow()
            }
        }.swScreen().navigationTitle("Membership requests").task { api.run { try await reload() } }.refreshable { await api.runAwait { try await reload() } }
    }
}

struct SignOutButton: View {
    @EnvironmentObject var api: API
    @State private var confirm = false
    var body: some View {
        Button("Sign out") { confirm = true }.disabled(api.busy)
            .confirmationDialog("Sign out or sign in again? Keeping drafts leaves them on this device for this account and server. An attempted post may already have been published.", isPresented:$confirm,titleVisibility:.visible) {
                Button("Sign in again, keep local drafts") { api.forgetSession() }
                Button("Sign out and remove local drafts", role:.destructive) { api.run { try api.signOut() } }
            }
    }
}

struct DraftsView: View {
    @EnvironmentObject var api: API
    @State private var drafts: [PostDraft] = []
    @State private var loaded = false
    @State private var editing: PostDraft?
    @State private var removing: PostDraft?
    func reload() throws { drafts = try DraftStore().list(scope:api.draftScope); loaded = true }
    func send(_ draft: PostDraft) async throws {
        let scope = api.draftScope
        try DraftStore().sending(scope:scope,id:draft.id)
        try reload()
        do {
            let result = try await api.request("/v1/posts",method:"POST",body:["content":draft.content],idempotencyKey:draft.id) as? [String:Any]
            guard let id = result?["id"] as? String, !id.isEmpty else { throw ApiError.message("Server acknowledgement was invalid; retry the same draft") }
            try DraftStore().confirmed(scope:scope,id:draft.id,serverID:id)
        } catch {
            let conflict: Bool
            if let apiError = error as? ApiError, case .http(let status, _) = apiError { conflict = [409, 410, 422].contains(status) } else { conflict = false }
            try DraftStore().failed(scope:scope,id:draft.id,error:error.localizedDescription,conflict:conflict)
            try reload(); throw error
        }
        try reload()
        // A feed refresh failure must not change an already confirmed draft.
        try await api.refresh()
    }
    var body: some View {
        List {
            Section { Text("Drafts are stored on this device. Submit or retry while signed in; nothing is confirmed until the server responds. Posts submitted here are public.").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary) }
            if !loaded {
                if api.busy { ProgressView("Loading drafts…") }
                else { Button("Retry loading drafts") { api.run { try reload() } } }
            }
            if loaded && drafts.isEmpty { SWContentState(message: "No local drafts") }
            ForEach(Array(drafts.enumerated()), id: \.element.id) { index, draft in
                SWDraftRow(content: draft.content, state: draft.state, error: draft.error, position: index + 1, busy: api.busy,
                           onEdit: { editing = draft }, onSubmit: { api.run { try await send(draft) } },
                           onRemove: { removing = draft }).swCardRow()
            }
        }.buttonStyle(.borderless).swScreen().navigationTitle("Local post drafts")
        .task { api.run { try reload() } }
        .sheet(item:$editing) { draft in DraftEditView(draft:draft,onSaved:{ try reload() }) }
        .confirmationDialog("Remove the local copy? An attempted post may already have been published and will not be deleted from the server.",isPresented:Binding(get:{ removing != nil },set:{ if !$0 { removing = nil } }),titleVisibility:.visible) {
            Button("Remove local copy",role:.destructive) { if let draft = removing { api.run { try DraftStore().remove(scope:api.draftScope,id:draft.id); removing=nil; try reload() } } }
        }
    }
}
struct DraftEditView: View {
    @EnvironmentObject var api: API
    @Environment(\.dismiss) private var dismiss
    let draft: PostDraft
    let onSaved: () throws -> Void
    @State private var content: String
    @State private var postError: String?
    init(draft: PostDraft, onSaved: @escaping () throws -> Void) { self.draft=draft; self.onSaved=onSaved; _content=State(initialValue:draft.content) }
    var body: some View {
        NavigationStack { Form { SWField(title: "Post (required)", error: postError) { TextField("Post",text:$content,axis:.vertical).onChange(of: content) { _ in postError = nil } }.swInputSurface() }.disabled(api.busy).swScreen()
            .navigationTitle("Edit local draft").toolbar {
                ToolbarItem(placement:.cancellationAction) { Button("Cancel") { dismiss() }.disabled(api.busy) }
                ToolbarItem(placement:.confirmationAction) { Button(api.busy ? "Working…" : "Save") {
                    if content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || content.count > 3000 || content.contains("\0") {
                        postError = "Write a post of up to 3000 characters"; return
                    }
                    api.run {
                    guard !content.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty, content.count <= 3000, !content.contains("\0") else { throw ApiError.message("Write a post of up to 3000 characters") }
                    try DraftStore().edit(scope:api.draftScope,id:draft.id,content:content); try onSaved(); dismiss()
                } }.disabled(api.busy) }
            }
        }.interactiveDismissDisabled(api.busy)
    }
}


// Ownership is only changed after the invited member accepts on the server.
struct ClubTransferMembersView: View {
    @EnvironmentObject var api: API
    let clubID: String
    @State private var members: [[String:Any]] = []
    @State private var offset = 0
    @State private var selected: [String:Any]?
    @State private var loaded = false
    func loadPage(_ targetOffset: Int) async throws {
        let result = try await api.request("/v1/clubs/\(clubID)/members?offset=\(targetOffset)") as? [[String:Any]] ?? []
        members = result; offset = targetOffset; loaded = true
    }
    func reload() async throws { try await loadPage(offset) }
    var body: some View {
        List {
            Text("Choose an active member. They must accept before ownership changes. Events keep their existing organisers; deleting an organiser can still remove their events.").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
            VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                if offset > 0 { Button("Previous members") { api.run { try await loadPage(offset - 100) } }.disabled(api.busy) }
                Button("Next members") { api.run { try await loadPage(offset + 100) } }.disabled(api.busy || !loaded || offset >= 100000)
            }
            if !loaded {
                SWContentState(message: api.busy ? "Loading members…" : "Could not load members. Try again.", loading: api.busy, retry: { api.run { try await reload() } })
            } else if !members.contains(where: { text($0,"id") != api.accountID }) { SWContentState(message: "No other members on this page") }
            ForEach(members.indices, id:\.self) { index in
                let person = members[index]
                if text(person,"id") != api.accountID {
                    VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
                        SWIdentity(name: text(person,"display_name"), subtitle: text(person,"username").isEmpty ? "" : "@\(text(person,"username"))")
                        Button("Offer ownership") { selected = person }.disabled(api.busy)
                            .accessibilityLabel("Offer ownership to \(text(person,"display_name"))")
                    }.swCardRow()
                }
            }
        }.swScreen().navigationTitle("Offer ownership")
        .task { api.run { try await reload() } }
        .refreshable { await api.runAwait { try await reload() } }
        .confirmationDialog("Offer ownership to \(text(selected ?? [:],"display_name"))? You remain owner until they accept.", isPresented:Binding(get:{ selected != nil },set:{ if !$0 { selected = nil } }), titleVisibility:.visible) {
            Button("Send offer") { if let person = selected { api.run {
                _ = try await api.request("/v1/clubs/\(clubID)/ownership-offers",method:"POST",body:["candidate_id":text(person,"id")]); selected = nil
            } } }
        }
    }
}
struct ClubOwnershipOffersView: View {
    @EnvironmentObject var api: API
    @State private var offers: [[String:Any]] = []
    @State private var loaded = false
    @State private var accepting: [String:Any]?
    func reload() async throws { offers = try await api.request("/v1/me/ownership-offers") as? [[String:Any]] ?? []; loaded = true }
    func act(_ offer: [String:Any], _ action: String) async throws {
        _ = try await api.request("/v1/ownership-offers/\(text(offer,"id"))/\(action)",method:"POST")
        // The server has resolved this offer; do not leave stale decisions visible if a reload fails.
        accepting = nil; offers = []; loaded = false
        if action == "accept" { api.invalidateCommunity() }
        try await reload(); try await api.refresh()
    }
    var body: some View {
        List {
            Text("Offers need an online decision. Ownership does not transfer event organisers or prevent all deletion of content.").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
            if !loaded {
                if api.busy { ProgressView("Loading offers…") }
                else { Button("Retry loading offers") { api.run { try await reload() } } }
            } else if offers.isEmpty { SWContentState(message: "No pending offers") }
            ForEach(offers.indices,id:\.self) { index in
                let offer = offers[index]
                SWOwnershipOffer(clubName: text(offer,"club_name"), isCandidate: text(offer,"candidate_id") == api.accountID, busy: api.busy,
                                 onReview: { accepting = offer }, onDecline: { api.run { try await act(offer,"decline") } },
                                 onCancel: { api.run { try await act(offer,"cancel") } }).swCardRow()
            }
        }.buttonStyle(.borderless).swScreen().navigationTitle("Ownership offers")
        .task { api.run { try await reload() } }.refreshable { await api.runAwait { try await reload() } }
        .confirmationDialog("Accept ownership of \(text(accepting ?? [:],"club_name"))? You will be responsible for managing this club.", isPresented:Binding(get:{ accepting != nil },set:{ if !$0 { accepting = nil } }),titleVisibility:.visible) {
            Button("Accept ownership") { if let offer = accepting { api.run { try await act(offer,"accept") } } }
        }
    }
}


struct MyRegistrationsView: View {
    @EnvironmentObject var api: API
    @State private var registrations: [[String:Any]] = []
    @State private var offset = 0
    @State private var loaded = false
    @State private var cancelling: [String:Any]?
    func loadPage(_ targetOffset: Int) async throws {
        let result = try await api.request("/v1/me/registrations?offset=\(targetOffset)") as? [[String:Any]] ?? []
        registrations = result; offset = targetOffset; loaded = true
    }
    func reload() async throws { try await loadPage(offset) }
    var body: some View {
        List {
            Text("Online server status. Some event details may be unavailable. If a request loses its connection, refresh before trying again.").font(SWType.supporting).foregroundStyle(SWTokens.textSecondary)
            VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                if offset > 0 { Button("Previous") { api.run { try await loadPage(offset - 100) } }.disabled(api.busy || !loaded) }
                Button("Next") { api.run { try await loadPage(offset + 100) } }.disabled(api.busy || !loaded || offset >= 100000)
            }
            if !loaded {
                if api.busy { ProgressView("Loading registrations…") }
                else { Button("Retry loading registrations") { api.run { try await reload() } } }
            } else if registrations.isEmpty { SWContentState(message: "No registrations on this page") }
            ForEach(registrations.indices, id:\.self) { index in
                let item = registrations[index]
                SWRegistrationRow(title: text(item,"title"), start: swDisplayDate(text(item,"starts_at")), status: text(item,"status"),
                                  position: index + 1, busy: api.busy, onCancel: { cancelling = item }).swCardRow()
            }
        }.swScreen().navigationTitle("My registrations")
        .task { api.run { try await reload() } }
        .refreshable { await api.runAwait { try await reload() } }
        .confirmationDialog("Cancel registration for \(text(cancelling ?? [:],"title"))? A confirmed place may be offered to someone on the waitlist.",isPresented:Binding(get:{ cancelling != nil },set:{ if !$0 { cancelling = nil } }),titleVisibility:.visible) {
            Button("Cancel registration",role:.destructive) { if let item = cancelling { api.run {
                _ = try await api.request("/v1/events/\(text(item,"event_id"))/registration",method:"DELETE")
                cancelling = nil; registrations = []; loaded = false; api.invalidateCommunity()
                try await reload(); try await api.refresh()
            } } }
        }
    }
}
