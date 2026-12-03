package uk.swolo.app

import android.os.Bundle
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { SWTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() } } } }
}
class ApiHttpException(val status: Int, message: String) : IllegalStateException(message)
// Validation responses may include submitted input (including passwords). Never display it.
private fun safeServerMessage(raw: String, status: Int): String {
    val fallback = "Request failed ($status)"
    val detail = runCatching { JSONObject(raw).opt("detail") }.getOrNull()
    if (detail is String && detail.isNotEmpty()) return detail
    if (detail !is JSONArray) return fallback
    val messages = (0 until minOf(detail.length(), 3)).mapNotNull { index ->
        val entry = detail.optJSONObject(index) ?: return@mapNotNull null
        val message = entry.optString("msg").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val location = entry.optJSONArray("loc")
        val field = if (location != null && location.length() > 0) location.optString(location.length() - 1) else ""
        if (field.isEmpty() || field == "body") message else "${field.replace('_', ' ')}: $message"
    }
    return messages.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: fallback
}
class Api {
    var base = "http://10.0.2.2:8000"
    @Volatile var token = ""
    var accountId = ""
    fun draftScope() = base.trimEnd('/') + "|" + accountId
    private val http = OkHttpClient()
    suspend fun request(path: String, method: String = "GET", body: JSONObject? = null, idempotencyKey: String? = null): Any = withContext(Dispatchers.IO) {
        val sessionToken = token
        val builder = Request.Builder().url(base.trimEnd('/') + path)
        if (sessionToken.isNotEmpty()) builder.header("Authorization", "Bearer $sessionToken")
        if (idempotencyKey != null) builder.header("Idempotency-Key", idempotencyKey)
        val payload = body?.toString()?.toRequestBody("application/json".toMediaType())
        builder.method(method, when { payload != null -> payload; method == "POST" -> "".toRequestBody(null); else -> null })
        try { http.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string() ?: "{}"
            if (sessionToken != token) throw IllegalStateException("Session changed. Please try again.")
            if (!response.isSuccessful) {
                val message = if (response.code in listOf(502, 503, 504)) "Server unavailable (HTTP ${response.code}). Check the API address and that the test server is running. Appetize needs a reachable HTTPS address." else safeServerMessage(raw, response.code)
                throw ApiHttpException(response.code, message)
            }
            if (raw.trimStart().startsWith("[")) JSONArray(raw) else JSONObject(raw)
        } } catch (e: java.io.IOException) {
            throw IllegalStateException("Could not reach the server. Check the API address and that the test server is running. Appetize needs a reachable HTTPS address, not localhost.", e)
        }
    }
}
fun JSONArray.toList(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
@Composable fun App() {
    val api = remember { Api() }
    val context = LocalContext.current
    val draftDao = remember { DraftDatabase.get(context).drafts() }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var activeRequests by remember { mutableIntStateOf(0) }
    var posts by remember { mutableStateOf(emptyList<JSONObject>()) }
    var clubs by remember { mutableStateOf(emptyList<JSONObject>()) }
    var events by remember { mutableStateOf(emptyList<JSONObject>()) }
    var communityLoaded by remember { mutableStateOf(false) }
    suspend fun refresh() {
        val newPosts = (api.request("/v1/posts") as JSONArray).toList()
        val newClubs = (api.request("/v1/clubs") as JSONArray).toList()
        val newEvents = (api.request("/v1/events") as JSONArray).toList()
        posts = newPosts; clubs = newClubs; events = newEvents; communityLoaded = true
    }
    fun run(action: suspend () -> Unit) { scope.launch { activeRequests++; busy = true; error = ""; try { action() } catch (e: Exception) { error = e.message ?: "Request failed" } finally { activeRequests--; busy = activeRequests > 0 } } }
    if (error.isNotEmpty()) AlertDialog(onDismissRequest = { error = "" }, title = { Text("Notice") }, text = { Text(error) }, confirmButton = { TextButton(onClick = { error = "" }) { Text("OK") } })
    if (token.isEmpty()) {
        var base by remember { mutableStateOf(api.base) }; var email by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }
        var username by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var register by remember { mutableStateOf(false) }
        var validateFields by remember { mutableStateOf(false) }
        val baseError = if (base.isEmpty()) "Enter an API address" else null
        val emailError = if (email.isEmpty()) "Enter an email address" else null
        val passwordError = when {
            password.isEmpty() -> "Enter a password"
            password.codePointLength() > 128 || (register && password.codePointLength() < 10) -> if (register) "Password must be 10 to 128 characters" else "Password must be 128 characters or fewer"
            else -> null
        }
        val usernameError = if (username.codePointLength() !in 3..30) "Username must be 3 to 30 characters" else null
        val nameError = if (name.codePointLength() !in 1..100) "Display name must be 1 to 100 characters" else null
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        Column(Modifier.widthIn(max = SWTokens.sizeContentMax).fillMaxWidth().verticalScroll(rememberScrollState()).padding(SWTokens.spaceXl), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
            Spacer(Modifier.height(SWTokens.spaceXl))
            Text("SWOLO", style = SWType.display())
            Text("Connect with your fitness community", style = SWType.subsection(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SWTokens.spaceMd))
            SWTonalField(base, { base = it }, label = "API address (required)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false), enabled = !busy, error = if (validateFields) baseError else null)
            SWTonalField(email, { email = it }, label = "Email (required)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrect = false), enabled = !busy, error = if (validateFields) emailError else null)
            SWTonalField(password, { password = it }, label = "Password (required)", visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), enabled = !busy, error = if (validateFields) passwordError else null)
            if (register) {
                SWTonalField(username, { username = it }, label = "Username (required)", keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false), enabled = !busy, error = if (validateFields) usernameError else null)
                SWTonalField(name, { name = it }, label = "Display name (required)", keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), enabled = !busy, error = if (validateFields) nameError else null)
            }
            Button(modifier = Modifier.fillMaxWidth().heightIn(min = SWTokens.sizeControl), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer), enabled = !busy, onClick = {
                validateFields = true
                if (baseError == null && emailError == null && passwordError == null && (!register || (usernameError == null && nameError == null))) run {
                api.base = base
                val body = JSONObject().put("email", email).put("password", password)
                if (register) body.put("username", username).put("display_name", name)
                val response = api.request(if (register) "/v1/auth/register" else "/v1/auth/login", "POST", body) as JSONObject
                api.accountId = response.getJSONObject("user").getString("id"); check(api.accountId.isNotBlank()) { "Invalid sign-in response" }; api.token = response.getString("access_token"); token = api.token; refresh()
            } }) { Text(if (busy) "Working…" else if (register) "Create account" else "Sign in") }
            TextButton(enabled = !busy, onClick = { register = !register; validateFields = false }) { Text(if (register) "Already have an account? Sign in" else "Create an account") }
            if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Loading…", style = MaterialTheme.typography.bodySmall) }
            Text("Development preview. Use only a trusted backend; production requires HTTPS.", style = MaterialTheme.typography.bodySmall)
        }
        }
    } else {
        var profileSaved by remember { mutableStateOf(false) }
        var tab by remember { mutableIntStateOf(0) }; var notificationsReturnTab by remember { mutableIntStateOf(0) }; var creating by remember { mutableStateOf(false) }
        var draftsOpen by remember { mutableStateOf(false) }
        var drafts by remember { mutableStateOf(emptyList<PostDraftEntity>()) }
        var editingDraft by remember { mutableStateOf<PostDraftEntity?>(null) }
        var discardingDraft by remember { mutableStateOf<PostDraftEntity?>(null) }
        var confirmLogout by remember { mutableStateOf(false) }
        suspend fun reloadDrafts() { drafts = draftDao.list(api.draftScope()) }
        suspend fun logout(keepDrafts: Boolean = false) {
            val key = api.draftScope()
            try { if (!keepDrafts) draftDao.clear(key) } finally {
                api.token = ""; api.accountId = ""; token = ""; posts = emptyList(); clubs = emptyList(); events = emptyList(); drafts = emptyList(); communityLoaded = false
            }
        }
        suspend fun submitDraft(draft: PostDraftEntity) {
            val key = api.draftScope()
            check(draftDao.sending(key, draft.id) == 1) { "Draft cannot be submitted" }
            reloadDrafts()
            try {
                val result = api.request("/v1/posts", "POST", JSONObject().put("content", draft.content), draft.id) as JSONObject
                val serverId = result.getString("id")
                check(serverId.isNotEmpty()) { "Invalid server acknowledgement; retry the same draft" }
                check(draftDao.confirmed(key, draft.id, serverId) == 1) { "Could not save server acknowledgement; retry safely" }
            } catch (e: Exception) {
                val state = if (e is ApiHttpException && e.status in listOf(409, 410, 422)) "conflict" else "failed"
                check(draftDao.failed(key, draft.id, (e.message ?: "Submission failed").take(500), state) == 1) { "Could not save draft status; retry safely" }
                reloadDrafts(); throw e
            }
            reloadDrafts(); refresh()
        }
        var profile by remember { mutableStateOf<JSONObject?>(null) }
        var deletionSummary by remember { mutableStateOf<JSONObject?>(null) }
        var notifications by remember { mutableStateOf(emptyList<JSONObject>()) }
        var notificationsLoaded by remember { mutableStateOf(false) }
        var peopleLoaded by remember { mutableStateOf(false) }
        var people by remember { mutableStateOf(emptyList<JSONObject>()) }
        var requests by remember { mutableStateOf(emptyList<JSONObject>()) }
        var blocks by remember { mutableStateOf(emptyList<JSONObject>()) }
        var pendingBlock by remember { mutableStateOf<JSONObject?>(null) }
        var selectedClub by remember { mutableStateOf<JSONObject?>(null) }
        var clubRequests by remember { mutableStateOf(emptyList<JSONObject>()) }
        var transferClub by remember { mutableStateOf<JSONObject?>(null) }
        var transferMembers by remember { mutableStateOf(emptyList<JSONObject>()) }
        var transferOffset by remember { mutableIntStateOf(0) }
        var offerCandidate by remember { mutableStateOf<JSONObject?>(null) }
        var offersOpen by remember { mutableStateOf(false) }
        var ownershipOffers by remember { mutableStateOf(emptyList<JSONObject>()) }
        var offersLoaded by remember { mutableStateOf(false) }
        var acceptingOffer by remember { mutableStateOf<JSONObject?>(null) }
        var registrationsOpen by remember { mutableStateOf(false) }
        var registrations by remember { mutableStateOf(emptyList<JSONObject>()) }
        var registrationsLoaded by remember { mutableStateOf(false) }
        var registrationOffset by remember { mutableIntStateOf(0) }
        var cancellingRegistration by remember { mutableStateOf<JSONObject?>(null) }
        suspend fun loadRegistrations(targetOffset: Int) {
            val result = (api.request("/v1/me/registrations?offset=$targetOffset") as JSONArray).toList()
            registrations = result; registrationOffset = targetOffset; registrationsLoaded = true
        }
        suspend fun reloadRegistrations() { loadRegistrations(registrationOffset) }
        suspend fun reloadOffers() { ownershipOffers = (api.request("/v1/me/ownership-offers") as JSONArray).toList(); offersLoaded = true }
        suspend fun resolveOffer(offer: JSONObject, action: String) {
            api.request("/v1/ownership-offers/${offer.getString("id")}/$action", "POST")
            // Never show resolved offers as actionable if the subsequent refresh fails.
            acceptingOffer = null; ownershipOffers = emptyList(); offersLoaded = false
            if (action == "accept") { posts = emptyList(); clubs = emptyList(); events = emptyList(); communityLoaded = false }
            reloadOffers()
            if (action == "accept") refresh()
        }

        suspend fun reloadNotifications() {
            notifications = (api.request("/v1/notifications") as JSONArray).toList()
            notificationsLoaded = true
        }
        suspend fun reloadPeople() {
            val newPeople = (api.request("/v1/people") as JSONArray).toList()
            val newRequests = (api.request("/v1/follow-requests") as JSONArray).toList()
            val newBlocks = (api.request("/v1/blocks") as JSONArray).toList()
            people = newPeople; requests = newRequests; blocks = newBlocks; peopleLoaded = true
        }
        BackHandler(enabled = tab == 5) { tab = notificationsReturnTab }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val labels = listOf("Feed", "Clubs", "Events", "People", "Account")
                    val icons = listOf(Icons.Outlined.Home, Icons.Outlined.Groups, Icons.Outlined.Event, Icons.Outlined.People, Icons.Outlined.Person)
                    labels.forEachIndexed { index, label ->
                        NavigationBarItem(selected = tab == index || (tab == 5 && index == notificationsReturnTab), enabled = !busy,
                            onClick = { tab = index; if (index == 3) run { reloadPeople() }; if (index == 4) { profileSaved = false; run { profile = api.request("/v1/me") as JSONObject } } },
                            icon = { Icon(icons[index], contentDescription = null) }, label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer, selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer))
                    }
                }
            }
        ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).imePadding(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        Column(Modifier.widthIn(max = SWTokens.sizeContentMax).fillMaxSize().padding(horizontal = SWTokens.spaceLg)) {
            Row(Modifier.fillMaxWidth().padding(vertical = SWTokens.spaceSm), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(listOf("Community", "Clubs", "Events", "People", "Account", "Notifications")[tab], style = SWType.screen(), modifier = Modifier.weight(1f))
                if (tab != 5) IconButton(enabled = !busy, onClick = { notificationsReturnTab = tab; tab = 5; run { reloadNotifications() } }) {
                    Icon(Icons.Outlined.Notifications, contentDescription = "Notifications")
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (tab < 3) {
            var actionsOpen by remember(tab) { mutableStateOf(false) }
            LaunchedEffect(busy) { if (busy) actionsOpen = false }
            Row(Modifier.fillMaxWidth().padding(bottom = SWTokens.spaceSm), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                Button(modifier = Modifier.weight(1f).heightIn(min = SWTokens.sizeControl),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                    onClick = { creating = true }, enabled = !busy) { Text(listOf("New post", "New club", "New event")[tab]) }
                Box {
                    IconButton(enabled = !busy, onClick = { actionsOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More actions")
                    }
                    DropdownMenu(expanded = actionsOpen && !busy, onDismissRequest = { actionsOpen = false }) {
                        if (tab == 0) DropdownMenuItem(text = { Text("Local drafts") }, onClick = { actionsOpen = false; run { reloadDrafts(); draftsOpen = true } })
                        DropdownMenuItem(text = { Text("Refresh") }, onClick = { actionsOpen = false; run { refresh() } })
                    }
                }
            }
            val values = when (tab) { 0 -> posts; 1 -> clubs; else -> events }
            if (!communityLoaded) SWContentState(if (busy) "Loading…" else "Could not load. Try again.", loading = busy, onRetry = { run { refresh() } })
            else if (values.isEmpty()) SWContentState(listOf("No posts yet. Start the conversation.", "No clubs yet.", "No events yet.")[tab])
            LazyColumn(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                items(values, key = { it.getString("id") }) { item ->
                    if (tab == 0) {
                        SWPost(author = item.optJSONObject("author")?.optString("display_name") ?: "Member", timestamp = swDisplayDate(item.optString("created_at")), content = item.optString("content"), likes = item.optInt("likes"), busy = busy) {
                            run { api.request("/v1/posts/${item.getString("id")}/like", "POST"); refresh() }
                        }
                    } else SWCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(SWTokens.spaceLg), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                        when (tab) {
                            1 -> { SWListingSummary(item.optString("name"), item.optString("description"), listOf(item.optString("location_general"))); if (!item.isNull("membership")) { val role = item.optString("membership"); SWStatus("Member · $role"); if (role == "owner" || role == "admin") TextButton(enabled = !busy, onClick = { run { clubRequests = (api.request("/v1/clubs/${item.getString("id")}/requests") as JSONArray).toList(); selectedClub = item } }) { Text("Membership requests") }; if (role == "owner") TextButton(enabled = !busy, onClick = { run { transferOffset = 0; transferMembers = (api.request("/v1/clubs/${item.getString("id")}/members?offset=0") as JSONArray).toList(); transferClub = item } }) { Text("Offer club ownership") } } else if (item.optString("membership_status") == "pending") SWStatus("Membership request pending") else SWOutlinedAction(title = "Join / request", accessibilityName = "Join or request to join ${item.optString("name")}", enabled = !busy) { run { val result = api.request("/v1/clubs/${item.getString("id")}/join", "POST") as JSONObject; refresh(); if (result.optString("status") == "pending") error = "Request submitted; an administrator must approve it." } } }
                            else -> { SWEventSummary(item.optString("title"), item.optString("description"), swDisplayDate(item.optString("starts_at")), item.optString("location_general"), if (item.has("confirmed_count") && !item.isNull("confirmed_count")) item.optInt("confirmed_count") else null, item.optBoolean("is_cancelled")); val status = if (item.isNull("registration")) "" else item.optString("registration"); if (status.isNotEmpty() && status != "cancelled") { SWStatus(status.replaceFirstChar { it.uppercase() }); TextButton(modifier = Modifier.semantics { contentDescription = "Cancel registration for ${item.optString("title")}" }, onClick = { cancellingRegistration = JSONObject().put("event_id", item.getString("id")).put("title", item.optString("title")) }, enabled = !busy) { Text("Cancel registration") } } else SWOutlinedAction(title = "Register", accessibilityName = "Register for ${item.optString("title")}", enabled = !busy && !item.optBoolean("is_cancelled")) { run { api.request("/v1/events/${item.getString("id")}/register", "POST"); refresh() } } }
                        }
                    } }
                }
            }
            } else if (tab == 3) {
                PeopleList(people = people, requests = requests, blocks = blocks, busy = busy, loaded = peopleLoaded,
                    onRefresh = { run { reloadPeople() } },
                    onApprove = { id -> run { api.request("/v1/people/$id/approve-follower", "POST"); reloadPeople() } },
                    onFollow = { id, following -> run { api.request("/v1/people/$id/follow", if (following) "DELETE" else "POST"); reloadPeople() } },
                    onBlock = { pendingBlock = it },
                    onUnblock = { id -> run { api.request("/v1/people/$id/block", "DELETE"); reloadPeople() } })
            } else if (tab == 4) {
              Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                profile?.let { account -> AccountEditor(account = account, busy = busy, saved = profileSaved, onChange = { profileSaved = false }, onSave = { body -> profileSaved = false; run { profile = api.request("/v1/me", "PUT", body) as JSONObject; profileSaved = true } }, onDelete = { run { deletionSummary = api.request("/v1/me/deletion-summary") as JSONObject } }) } ?: if (busy) Text("Loading profile…") else TextButton(onClick = { run { profile = api.request("/v1/me") as JSONObject } }) { Text("Retry loading profile") }
                Text("Account", style = SWType.section(), modifier = Modifier.padding(top = SWTokens.spaceLg))
                TextButton(enabled = !busy, onClick = { run { reloadOffers(); offersOpen = true } }) { Text("Club ownership offers") }
                TextButton(enabled = !busy, onClick = { run { loadRegistrations(0); registrationsOpen = true } }) { Text("My registrations") }
                TextButton(enabled = !busy, onClick = { confirmLogout = true }) { Text("Sign out") }
              }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                    item {
                        TextButton(onClick = { tab = notificationsReturnTab }) { Text("Back") }
                        TextButton(enabled = !busy, onClick = { run { reloadNotifications() } }) { Text("Refresh notifications") }
                        if (!notificationsLoaded) SWContentState(if (busy) "Loading notifications…" else "Could not load notifications. Refresh to try again.", loading = busy)
                        else if (notifications.isEmpty()) SWContentState("No notifications")
                    }
                    items(notifications, key = { it.getString("id") }) { item ->
                        SWNotification(title = item.optString("title"), message = item.optString("body"), timestamp = swDisplayDate(item.optString("created_at")), isRead = item.optBoolean("is_read"), busy = busy) {
                            run { api.request("/v1/notifications/${item.getString("id")}/read", "POST"); reloadNotifications() }
                        }
                    }
                }
            }
        }
        }
        }
        transferClub?.let { club -> AlertDialog(onDismissRequest = { if (!busy) transferClub = null }, title = { Text("Offer ownership of ${club.optString("name")}") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Choose an active member. They must accept before ownership changes. Events keep their organisers; deleting an organiser can still remove their events.")
                Column {
                    if (transferOffset > 0) TextButton(enabled = !busy, onClick = { run {
                        val target = transferOffset - 100
                        val result = (api.request("/v1/clubs/${club.getString("id")}/members?offset=$target") as JSONArray).toList()
                        transferMembers = result; transferOffset = target
                    } }) { Text("Previous members") }
                    TextButton(enabled = !busy && transferOffset < 100000, onClick = { run {
                        val target = transferOffset + 100
                        val result = (api.request("/v1/clubs/${club.getString("id")}/members?offset=$target") as JSONArray).toList()
                        transferMembers = result; transferOffset = target
                    } }) { Text("Next members") }
                }
                val candidates = transferMembers.filter { it.optString("id") != api.accountId }
                if (candidates.isEmpty()) SWContentState("No other members on this page")
                candidates.forEach { person ->
                    SWInsetGroup {
                        val username = person.optString("username")
                        SWIdentity(person.optString("display_name"), if (username.isEmpty()) "" else "@$username")
                        TextButton(modifier = Modifier.semantics { contentDescription = "Offer ownership to ${person.optString("display_name")}" }, enabled = !busy, onClick = { offerCandidate = person }) { Text("Offer ownership") }
                    }
                    Spacer(Modifier.height(SWTokens.spaceSm))
                }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = { transferClub = null }) { Text("Close") } }) }
        offerCandidate?.let { person -> AlertDialog(onDismissRequest = { if (!busy) offerCandidate = null }, title = { Text("Send ownership offer?") }, text = { Text("Offer ownership to ${person.optString("display_name")}? You remain owner until they accept.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run {
            val clubId = checkNotNull(transferClub).getString("id")
            api.request("/v1/clubs/$clubId/ownership-offers", "POST", JSONObject().put("candidate_id", person.getString("id")))
            offerCandidate = null; transferClub = null
        } }) { Text("Send offer") } }, dismissButton = { TextButton(enabled = !busy, onClick = { offerCandidate = null }) { Text("Cancel") } }) }
        if (offersOpen) AlertDialog(onDismissRequest = { if (!busy) offersOpen = false }, title = { Text("Club ownership offers") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
                Text("Offers need an online decision. Ownership does not transfer event organisers or prevent all deletion of content.", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!offersLoaded) SWContentState(if (busy) "Loading offers…" else "Could not load offers. Try again.", loading = busy, onRetry = { run { reloadOffers() } })
                else if (ownershipOffers.isEmpty()) SWContentState("No pending offers")
                ownershipOffers.forEach { offer ->
                    SWOwnershipOffer(clubName = offer.optString("club_name"), isCandidate = offer.optString("candidate_id") == api.accountId, busy = busy,
                        onReview = { acceptingOffer = offer }, onDecline = { run { resolveOffer(offer, "decline") } },
                        onCancel = { run { resolveOffer(offer, "cancel") } })
                }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = { run { reloadOffers() } }) { Text("Refresh") } }, dismissButton = { TextButton(enabled = !busy, onClick = { offersOpen = false }) { Text("Close") } })
        acceptingOffer?.let { offer -> AlertDialog(onDismissRequest = { if (!busy) acceptingOffer = null }, title = { Text("Accept ownership?") }, text = { Text("Accept ownership of ${offer.optString("club_name")}? You will be responsible for managing this club.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run {
            resolveOffer(offer, "accept")
        } }) { Text("Accept ownership") } }, dismissButton = { TextButton(enabled = !busy, onClick = { acceptingOffer = null }) { Text("Cancel") } }) }
        if (registrationsOpen) AlertDialog(onDismissRequest = { if (!busy) registrationsOpen = false }, title = { Text("My registrations") }, text = {
            LazyColumn(Modifier.heightIn(max = SWTokens.sizeDialogListMax), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
                item {
                    Text("Online server status. Some event details may be unavailable. If a request loses its connection, refresh before trying again.", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column {
                        if (registrationOffset > 0) TextButton(enabled = !busy && registrationsLoaded, onClick = { run { loadRegistrations(registrationOffset - 100) } }) { Text("Previous") }
                        TextButton(enabled = !busy && registrationsLoaded && registrationOffset < 100000, onClick = { run { loadRegistrations(registrationOffset + 100) } }) { Text("Next") }
                    }
                    if (!registrationsLoaded) SWContentState(if (busy) "Loading registrations…" else "Could not load registrations. Try again.", loading = busy, onRetry = { run { reloadRegistrations() } })
                    else if (registrations.isEmpty()) SWContentState("No registrations on this page")
                }
                itemsIndexed(registrations, key = { _, registration -> registration.getString("event_id") }) { index, registration ->
                    SWRegistrationRow(title = registration.optString("title"), start = if (registration.isNull("starts_at")) "" else swDisplayDate(registration.optString("starts_at")),
                        status = registration.optString("status"), position = index + 1, busy = busy, onCancel = { cancellingRegistration = registration })
                }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = { run { reloadRegistrations() } }) { Text("Refresh") } }, dismissButton = { TextButton(enabled = !busy, onClick = { registrationsOpen = false }) { Text("Close") } })
        cancellingRegistration?.let { registration -> AlertDialog(onDismissRequest = { if (!busy) cancellingRegistration = null }, title = { Text("Cancel registration for ${registration.optString("title")}?") }, text = { Text("A confirmed place may be offered to someone on the waitlist.") }, confirmButton = { TextButton(enabled = !busy, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), onClick = { run {
            api.request("/v1/events/${registration.getString("event_id")}/registration", "DELETE")
            cancellingRegistration = null; registrations = emptyList(); registrationsLoaded = false
            posts = emptyList(); clubs = emptyList(); events = emptyList(); communityLoaded = false
            if (registrationsOpen) reloadRegistrations()
            refresh()
        } }) { Text("Cancel registration") } }, dismissButton = { TextButton(enabled = !busy, onClick = { cancellingRegistration = null }) { Text("Keep registration") } }) }
        selectedClub?.let { club -> AlertDialog(onDismissRequest = { if (!busy) selectedClub = null }, title = { Text("Membership requests") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (clubRequests.isEmpty()) Text("No membership requests")
                clubRequests.forEach { person -> Column(Modifier.padding(vertical = SWTokens.spaceSm)) {
                    SWIdentity(person.optString("display_name"))
                    TextButton(modifier = Modifier.semantics { contentDescription = "Approve membership request from ${person.optString("display_name")}" }, enabled = !busy, onClick = { run {
                        val clubID = club.getString("id"); api.request("/v1/clubs/$clubID/members/${person.getString("id")}/approve", "POST"); clubRequests = (api.request("/v1/clubs/$clubID/requests") as JSONArray).toList(); refresh()
                    } }) { Text("Approve") }
                } }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = { selectedClub = null }) { Text("Close") } }) }
        pendingBlock?.let { person -> AlertDialog(onDismissRequest = { if (!busy) pendingBlock = null }, title = { Text("Block ${person.optString("display_name")}?") }, text = { Text("Both follow relationships will be removed.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run {
            api.request("/v1/people/${person.getString("id")}/block", "POST")
            pendingBlock = null; people = emptyList(); requests = emptyList(); blocks = emptyList(); peopleLoaded = false
            posts = emptyList(); clubs = emptyList(); events = emptyList(); communityLoaded = false
            reloadPeople(); refresh()
        } }) { Text("Block") } }, dismissButton = { TextButton(enabled = !busy, onClick = { pendingBlock = null }) { Text("Cancel") } }) }
        deletionSummary?.let { summary -> DeleteAccountDialog(summary = summary, busy = busy, onDismiss = { deletionSummary = null }, onDelete = { password -> run {
            api.request("/v1/me/delete", "POST", JSONObject().put("password", password).put("confirmation", "DELETE"))
            deletionSummary = null; profile = null; logout()
        } }) }
        if (confirmLogout) AlertDialog(onDismissRequest = { if (!busy) confirmLogout = false }, title = { Text("Sign out or sign in again?") }, text = { Text("Keeping drafts leaves them on this device for this account and server. An attempted post may already have been published.") }, confirmButton = { Column {
            TextButton(enabled = !busy, onClick = { run { confirmLogout = false; logout(keepDrafts = true) } }) { Text("Sign in again, keep local drafts") }
            TextButton(enabled = !busy, onClick = { run { confirmLogout = false; logout() } }) { Text("Sign out and remove local drafts") }
        } }, dismissButton = { TextButton(enabled = !busy, onClick = { confirmLogout = false }) { Text("Cancel") } })
        if (draftsOpen) DraftsDialog(drafts = drafts, busy = busy, onDismiss = { draftsOpen = false }, onEdit = { editingDraft = it }, onSubmit = { draft -> run { submitDraft(draft) } }, onDiscard = { discardingDraft = it })
        editingDraft?.let { draft -> EditDraftDialog(draft = draft, busy = busy, onDismiss = { editingDraft = null }, onSave = { content -> run {
            require(content.isNotBlank() && content.length <= 3000 && !content.contains('\u0000')) { "Write a post of up to 3000 characters" }
            check(draftDao.edit(api.draftScope(), draft.id, content) == 1) { "Only unsent drafts can be edited" }; editingDraft = null; reloadDrafts()
        } }) }
        discardingDraft?.let { draft -> AlertDialog(onDismissRequest = { if (!busy) discardingDraft = null }, title = { Text("Remove local copy?") }, text = { Text("An attempted post may already have been published and will not be deleted from the server.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run { draftDao.remove(api.draftScope(), draft.id); discardingDraft = null; reloadDrafts() } }) { Text("Remove local copy") } }, dismissButton = { TextButton(enabled = !busy, onClick = { discardingDraft = null }) { Text("Cancel") } }) }
        if (creating) CreateDialog(tab = tab, busy = busy, onDismiss = { creating = false }, onSubmit = { body -> run {
            if (tab == 0) {
                val content = body.optString("content"); require(content.isNotBlank() && content.length <= 3000 && !content.contains('\u0000')) { "Write a post of up to 3000 characters" }
                draftDao.insert(PostDraftEntity(id = UUID.randomUUID().toString(), scope = api.draftScope(), content = content)); creating = false; reloadDrafts(); draftsOpen = true
            } else { api.request(listOf("/v1/posts", "/v1/clubs", "/v1/events")[tab], "POST", body); creating = false; refresh() }
        } })
    }
}
/** Keep manual ISO entry available. Cancelling either picker leaves the field unchanged. */
private fun chooseEventStart(context: Context, dark: Boolean, existing: String, onSelected: (EventStartSelection) -> Unit) {
    val zone = ZoneId.systemDefault()
    val initial = runCatching { OffsetDateTime.parse(existing).atZoneSameInstant(zone) }
        .getOrElse { ZonedDateTime.now(zone).plusDays(1) }
    val themed = ContextThemeWrapper(context, if (dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert)
    DatePickerDialog(themed, { _, year, month, day ->
        TimePickerDialog(themed, { _, hour, minute ->
            val local = LocalDateTime.of(year, month + 1, day, hour, minute)
            onSelected(eventStartForLocal(local, zone))
        }, initial.hour, initial.minute, android.text.format.DateFormat.is24HourFormat(context)).apply {
            setTitle("Choose start time")
        }.show()
    }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
        setTitle("Choose start date")
    }.show()
}

@Composable fun CreateDialog(tab: Int, busy: Boolean, onDismiss: () -> Unit, onSubmit: (JSONObject) -> Unit) {
    var title by remember { mutableStateOf("") }; var content by remember { mutableStateOf("") }; var username by remember { mutableStateOf("") }; var location by remember { mutableStateOf("") }; var starts by remember { mutableStateOf("") }; var capacity by remember { mutableStateOf("") }
    var postError by remember { mutableStateOf(false) }
    var pickerError by remember { mutableStateOf<String?>(null) }
    var pickerNote by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    var validateFields by remember { mutableStateOf(false) }
    val titleError = if (title.codePointLength() !in 1..200) "Enter a name of 1 to 200 characters" else null
    val usernameError = if (!username.matches(Regex("[a-z0-9_]{3,50}"))) "Use 3 to 50 lowercase letters, numbers or underscores" else null
    val descriptionError = if (content.codePointLength() > 3000) "Description must be 3000 characters or fewer" else null
    val locationLimit = if (tab == 1) 100 else 200
    val locationError = if (location.codePointLength() > locationLimit) "Location must be $locationLimit characters or fewer" else null
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(listOf("New post", "New club", "New event")[tab]) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
            if (tab == 0) Text("This is a local draft. Nothing is published until you submit it from Local drafts.", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (tab != 0) SWTonalField(title, { title = it }, label = if (tab == 1) "Club name (required)" else "Event title (required)", singleLine = false, enabled = !busy, error = if (validateFields) titleError else null)
            if (tab == 1) SWTonalField(username, { username = it }, label = "Username (required; lowercase and underscores)", keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false), enabled = !busy, error = if (validateFields) usernameError else null)
            SWTonalField(content, { content = it; postError = false }, label = if (tab == 0) "Your post (required)" else "Description", singleLine = false, enabled = !busy, error = if (postError) "Write a post of up to 3000 characters" else if (tab != 0 && validateFields) descriptionError else null)
            if (tab != 0) SWTonalField(location, { location = it }, label = "Town or general area", singleLine = false, enabled = !busy, error = if (validateFields) locationError else null)
            if (tab == 2) {
                SWTonalField(starts, { starts = it; pickerError = null; pickerNote = null }, label = "Start (required; ISO 8601 with time zone)", singleLine = false, enabled = !busy,
                    error = pickerError ?: if (validateFields && starts.isBlank()) "Choose or enter a start date and time" else null)
                TextButton(enabled = !busy, onClick = {
                    chooseEventStart(context, dark, starts) { selected ->
                        if (selected.iso == null) {
                            pickerError = "This local time does not exist because the clocks change. Choose another time."
                            pickerNote = null
                        } else {
                            starts = selected.iso; pickerError = null
                            pickerNote = if (selected.ambiguous) "This time occurs twice; the first occurrence was selected. Edit the offset if needed." else null
                        }
                    }
                }) { Text("Choose date and time") }
                Text("Picker time zone: ${ZoneId.systemDefault().id}. Or enter an offset, for example 2027-06-01T18:30:00Z.", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pickerNote != null) Text(pickerNote!!, style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                SWTonalField(capacity, { capacity = it }, label = "Capacity (optional)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = false, enabled = !busy)
            }
        }
    }, confirmButton = { TextButton(enabled = !busy, onClick = {
        if (tab == 0 && (content.isBlank() || content.length > 3000 || content.contains('\u0000'))) {
            postError = true
        } else if (tab != 0 && (titleError != null || descriptionError != null || locationError != null || (tab == 1 && usernameError != null) || (tab == 2 && (starts.isBlank() || pickerError != null)))) {
            validateFields = true
        } else {
        val body = when (tab) { 0 -> JSONObject().put("content", content); 1 -> JSONObject().put("name", title).put("username", username).put("description", content).put("location_general", location); else -> JSONObject().put("title", title).put("description", content).put("location_general", location).put("starts_at", starts).also { if (capacity.isNotBlank()) it.put("max_attendance", capacity) } }; onSubmit(body)
        }
    }) { Text(if (busy) "Working…" else if (tab == 0) "Save draft" else "Publish") } }, dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } })
}

private fun String.codePointLength(): Int = codePointCount(0, length)

@Composable fun AccountEditor(account: JSONObject, busy: Boolean, saved: Boolean, onChange: () -> Unit, onSave: (JSONObject) -> Unit, onDelete: () -> Unit) {
    var name by remember(account) { mutableStateOf(account.optString("display_name")) }
    var bio by remember(account) { mutableStateOf(account.optString("bio")) }
    var location by remember(account) { mutableStateOf(account.optString("location_general")) }
    var privateAccount by remember(account) { mutableStateOf(account.optBoolean("is_private")) }
    var showLocation by remember(account) { mutableStateOf(account.optBoolean("show_location")) }
    var restrictDiscovery by remember(account) { mutableStateOf(account.optBoolean("restrict_discovery")) }
    var validateProfile by remember(account) { mutableStateOf(false) }
    val nameError = if (name.codePointLength() !in 1..100) "Display name must be 1 to 100 characters" else null
    val bioError = if (bio.codePointLength() > 1000) "Biography must be 1000 characters or fewer" else null
    val locationError = if (location.codePointLength() > 100) "General location must be 100 characters or fewer" else null
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
        SWProfileHeader(name, account.optString("username"))
        Text("Profile", style = SWType.section(), modifier = Modifier.padding(top = SWTokens.spaceMd))
        SWTonalField(name, { name = it; onChange() }, label = "Display name (required)", singleLine = false, enabled = !busy, error = if (validateProfile) nameError else null)
        SWTonalField(bio, { bio = it; onChange() }, label = "Biography", singleLine = false, enabled = !busy, error = if (validateProfile) bioError else null)
        SWTonalField(location, { location = it; onChange() }, label = "General location", singleLine = false, enabled = !busy, error = if (validateProfile) locationError else null)
        Text("Privacy", style = SWType.section(), modifier = Modifier.padding(top = SWTokens.spaceMd))
        SWInsetGroup {
            SWCheckRow("Private account", privateAccount, enabled = !busy) { privateAccount = it; onChange() }
            SWCheckRow("Show general location on profile", showLocation, enabled = !busy) { showLocation = it; onChange() }
            SWCheckRow("Hide from people discovery", restrictDiscovery, enabled = !busy) { restrictDiscovery = it; onChange() }
        }
        Button(modifier = Modifier.fillMaxWidth().heightIn(min = SWTokens.sizeControl), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer), enabled = !busy, onClick = {
            validateProfile = true
            if (nameError == null && bioError == null && locationError == null) onSave(JSONObject().put("display_name", name).put("bio", bio).put("location_general", location).put("is_private", privateAccount).put("show_location", showLocation).put("restrict_discovery", restrictDiscovery))
        }) { Text(if (busy) "Working…" else "Save profile") }
        if (saved) Text("Profile saved", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(enabled = !busy, onClick = onDelete) { Text("Delete account", color = MaterialTheme.colorScheme.error) }
    }
}
@Composable fun DeleteAccountDialog(summary: JSONObject, busy: Boolean, onDismiss: () -> Unit, onDelete: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text("Permanently delete account?") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
            Text(summary.optString("warning"))
            Text("Owned clubs: ${summary.optInt("owned_clubs")}. Organised events: ${summary.optInt("organised_events")}. Posts: ${summary.optInt("posts")}.")
            SWTonalField(password, { password = it }, label = "Password (required)", visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), singleLine = false, enabled = !busy)
            SWTonalField(confirmation, { confirmation = it }, label = "Type DELETE to confirm (required)", keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters), singleLine = false, enabled = !busy)
        }
    }, confirmButton = { TextButton(enabled = !busy && password.isNotEmpty() && confirmation == "DELETE", onClick = { onDelete(password) }) { Text(if (busy) "Working…" else "Permanently delete") } }, dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } })
}

@Composable fun PeopleList(people: List<JSONObject>, requests: List<JSONObject>, blocks: List<JSONObject>, busy: Boolean, loaded: Boolean, onRefresh: () -> Unit, onApprove: (String) -> Unit, onFollow: (String, Boolean) -> Unit, onBlock: (JSONObject) -> Unit, onUnblock: (String) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
        item {
            TextButton(enabled = !busy, onClick = onRefresh) { Text("Refresh people") }
            if (!loaded) SWContentState(if (busy) "Loading people…" else "Could not load people. Refresh to try again.", loading = busy)
            Text("Follow requests", style = SWType.section())
            if (loaded && requests.isEmpty()) SWContentState("No follow requests")
        }
        items(requests, key = { "request-" + it.getString("id") }) { person ->
            Column(Modifier.padding(vertical = SWTokens.spaceSm), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceXs)) {
                SWIdentity(person.optString("display_name"))
                TextButton(modifier = Modifier.semantics { contentDescription = "Approve follow request from ${person.optString("display_name")}" }, enabled = !busy, onClick = { onApprove(person.getString("id")) }) { Text("Approve") }
            }
        }
        item { Text("Discover people", style = SWType.section()); if (loaded && people.isEmpty()) SWContentState("No people found") }
        items(people, key = { "person-" + it.getString("id") }) { person ->
            val status = if (person.isNull("following_status")) "" else person.optString("following_status")
            SWPeopleCard(name = person.optString("display_name"), username = person.optString("username"), location = person.optString("location_general"), status = status, busy = busy,
                onFollow = { onFollow(person.getString("id"), status.isNotEmpty()) }, onBlock = { onBlock(person) })
        }
        item { Text("Blocked accounts", style = SWType.section()); if (loaded && blocks.isEmpty()) SWContentState("No blocked accounts") }
        items(blocks, key = { "block-" + it.getString("id") }) { person ->
            Column(Modifier.padding(vertical = SWTokens.spaceSm), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceXs)) {
                SWIdentity(person.optString("display_name"))
                TextButton(modifier = Modifier.semantics { contentDescription = "Unblock ${person.optString("display_name")}" }, enabled = !busy, onClick = { onUnblock(person.getString("id")) }) { Text("Unblock") }
            }
        }
    }
}

@Composable fun DraftsDialog(drafts: List<PostDraftEntity>, busy: Boolean, onDismiss: () -> Unit, onEdit: (PostDraftEntity) -> Unit, onSubmit: (PostDraftEntity) -> Unit, onDiscard: (PostDraftEntity) -> Unit) {
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text("Local post drafts") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
            Text("Stored on this device. Submit or retry while signed in. Posts are public and are not confirmed until the server responds.", style = SWType.supporting(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (drafts.isEmpty()) SWContentState("No local drafts")
            LazyColumn(Modifier.heightIn(max = SWTokens.sizeDialogListMax), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                itemsIndexed(drafts, key = { _, draft -> draft.id }) { index, draft ->
                    SWDraftRow(content = draft.content, state = draft.state, error = draft.lastError, position = index + 1, busy = busy,
                        onEdit = { onEdit(draft) }, onSubmit = { onSubmit(draft) }, onRemove = { onDiscard(draft) })
                }
            }
        }
    }, confirmButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Close") } })
}
@Composable fun EditDraftDialog(draft: PostDraftEntity, busy: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var content by remember(draft.id) { mutableStateOf(draft.content) }
    var postError by remember(draft.id) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text("Edit local draft") }, text = {
        SWTonalField(content, { content = it; postError = false }, label = "Post (required)", singleLine = false, enabled = !busy,
            error = if (postError) "Write a post of up to 3000 characters" else null)
    }, confirmButton = { TextButton(enabled = !busy, onClick = {
        if (content.isBlank() || content.length > 3000 || content.contains('\u0000')) postError = true else onSave(content)
    }) { Text(if (busy) "Working…" else "Save") } }, dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } })
}
