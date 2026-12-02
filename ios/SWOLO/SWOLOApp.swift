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
            let message = unavailable ? "Server unavailable (HTTP \(http.statusCode)). Check the API address and that the test server is running. Appetize needs a reachable HTTPS address." : ((json as? [String: Any])?["detail"] as? String ?? "Request failed (\(http.statusCode))")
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
        posts = try await request("/v1/posts") as? [[String: Any]] ?? []
        clubs = try await request("/v1/clubs") as? [[String: Any]] ?? []
        events = try await request("/v1/events") as? [[String: Any]] ?? []
        hasLoadedCommunity = true
    }
    func forgetSession() { token = ""; accountID = ""; posts = []; clubs = []; events = []; hasLoadedCommunity = false }
    func signOut() throws {
        let scope = draftScope
        defer { forgetSession() }
        if !accountID.isEmpty { try DraftStore().clear(scope: scope) }
    }
}
enum ApiError: LocalizedError { case message(String), http(Int, String); var errorDescription: String? { switch self { case .message(let value): return value; case .http(_,let value): return value } } }
func text(_ item: [String: Any], _ key: String) -> String { item[key] as? String ?? "" }

struct RootView: View {
    @EnvironmentObject var api: API
    var body: some View {
        Group { if api.token.isEmpty { LoginView() } else { HomeView() } }
            .overlay(alignment: .bottom) { if api.busy { ProgressView().padding(SWTokens.spaceLg).background(.regularMaterial, in: RoundedRectangle(cornerRadius: SWTokens.radiusMedium)).accessibilityLabel("Loading") } }
            .alert("Request failed", isPresented: Binding(get: { !api.error.isEmpty }, set: { if !$0 { api.error = "" } })) { Button("OK") { api.error = "" } } message: { Text(api.error) }
    }
}
struct LoginView: View {
    @EnvironmentObject var api: API
    @State private var email = ""
    @State private var password = ""
    @State private var username = ""
    @State private var name = ""
    @State private var register = false
    var body: some View {
        NavigationStack { Form {
            Section {
                VStack(alignment: .leading, spacing: SWTokens.spaceSm) {
                    Text("SWOLO").font(.largeTitle.bold())
                    Text("Connect with your fitness community").font(.title3).foregroundStyle(SWTokens.textSecondary)
                }.padding(.vertical, SWTokens.spaceMd).listRowBackground(Color.clear)
            }
            Section("Your account") {
                SWField(title: "API address") { TextField("API address", text: $api.base).textInputAutocapitalization(.never).keyboardType(.URL).autocorrectionDisabled() }
                SWField(title: "Email") { TextField("Email", text: $email).textContentType(.emailAddress).textInputAutocapitalization(.never).keyboardType(.emailAddress).autocorrectionDisabled() }
                SWField(title: "Password") { SecureField("Password", text: $password).textContentType(.password) }
                if register {
                    SWField(title: "Username") { TextField("Username", text: $username).textContentType(.username).textInputAutocapitalization(.never).autocorrectionDisabled() }
                    SWField(title: "Display name") { TextField("Display name", text: $name).textContentType(.name) }
                }
                Button(register ? "Create account" : "Sign in") {
                    api.run {
                        var body: [String: Any] = ["email":email,"password":password]
                        if register { body["username"] = username; body["display_name"] = name }
                        let result = try await api.request(register ? "/v1/auth/register" : "/v1/auth/login", method: "POST", body: body) as? [String: Any]
                        guard let token = result?["access_token"] as? String, let account = result?["user"] as? [String: Any], let id = account["id"] as? String, !id.isEmpty else { throw ApiError.message("Invalid sign-in response") }
                        api.accountID = id; api.token = token
                        try await api.refresh()
                    }
                }.buttonStyle(SWPrimaryButtonStyle()).disabled(api.busy)
                Button(register ? "Already have an account? Sign in" : "Create an account") { register.toggle() }
            }
            Section { Text("Development preview. Use only a trusted backend; production requires HTTPS.").font(.footnote).foregroundStyle(.secondary) }
        }.swScreen().navigationTitle("") }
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
                if !api.hasLoadedCommunity { Text(api.busy ? "Loading…" : "Could not load. Pull to refresh.").foregroundStyle(SWTokens.textSecondary) }
                else if api.posts.isEmpty { Text("No posts yet. Start the conversation.").foregroundStyle(SWTokens.textSecondary) }
                ForEach(api.posts.indices, id: \.self) { i in let post = api.posts[i]; VStack(alignment: .leading, spacing: 8) {
                    SWIdentity(name: (post["author"] as? [String: Any]).map { text($0,"display_name") } ?? "Member")
                    Text(text(post,"content")); HStack { Text("\(post["likes"] as? Int ?? 0) likes").foregroundStyle(.secondary); Spacer(); Button("Like") { api.run { _ = try await api.request("/v1/posts/\(text(post,"id"))/like", method:"POST"); try await api.refresh() } }.disabled(api.busy) }
                }.swCardRow() }
            }.swScreen().listStyle(.insetGrouped).navigationTitle("Community").toolbar { ToolbarItem(placement:.primaryAction) { Button("New post") { sheet = "post" } }; ToolbarItem(placement:.secondaryAction) { SignOutButton() } }.refreshable { await api.runAwait { try await api.refresh() } } }
                .tabItem { Label("Feed", systemImage:"house") }
            NavigationStack { List {
                if !api.hasLoadedCommunity { Text(api.busy ? "Loading…" : "Could not load. Pull to refresh.").foregroundStyle(SWTokens.textSecondary) }
                else if api.clubs.isEmpty { Text("No clubs yet.").foregroundStyle(SWTokens.textSecondary) }
                ForEach(api.clubs.indices, id:\.self) { i in let club = api.clubs[i]; VStack(alignment:.leading, spacing:6) {
                    Text(text(club,"name")).font(.headline); Text(text(club,"description")); Text(text(club,"location_general")).foregroundStyle(.secondary)
                    if let membership = club["membership"] as? String {
                        SWStatus(text: "Member · \(membership)")
                        if membership == "owner" || membership == "admin" { NavigationLink("Membership requests") { ClubRequestsView(clubID:text(club,"id")) } }
                        if membership == "owner" { NavigationLink("Offer club ownership") { ClubTransferMembersView(clubID:text(club,"id")) } }
                    } else if text(club,"membership_status") == "pending" { SWStatus(text: "Membership request pending") }
                    else { Button("Join / request") { api.run { let result = try await api.request("/v1/clubs/\(text(club,"id"))/join", method:"POST") as? [String:Any]; if text(result ?? [:],"status") == "pending" { api.error = "Request submitted; an administrator must approve it." }; try await api.refresh() } } }
                }.swCardRow() }
            }.swScreen().listStyle(.insetGrouped).navigationTitle("Clubs").toolbar { Button("New club") { sheet = "club" } }.refreshable { await api.runAwait { try await api.refresh() } } }.tabItem { Label("Clubs",systemImage:"person.3") }
            NavigationStack { List {
                if !api.hasLoadedCommunity { Text(api.busy ? "Loading…" : "Could not load. Pull to refresh.").foregroundStyle(SWTokens.textSecondary) }
                else if api.events.isEmpty { Text("No events yet.").foregroundStyle(SWTokens.textSecondary) }
                ForEach(api.events.indices,id:\.self) { i in let event = api.events[i]; VStack(alignment:.leading,spacing:6) {
                    Text(text(event,"title")).font(.headline); Text(text(event,"description")); Text("\(text(event,"starts_at")) · \(text(event,"location_general"))").font(.caption)
                    Text("\(event["confirmed_count"] as? Int ?? 0) confirmed").font(.caption)
                    if let status = event["registration"] as? String, status != "cancelled" { HStack { Text(status.capitalized); Button("Cancel") { cancellationEvent = event }.disabled(api.busy) } }
                    else { Button("Register") { api.run { _ = try await api.request("/v1/events/\(text(event,"id"))/register",method:"POST"); try await api.refresh() } } }
                }.swCardRow() }
            }.swScreen().listStyle(.insetGrouped).navigationTitle("Events").toolbar { Button("New event") { sheet = "event" } }.refreshable { await api.runAwait { try await api.refresh() } } }.tabItem { Label("Events",systemImage:"calendar") }
            NavigationStack { PeopleView() }.tabItem { Label("People", systemImage:"person.2") }
            NavigationStack { AccountView() }.tabItem { Label("Account", systemImage:"person.crop.circle") }
        }.task { api.run { try await api.refresh() } }
        .sheet(isPresented: Binding(get: { sheet != nil }, set: { if !$0 { sheet = nil } })) { CreateView(kind: sheet ?? "post", dismiss: { sheet = nil }) }
        .confirmationDialog("Cancel this registration? A confirmed place may be offered to someone on the waitlist.",isPresented:Binding(get:{ cancellationEvent != nil },set:{ if !$0 { cancellationEvent = nil } }),titleVisibility:.visible) {
            Button("Cancel registration",role:.destructive) { if let event = cancellationEvent { api.run {
                _ = try await api.request("/v1/events/\(text(event,"id"))/registration",method:"DELETE"); cancellationEvent = nil; try await api.refresh()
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
    var body: some View { NavigationStack { Form {
        if kind == "post" { Text("This is a local draft. Nothing is published until you submit it from Local post drafts."); SWField(title: "Your post") { TextField("Share a community moment", text:$description, axis:.vertical) } }
        else {
            SWField(title: kind == "club" ? "Club name" : "Event title") { TextField(kind == "club" ? "Club name" : "Event title",text:$title) }
            if kind == "club" { SWField(title: "Club username (lowercase, underscores)") { TextField("Club username",text:$username).textInputAutocapitalization(.never).autocorrectionDisabled() } }
            SWField(title: "Description") { TextField("Description",text:$description,axis:.vertical) }; SWField(title: "Town or general area") { TextField("Town or general area",text:$location) }
            if kind == "event" { DatePicker("Start",selection:$date); SWField(title: "Capacity (optional)") { TextField("Capacity (optional)",text:$capacity).keyboardType(.numberPad) } }
        }
    }.swScreen().navigationTitle("New \(kind)").toolbar {
        ToolbarItem(placement:.cancellationAction) { Button("Cancel", action:dismiss) }
        ToolbarItem(placement:.confirmationAction) { Button(kind == "post" ? "Save draft" : "Publish") { api.run {
            var body:[String:Any]
            if kind == "post" {
                guard !description.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty, description.count <= 3000, !description.contains("\0") else { throw ApiError.message("Write a post of up to 3000 characters") }
                try DraftStore().create(scope:api.draftScope,content:description); dismiss(); return
            }
            else if kind == "club" { body = ["name":title,"username":username,"description":description,"location_general":location] }
            else { body = ["title":title,"description":description,"location_general":location,"starts_at":ISO8601DateFormatter().string(from:date)]; if !capacity.isEmpty { guard let n = Int(capacity), n > 0 else { throw ApiError.message("Capacity must be a positive number") }; body["max_attendance"] = n } }
            _ = try await api.request("/v1/\(kind == "post" ? "posts" : kind == "club" ? "clubs" : "events")",method:"POST",body:body); dismiss(); try await api.refresh()
        } }.disabled(api.busy) }
    } } }
}

struct AccountView: View {
    @EnvironmentObject var api: API
    @State private var name = ""
    @State private var bio = ""
    @State private var location = ""
    @State private var isPrivate = false
    @State private var showLocation = false
    @State private var restrictDiscovery = false
    @State private var loaded = false
    @State private var deleting = false
    @State private var password = ""
    @State private var confirmation = ""
    @State private var summary: [String: Any] = [:]
    func loadProfile() async throws {
        let result = try await api.request("/v1/me") as? [String: Any] ?? [:]
        name = text(result,"display_name"); bio = text(result,"bio"); location = text(result,"location_general"); isPrivate = result["is_private"] as? Bool ?? false; showLocation = result["show_location"] as? Bool ?? false; restrictDiscovery = result["restrict_discovery"] as? Bool ?? false; loaded = true
    }
    var body: some View {
        Form {
            if loaded {
                Section("Profile") {
                    SWIdentity(name: name)
                    SWField(title: "Display name") { TextField("Display name", text: $name).textContentType(.name) }
                    SWField(title: "Biography") { TextField("Biography", text: $bio, axis: .vertical) }
                    SWField(title: "General location") { TextField("General location", text: $location) }
                    Toggle("Private account", isOn: $isPrivate)
                    Toggle("Show general location on profile", isOn: $showLocation)
                    Toggle("Hide from people discovery", isOn: $restrictDiscovery)
                    Button("Save profile") { api.run {
                        _ = try await api.request("/v1/me", method: "PUT", body: ["display_name":name,"bio":bio,"location_general":location,"is_private":isPrivate,"show_location":showLocation,"restrict_discovery":restrictDiscovery])
                    } }.disabled(api.busy)
                }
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
        }.sheet(isPresented: $deleting) {
            NavigationStack { Form {
                Section("Permanent deletion") {
                    Text(text(summary,"warning"))
                    Text("Owned clubs: \(summary["owned_clubs"] as? Int ?? 0). Organised events: \(summary["organised_events"] as? Int ?? 0). Posts: \(summary["posts"] as? Int ?? 0).")
                    SWField(title: "Password") { SecureField("Password", text: $password).textContentType(.password) }
                    SWField(title: "Type DELETE to confirm") { TextField("Type DELETE to confirm", text: $confirmation).textInputAutocapitalization(.characters).autocorrectionDisabled() }
                    Button("Permanently delete account", role: .destructive) {
                        api.run {
                            _ = try await api.request("/v1/me/delete", method: "POST", body: ["password":password,"confirmation":confirmation])
                            password = ""; deleting = false; try api.signOut()
                        }
                    }.disabled(confirmation != "DELETE" || password.isEmpty || api.busy)
                }
            }.swScreen().navigationTitle("Delete account").toolbar { ToolbarItem(placement:.cancellationAction) { Button("Cancel") { password = ""; confirmation = ""; deleting = false } } } }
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
        people = try await api.request("/v1/people") as? [[String: Any]] ?? []
        requests = try await api.request("/v1/follow-requests") as? [[String: Any]] ?? []
        blocks = try await api.request("/v1/blocks") as? [[String: Any]] ?? []
        loaded = true
    }
    var body: some View {
        List {
            if !loaded {
                if api.busy { ProgressView("Loading people…") }
                else { Button("Retry loading people") { api.run { try await reload() } } }
            }
            Section("Follow requests") {
                if requests.isEmpty && loaded { Text("No follow requests").foregroundStyle(.secondary) }
                ForEach(requests.indices, id: \.self) { i in
                    let person = requests[i]
                    HStack { Text(text(person,"display_name")); Spacer(); Button("Approve") { api.run {
                        _ = try await api.request("/v1/people/\(text(person,"id"))/approve-follower", method:"POST"); try await reload()
                    } } }
                }
            }
            Section("Discover people") {
                if people.isEmpty && loaded { Text("No people found").foregroundStyle(.secondary) }
                ForEach(people.indices, id: \.self) { i in
                    let person = people[i]
                    VStack(alignment:.leading,spacing:5) {
                        SWIdentity(name: text(person,"display_name")); Text("@\(text(person,"username"))").font(.subheadline).foregroundStyle(SWTokens.textSecondary)
                        if !text(person,"location_general").isEmpty { Text(text(person,"location_general")) }
                        HStack {
                            let status = text(person,"following_status")
                            Button(status.isEmpty ? "Follow" : status == "pending" ? "Cancel request" : "Unfollow") { api.run {
                                _ = try await api.request("/v1/people/\(text(person,"id"))/follow", method:status.isEmpty ? "POST" : "DELETE"); try await reload()
                            } }
                            Spacer(); Button("Block", role:.destructive) { pendingBlock = person }
                        }
                    }
                }
            }
            Section("Blocked accounts") {
                if blocks.isEmpty && loaded { Text("No blocked accounts").foregroundStyle(.secondary) }
                ForEach(blocks.indices, id: \.self) { i in let person = blocks[i]
                    HStack { Text(text(person,"display_name")); Spacer(); Button("Unblock") { api.run {
                        _ = try await api.request("/v1/people/\(text(person,"id"))/block", method:"DELETE"); try await reload()
                    } } }
                }
            }
        }.buttonStyle(.borderless).swScreen().navigationTitle("People").task { api.run { try await reload() } }
        .refreshable { await api.runAwait { try await reload() } }
        .confirmationDialog("Block this account? Both follow relationships will be removed.", isPresented: Binding(get:{ pendingBlock != nil },set:{ if !$0 { pendingBlock = nil } }), titleVisibility:.visible) {
            Button("Block", role:.destructive) { if let person = pendingBlock { api.run {
                _ = try await api.request("/v1/people/\(text(person,"id"))/block",method:"POST"); pendingBlock = nil; try await reload(); try await api.refresh()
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
            if loaded && notifications.isEmpty { Text("No notifications").foregroundStyle(.secondary) }
            ForEach(notifications.indices, id: \.self) { i in let item = notifications[i]
                VStack(alignment:.leading, spacing:5) {
                    Text(text(item,"title")).font(.headline); Text(text(item,"body")); Text(text(item,"created_at")).font(.caption).foregroundStyle(.secondary)
                    if !(item["is_read"] as? Bool ?? false) { Button("Mark as read") { api.run {
                        _ = try await api.request("/v1/notifications/\(text(item,"id"))/read",method:"POST"); try await reload()
                    } } }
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
            if loaded && requests.isEmpty { Text("No membership requests").foregroundStyle(.secondary) }
            ForEach(requests.indices, id: \.self) { i in let person = requests[i]
                HStack { Text(text(person,"display_name")); Spacer(); Button("Approve") { api.run {
                    _ = try await api.request("/v1/clubs/\(clubID)/members/\(text(person,"id"))/approve",method:"POST"); try await reload(); try await api.refresh()
                } } }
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
            Section { Text("Drafts are stored on this device. Submit or retry while signed in; nothing is confirmed until the server responds. Posts submitted here are public.").font(.footnote) }
            if !loaded {
                if api.busy { ProgressView("Loading drafts…") }
                else { Button("Retry loading drafts") { api.run { try reload() } } }
            }
            if loaded && drafts.isEmpty { Text("No local drafts").foregroundStyle(.secondary) }
            ForEach(drafts) { draft in
                VStack(alignment:.leading,spacing:6) {
                    Text(draft.content)
                    SWStatus(text: draft.state == "confirmed" ? "Published · server confirmed" : draft.state == "draft" ? "Local draft · not sent" : draft.state == "sending" ? "Submission outcome unknown · retry safely" : draft.state == "conflict" ? "Needs attention · cannot retry this operation" : "Not confirmed · retry safely")
                    if !draft.error.isEmpty { Text(draft.error).font(.caption).foregroundStyle(.secondary) }
                    VStack(alignment: .leading, spacing: SWTokens.spaceXs) {
                        if draft.state == "draft" { Button("Edit") { editing = draft } }
                        if draft.state != "confirmed" && draft.state != "conflict" { Button(draft.state == "draft" ? "Submit" : "Retry") { api.run { try await send(draft) } }.disabled(api.busy) }
                        Button("Remove local copy",role:.destructive) { removing = draft }
                    }
                }.swCardRow()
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
    init(draft: PostDraft, onSaved: @escaping () throws -> Void) { self.draft=draft; self.onSaved=onSaved; _content=State(initialValue:draft.content) }
    var body: some View {
        NavigationStack { Form { SWField(title: "Post") { TextField("Post",text:$content,axis:.vertical) } }.swScreen()
            .navigationTitle("Edit local draft").toolbar {
                ToolbarItem(placement:.cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement:.confirmationAction) { Button("Save") { api.run {
                    guard !content.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty, content.count <= 3000, !content.contains("\0") else { throw ApiError.message("Write a post of up to 3000 characters") }
                    try DraftStore().edit(scope:api.draftScope,id:draft.id,content:content); try onSaved(); dismiss()
                } }.disabled(api.busy) }
            }
        }
    }
}


// Ownership is only changed after the invited member accepts on the server.
struct ClubTransferMembersView: View {
    @EnvironmentObject var api: API
    let clubID: String
    @State private var members: [[String:Any]] = []
    @State private var offset = 0
    @State private var selected: [String:Any]?
    func reload() async throws { members = try await api.request("/v1/clubs/\(clubID)/members?offset=\(offset)") as? [[String:Any]] ?? [] }
    var body: some View {
        List {
            Text("Choose an active member. They must accept before ownership changes. Events keep their existing organisers; deleting an organiser can still remove their events.").font(.footnote)
            HStack {
                if offset > 0 { Button("Previous members") { api.run { offset -= 100; try await reload() } }.disabled(api.busy) }
                Button("Next members") { api.run { offset += 100; try await reload() } }.disabled(api.busy || offset >= 100000)
            }
            ForEach(members.indices, id:\.self) { index in
                let person = members[index]
                if text(person,"id") != api.accountID {
                    Button("Offer to \(text(person,"display_name")) (@\(text(person,"username")))") { selected = person }.disabled(api.busy)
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
        accepting = nil; try await reload(); try await api.refresh()
    }
    var body: some View {
        List {
            Text("Offers need an online decision. Ownership does not transfer event organisers or prevent all deletion of content.").font(.footnote)
            if !loaded {
                if api.busy { ProgressView("Loading offers…") }
                else { Button("Retry loading offers") { api.run { try await reload() } } }
            } else if offers.isEmpty { Text("No pending offers").foregroundStyle(.secondary) }
            ForEach(offers.indices,id:\.self) { index in
                let offer = offers[index]
                VStack(alignment:.leading) {
                    Text(text(offer,"club_name")).font(.headline)
                    if text(offer,"candidate_id") == api.accountID {
                        Text("You have been invited to become owner.")
                        HStack { Button("Review and accept") { accepting = offer }; Button("Decline") { api.run { try await act(offer,"decline") } } }.disabled(api.busy)
                    } else {
                        Text("Waiting for the invited member to decide.")
                        Button("Cancel offer") { api.run { try await act(offer,"cancel") } }.disabled(api.busy)
                    }
                }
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
    func reload() async throws {
        registrations = try await api.request("/v1/me/registrations?offset=\(offset)") as? [[String:Any]] ?? []
        loaded = true
    }
    var body: some View {
        List {
            Text("Online server status. Some event details may be unavailable. If a request loses its connection, refresh before trying again.").font(.footnote)
            HStack {
                if offset > 0 { Button("Previous") { api.run { offset -= 100; try await reload() } }.disabled(api.busy) }
                Button("Next") { api.run { offset += 100; try await reload() } }.disabled(api.busy || offset >= 100000)
            }
            if !loaded {
                if api.busy { ProgressView("Loading registrations…") }
                else { Button("Retry loading registrations") { api.run { try await reload() } } }
            } else if registrations.isEmpty { Text("No registrations on this page").foregroundStyle(.secondary) }
            ForEach(registrations.indices, id:\.self) { index in
                let item = registrations[index]
                VStack(alignment:.leading,spacing:6) {
                    Text(text(item,"title")).font(.headline)
                    if let start = item["starts_at"] as? String { Text(start).font(.caption) }
                    Text(text(item,"status").capitalized)
                    Button("Cancel registration",role:.destructive) { cancelling = item }.disabled(api.busy)
                }
            }
        }.swScreen().navigationTitle("My registrations")
        .task { api.run { try await reload() } }
        .refreshable { await api.runAwait { try await reload() } }
        .confirmationDialog("Cancel this registration? A confirmed place may be offered to someone on the waitlist.",isPresented:Binding(get:{ cancelling != nil },set:{ if !$0 { cancelling = nil } }),titleVisibility:.visible) {
            Button("Cancel registration",role:.destructive) { if let item = cancelling { api.run {
                _ = try await api.request("/v1/events/\(text(item,"event_id"))/registration",method:"DELETE")
                cancelling = nil; try await reload(); try await api.refresh()
            } } }
        }
    }
}
