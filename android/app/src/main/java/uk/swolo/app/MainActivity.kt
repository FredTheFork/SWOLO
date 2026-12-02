package uk.swolo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { SWTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() } } } }
}
class ApiHttpException(val status: Int, message: String) : IllegalStateException(message)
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
                val message = if (response.code in listOf(502, 503, 504)) "Server unavailable (HTTP ${response.code}). Check the API address and that the test server is running. Appetize needs a reachable HTTPS address." else runCatching { JSONObject(raw).optString("detail") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Request failed (${response.code})"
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
        posts = (api.request("/v1/posts") as JSONArray).toList()
        clubs = (api.request("/v1/clubs") as JSONArray).toList()
        events = (api.request("/v1/events") as JSONArray).toList()
        communityLoaded = true
    }
    fun run(action: suspend () -> Unit) { scope.launch { activeRequests++; busy = true; error = ""; try { action() } catch (e: Exception) { error = e.message ?: "Request failed" } finally { activeRequests--; busy = activeRequests > 0 } } }
    if (error.isNotEmpty()) AlertDialog(onDismissRequest = { error = "" }, title = { Text("Notice") }, text = { Text(error) }, confirmButton = { TextButton(onClick = { error = "" }) { Text("OK") } })
    if (token.isEmpty()) {
        var base by remember { mutableStateOf(api.base) }; var email by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }
        var username by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var register by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().verticalScroll(rememberScrollState()).padding(SWTokens.spaceXl), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceMd)) {
            Spacer(Modifier.height(SWTokens.spaceXl))
            Text("SWOLO", style = MaterialTheme.typography.headlineLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Text("Connect with your fitness community", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SWTokens.spaceMd))
            OutlinedTextField(base, { base = it }, label = { Text("API address") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true)
            OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true)
            OutlinedTextField(password, { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (register) {
                OutlinedTextField(username, { username = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it }, label = { Text("Display name") }, modifier = Modifier.fillMaxWidth())
            }
            Button(modifier = Modifier.fillMaxWidth().heightIn(min = SWTokens.sizeControl), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer), enabled = !busy, onClick = { run {
                api.base = base
                val body = JSONObject().put("email", email).put("password", password)
                if (register) body.put("username", username).put("display_name", name)
                val response = api.request(if (register) "/v1/auth/register" else "/v1/auth/login", "POST", body) as JSONObject
                api.accountId = response.getJSONObject("user").getString("id"); check(api.accountId.isNotBlank()) { "Invalid sign-in response" }; api.token = response.getString("access_token"); token = api.token; refresh()
            } }) { Text(if (register) "Create account" else "Sign in") }
            TextButton(onClick = { register = !register }) { Text(if (register) "Already have an account? Sign in" else "Create an account") }
            if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Loading…", style = MaterialTheme.typography.bodySmall) }
            Text("Development preview. Use only a trusted backend; production requires HTTPS.", style = MaterialTheme.typography.bodySmall)
        }
    } else {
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
        var acceptingOffer by remember { mutableStateOf<JSONObject?>(null) }
        var registrationsOpen by remember { mutableStateOf(false) }
        var registrations by remember { mutableStateOf(emptyList<JSONObject>()) }
        var registrationOffset by remember { mutableIntStateOf(0) }
        var cancellingRegistration by remember { mutableStateOf<JSONObject?>(null) }
        suspend fun reloadRegistrations() { registrations = (api.request("/v1/me/registrations?offset=$registrationOffset") as JSONArray).toList() }
        suspend fun reloadOffers() { ownershipOffers = (api.request("/v1/me/ownership-offers") as JSONArray).toList() }

        suspend fun reloadNotifications() {
            notifications = (api.request("/v1/notifications") as JSONArray).toList()
            notificationsLoaded = true
        }
        suspend fun reloadPeople() {
            people = (api.request("/v1/people") as JSONArray).toList()
            requests = (api.request("/v1/follow-requests") as JSONArray).toList()
            blocks = (api.request("/v1/blocks") as JSONArray).toList()
            peopleLoaded = true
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
                            onClick = { tab = index; if (index == 3) run { reloadPeople() }; if (index == 4) run { profile = api.request("/v1/me") as JSONObject } },
                            icon = { Icon(icons[index], contentDescription = null) }, label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer, selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer))
                    }
                }
            }
        ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = SWTokens.spaceLg)) {
            Row(Modifier.fillMaxWidth().padding(vertical = SWTokens.spaceSm), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(listOf("Community", "Clubs", "Events", "People", "Account", "Notifications")[tab], style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.weight(1f))
                if (tab != 5) IconButton(enabled = !busy, onClick = { notificationsReturnTab = tab; tab = 5; run { reloadNotifications() } }) {
                    Icon(Icons.Outlined.Notifications, contentDescription = "Notifications")
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (tab < 3) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                Button(colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer), onClick = { creating = true }, enabled = !busy) { Text("Create") }
                if (tab == 0) TextButton(enabled = !busy, onClick = { run { reloadDrafts(); draftsOpen = true } }) { Text("Local drafts") }
                TextButton(onClick = { run { refresh() } }, enabled = !busy) { Text("Refresh") }
            }
            val values = when (tab) { 0 -> posts; 1 -> clubs; else -> events }
            if (!communityLoaded) Text(if (busy) "Loading…" else "Could not load. Use Refresh to try again.", modifier = Modifier.padding(SWTokens.spaceMd), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else if (values.isEmpty()) Text(listOf("No posts yet. Start the conversation.", "No clubs yet.", "No events yet.")[tab], modifier = Modifier.padding(SWTokens.spaceMd), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                items(values, key = { it.getString("id") }) { item ->
                    SWCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(SWTokens.spaceLg), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                        when (tab) {
                            0 -> { SWIdentity(item.optJSONObject("author")?.optString("display_name") ?: "Member"); Text(item.optString("content")); Text("${item.optInt("likes")} likes"); TextButton(onClick = { run { api.request("/v1/posts/${item.getString("id")}/like", "POST"); refresh() } }, enabled = !busy) { Text("Like") } }
                            1 -> { Text(item.optString("name"), style = MaterialTheme.typography.titleMedium); Text(item.optString("description")); Text(item.optString("location_general")); if (!item.isNull("membership")) { val role = item.optString("membership"); SWStatus("Member · $role"); if (role == "owner" || role == "admin") TextButton(enabled = !busy, onClick = { run { clubRequests = (api.request("/v1/clubs/${item.getString("id")}/requests") as JSONArray).toList(); selectedClub = item } }) { Text("Membership requests") }; if (role == "owner") TextButton(enabled = !busy, onClick = { run { transferOffset = 0; transferMembers = (api.request("/v1/clubs/${item.getString("id")}/members?offset=0") as JSONArray).toList(); transferClub = item } }) { Text("Offer club ownership") } } else if (item.optString("membership_status") == "pending") SWStatus("Membership request pending") else TextButton(onClick = { run { val result = api.request("/v1/clubs/${item.getString("id")}/join", "POST") as JSONObject; refresh(); if (result.optString("status") == "pending") error = "Request submitted; an administrator must approve it." } }, enabled = !busy) { Text("Join / request") } }
                            else -> { Text(item.optString("title"), style = MaterialTheme.typography.titleMedium); Text(item.optString("description")); Text("${item.optString("starts_at")} · ${item.optString("location_general")}"); Text("${item.optInt("confirmed_count")} confirmed"); val status = if (item.isNull("registration")) "" else item.optString("registration"); if (status.isNotEmpty() && status != "cancelled") { Text(status); TextButton(onClick = { cancellingRegistration = JSONObject().put("event_id", item.getString("id")) }, enabled = !busy) { Text("Cancel registration") } } else TextButton(onClick = { run { api.request("/v1/events/${item.getString("id")}/register", "POST"); refresh() } }, enabled = !busy) { Text("Register") } }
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
                profile?.let { account -> AccountEditor(account = account, busy = busy, onSave = { body -> run { profile = api.request("/v1/me", "PUT", body) as JSONObject } }, onDelete = { run { deletionSummary = api.request("/v1/me/deletion-summary") as JSONObject } }) } ?: if (busy) Text("Loading profile…") else TextButton(onClick = { run { profile = api.request("/v1/me") as JSONObject } }) { Text("Retry loading profile") }
                Text("Account", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = SWTokens.spaceLg))
                TextButton(enabled = !busy, onClick = { run { reloadOffers(); offersOpen = true } }) { Text("Club ownership offers") }
                TextButton(enabled = !busy, onClick = { run { registrationOffset = 0; reloadRegistrations(); registrationsOpen = true } }) { Text("My registrations") }
                TextButton(enabled = !busy, onClick = { confirmLogout = true }) { Text("Sign out") }
              }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                    item { TextButton(onClick = { tab = notificationsReturnTab }) { Text("Back") }; TextButton(enabled = !busy, onClick = { run { reloadNotifications() } }) { Text("Refresh notifications") }; if (!notificationsLoaded) Text(if (busy) "Loading notifications…" else "Could not load notifications. Refresh to try again.") else if (notifications.isEmpty()) Text("No notifications") }
                    items(notifications, key = { it.getString("id") }) { item -> SWCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(SWTokens.spaceMd)) {
                        Text(item.optString("title"), style = MaterialTheme.typography.titleMedium); Text(item.optString("body")); Text(item.optString("created_at"))
                        if (!item.optBoolean("is_read")) TextButton(enabled = !busy, onClick = { run { api.request("/v1/notifications/${item.getString("id")}/read", "POST"); reloadNotifications() } }) { Text("Mark as read") }
                    } } }
                }
            }
        }
        }
        transferClub?.let { club -> AlertDialog(onDismissRequest = { transferClub = null }, title = { Text("Offer ownership of ${club.optString("name")}") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Choose an active member. They must accept before ownership changes. Events keep their organisers; deleting an organiser can still remove their events.")
                Row {
                    if (transferOffset > 0) TextButton(enabled = !busy, onClick = { run { transferOffset -= 100; transferMembers = (api.request("/v1/clubs/${club.getString("id")}/members?offset=$transferOffset") as JSONArray).toList() } }) { Text("Previous members") }
                    TextButton(enabled = !busy && transferOffset < 100000, onClick = { run { transferOffset += 100; transferMembers = (api.request("/v1/clubs/${club.getString("id")}/members?offset=$transferOffset") as JSONArray).toList() } }) { Text("Next members") }
                }
                transferMembers.filter { it.optString("id") != api.accountId }.forEach { person ->
                    TextButton(enabled = !busy, onClick = { offerCandidate = person }) { Text("${person.optString("display_name")} (@${person.optString("username")})") }
                }
            }
        }, confirmButton = { TextButton(onClick = { transferClub = null }) { Text("Close") } }) }
        offerCandidate?.let { person -> AlertDialog(onDismissRequest = { offerCandidate = null }, title = { Text("Send ownership offer?") }, text = { Text("Offer ownership to ${person.optString("display_name")}? You remain owner until they accept.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run {
            val clubId = checkNotNull(transferClub).getString("id")
            api.request("/v1/clubs/$clubId/ownership-offers", "POST", JSONObject().put("candidate_id", person.getString("id")))
            offerCandidate = null; transferClub = null
        } }) { Text("Send offer") } }, dismissButton = { TextButton(onClick = { offerCandidate = null }) { Text("Cancel") } }) }
        if (offersOpen) AlertDialog(onDismissRequest = { offersOpen = false }, title = { Text("Club ownership offers") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Offers need an online decision. Ownership does not transfer event organisers or prevent all deletion of content.")
                if (ownershipOffers.isEmpty()) Text("No pending offers")
                ownershipOffers.forEach { offer ->
                    Text(offer.optString("club_name"), style = MaterialTheme.typography.titleMedium)
                    if (offer.optString("candidate_id") == api.accountId) {
                        Text("You have been invited to become owner.")
                        Row { TextButton(enabled = !busy, onClick = { acceptingOffer = offer }) { Text("Review and accept") }; TextButton(enabled = !busy, onClick = { run { api.request("/v1/ownership-offers/${offer.getString("id")}/decline", "POST"); reloadOffers() } }) { Text("Decline") } }
                    } else {
                        Text("Waiting for the invited member to decide.")
                        TextButton(enabled = !busy, onClick = { run { api.request("/v1/ownership-offers/${offer.getString("id")}/cancel", "POST"); reloadOffers() } }) { Text("Cancel offer") }
                    }
                }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = { run { reloadOffers() } }) { Text("Refresh") } }, dismissButton = { TextButton(onClick = { offersOpen = false }) { Text("Close") } })
        acceptingOffer?.let { offer -> AlertDialog(onDismissRequest = { acceptingOffer = null }, title = { Text("Accept ownership?") }, text = { Text("Accept ownership of ${offer.optString("club_name")}? You will be responsible for managing this club.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run {
            api.request("/v1/ownership-offers/${offer.getString("id")}/accept", "POST"); acceptingOffer = null; reloadOffers(); refresh()
        } }) { Text("Accept ownership") } }, dismissButton = { TextButton(onClick = { acceptingOffer = null }) { Text("Cancel") } }) }
        if (registrationsOpen) AlertDialog(onDismissRequest = { registrationsOpen = false }, title = { Text("My registrations") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Online server status. Some event details may be unavailable. If a request loses its connection, refresh before trying again.")
                Row {
                    if (registrationOffset > 0) TextButton(enabled = !busy, onClick = { run { registrationOffset -= 100; reloadRegistrations() } }) { Text("Previous") }
                    TextButton(enabled = !busy && registrationOffset < 100000, onClick = { run { registrationOffset += 100; reloadRegistrations() } }) { Text("Next") }
                }
                if (registrations.isEmpty()) Text("No registrations on this page")
                registrations.forEach { registration ->
                    Text(registration.optString("title"), style = MaterialTheme.typography.titleMedium)
                    if (!registration.isNull("starts_at")) Text(registration.optString("starts_at"))
                    Text(registration.optString("status"))
                    TextButton(enabled = !busy, onClick = { cancellingRegistration = registration }) { Text("Cancel registration") }
                }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = { run { reloadRegistrations() } }) { Text("Refresh") } }, dismissButton = { TextButton(onClick = { registrationsOpen = false }) { Text("Close") } })
        cancellingRegistration?.let { registration -> AlertDialog(onDismissRequest = { cancellingRegistration = null }, title = { Text("Cancel registration?") }, text = { Text("A confirmed place may be offered to someone on the waitlist.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run {
            api.request("/v1/events/${registration.getString("event_id")}/registration", "DELETE"); cancellingRegistration = null; reloadRegistrations(); refresh()
        } }) { Text("Cancel registration") } }, dismissButton = { TextButton(onClick = { cancellingRegistration = null }) { Text("Keep registration") } }) }
        selectedClub?.let { club -> AlertDialog(onDismissRequest = { selectedClub = null }, title = { Text("Membership requests") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (clubRequests.isEmpty()) Text("No membership requests")
                clubRequests.forEach { person -> Row { Text(person.optString("display_name"), Modifier.weight(1f)); TextButton(enabled = !busy, onClick = { run {
                    val clubID = club.getString("id"); api.request("/v1/clubs/$clubID/members/${person.getString("id")}/approve", "POST"); clubRequests = (api.request("/v1/clubs/$clubID/requests") as JSONArray).toList(); refresh()
                } }) { Text("Approve") } } }
            }
        }, confirmButton = { TextButton(onClick = { selectedClub = null }) { Text("Close") } }) }
        pendingBlock?.let { person -> AlertDialog(onDismissRequest = { pendingBlock = null }, title = { Text("Block ${person.optString("display_name")}?") }, text = { Text("Both follow relationships will be removed.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run { api.request("/v1/people/${person.getString("id")}/block", "POST"); pendingBlock = null; reloadPeople(); refresh() } }) { Text("Block") } }, dismissButton = { TextButton(onClick = { pendingBlock = null }) { Text("Cancel") } }) }
        deletionSummary?.let { summary -> DeleteAccountDialog(summary = summary, busy = busy, onDismiss = { deletionSummary = null }, onDelete = { password -> run {
            api.request("/v1/me/delete", "POST", JSONObject().put("password", password).put("confirmation", "DELETE"))
            deletionSummary = null; profile = null; logout()
        } }) }
        if (confirmLogout) AlertDialog(onDismissRequest = { confirmLogout = false }, title = { Text("Sign out or sign in again?") }, text = { Text("Keeping drafts leaves them on this device for this account and server. An attempted post may already have been published.") }, confirmButton = { Column {
            TextButton(enabled = !busy, onClick = { run { confirmLogout = false; logout(keepDrafts = true) } }) { Text("Sign in again, keep local drafts") }
            TextButton(enabled = !busy, onClick = { run { confirmLogout = false; logout() } }) { Text("Sign out and remove local drafts") }
        } }, dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancel") } })
        if (draftsOpen) DraftsDialog(drafts = drafts, busy = busy, onDismiss = { draftsOpen = false }, onEdit = { editingDraft = it }, onSubmit = { draft -> run { submitDraft(draft) } }, onDiscard = { discardingDraft = it })
        editingDraft?.let { draft -> EditDraftDialog(draft = draft, busy = busy, onDismiss = { editingDraft = null }, onSave = { content -> run {
            require(content.isNotBlank() && content.length <= 3000 && !content.contains('\u0000')) { "Write a post of up to 3000 characters" }
            check(draftDao.edit(api.draftScope(), draft.id, content) == 1) { "Only unsent drafts can be edited" }; editingDraft = null; reloadDrafts()
        } }) }
        discardingDraft?.let { draft -> AlertDialog(onDismissRequest = { discardingDraft = null }, title = { Text("Remove local copy?") }, text = { Text("An attempted post may already have been published and will not be deleted from the server.") }, confirmButton = { TextButton(enabled = !busy, onClick = { run { draftDao.remove(api.draftScope(), draft.id); discardingDraft = null; reloadDrafts() } }) { Text("Remove local copy") } }, dismissButton = { TextButton(onClick = { discardingDraft = null }) { Text("Cancel") } }) }
        if (creating) CreateDialog(tab = tab, busy = busy, onDismiss = { creating = false }, onSubmit = { body -> run {
            if (tab == 0) {
                val content = body.optString("content"); require(content.isNotBlank() && content.length <= 3000 && !content.contains('\u0000')) { "Write a post of up to 3000 characters" }
                draftDao.insert(PostDraftEntity(id = UUID.randomUUID().toString(), scope = api.draftScope(), content = content)); creating = false; reloadDrafts(); draftsOpen = true
            } else { api.request(listOf("/v1/posts", "/v1/clubs", "/v1/events")[tab], "POST", body); creating = false; refresh() }
        } })
    }
}
@Composable fun CreateDialog(tab: Int, busy: Boolean, onDismiss: () -> Unit, onSubmit: (JSONObject) -> Unit) {
    var title by remember { mutableStateOf("") }; var content by remember { mutableStateOf("") }; var username by remember { mutableStateOf("") }; var location by remember { mutableStateOf("") }; var starts by remember { mutableStateOf("") }; var capacity by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(listOf("New post", "New club", "New event")[tab]) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
            if (tab == 0) Text("This is a local draft. Nothing is published until you submit it from Local drafts.")
            if (tab != 0) OutlinedTextField(title, { title = it }, label = { Text("Title") })
            if (tab == 1) OutlinedTextField(username, { username = it }, label = { Text("Username: lowercase and underscores") })
            OutlinedTextField(content, { content = it }, label = { Text(if (tab == 0) "Your post" else "Description") })
            if (tab != 0) OutlinedTextField(location, { location = it }, label = { Text("Town or general area") })
            if (tab == 2) { OutlinedTextField(starts, { starts = it }, label = { Text("Start (ISO 8601, e.g. 2027-06-01T18:30:00Z)") }); OutlinedTextField(capacity, { capacity = it }, label = { Text("Capacity (optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
        }
    }, confirmButton = { TextButton(enabled = !busy, onClick = {
        val body = when (tab) { 0 -> JSONObject().put("content", content); 1 -> JSONObject().put("name", title).put("username", username).put("description", content).put("location_general", location); else -> JSONObject().put("title", title).put("description", content).put("location_general", location).put("starts_at", starts).also { if (capacity.isNotBlank()) it.put("max_attendance", capacity) } }; onSubmit(body)
    }) { Text(if (tab == 0) "Save draft" else "Publish") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable fun AccountEditor(account: JSONObject, busy: Boolean, onSave: (JSONObject) -> Unit, onDelete: () -> Unit) {
    var name by remember(account) { mutableStateOf(account.optString("display_name")) }
    var bio by remember(account) { mutableStateOf(account.optString("bio")) }
    var location by remember(account) { mutableStateOf(account.optString("location_general")) }
    var privateAccount by remember(account) { mutableStateOf(account.optBoolean("is_private")) }
    var showLocation by remember(account) { mutableStateOf(account.optBoolean("show_location")) }
    var restrictDiscovery by remember(account) { mutableStateOf(account.optBoolean("restrict_discovery")) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
        SWIdentity(name)
        Text("Profile", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = SWTokens.spaceMd))
        OutlinedTextField(name, { name = it }, label = { Text("Display name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(bio, { bio = it }, label = { Text("Biography") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(location, { location = it }, label = { Text("General location") }, modifier = Modifier.fillMaxWidth())
        SWCheckRow("Private account", privateAccount) { privateAccount = it }
        SWCheckRow("Show general location on profile", showLocation) { showLocation = it }
        SWCheckRow("Hide from people discovery", restrictDiscovery) { restrictDiscovery = it }
        Button(enabled = !busy, onClick = { onSave(JSONObject().put("display_name", name).put("bio", bio).put("location_general", location).put("is_private", privateAccount).put("show_location", showLocation).put("restrict_discovery", restrictDiscovery)) }) { Text("Save profile") }
        TextButton(enabled = !busy, onClick = onDelete) { Text("Delete account", color = MaterialTheme.colorScheme.error) }
    }
}
@Composable fun DeleteAccountDialog(summary: JSONObject, busy: Boolean, onDismiss: () -> Unit, onDelete: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Permanently delete account?") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
            Text(summary.optString("warning"))
            Text("Owned clubs: ${summary.optInt("owned_clubs")}. Organised events: ${summary.optInt("organised_events")}. Posts: ${summary.optInt("posts")}.")
            OutlinedTextField(password, { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Type DELETE to confirm") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
        }
    }, confirmButton = { TextButton(enabled = !busy && password.isNotEmpty() && confirmation == "DELETE", onClick = { onDelete(password) }) { Text("Permanently delete") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable fun PeopleList(people: List<JSONObject>, requests: List<JSONObject>, blocks: List<JSONObject>, busy: Boolean, loaded: Boolean, onRefresh: () -> Unit, onApprove: (String) -> Unit, onFollow: (String, Boolean) -> Unit, onBlock: (JSONObject) -> Unit, onUnblock: (String) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
        item { TextButton(enabled = !busy, onClick = onRefresh) { Text("Refresh people") }; if (!loaded) Text(if (busy) "Loading people…" else "Could not load people. Refresh to try again."); Text("Follow requests", style = MaterialTheme.typography.titleLarge); if (loaded && requests.isEmpty()) Text("No follow requests") }
        items(requests, key = { "request-" + it.getString("id") }) { person -> Row { Text(person.optString("display_name"), Modifier.weight(1f)); TextButton(enabled = !busy, onClick = { onApprove(person.getString("id")) }) { Text("Approve") } } }
        item { Text("Discover people", style = MaterialTheme.typography.titleLarge); if (loaded && people.isEmpty()) Text("No people found") }
        items(people, key = { "person-" + it.getString("id") }) { person ->
            SWCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(SWTokens.spaceMd)) {
                SWIdentity(person.optString("display_name")); Text("@${person.optString("username")}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (person.optString("location_general").isNotEmpty()) Text(person.optString("location_general"))
                val status = if (person.isNull("following_status")) "" else person.optString("following_status")
                Row { TextButton(enabled = !busy, onClick = { onFollow(person.getString("id"), status.isNotEmpty()) }) { Text(if (status.isEmpty()) "Follow" else if (status == "pending") "Cancel request" else "Unfollow") }; TextButton(enabled = !busy, onClick = { onBlock(person) }) { Text("Block") } }
            } }
        }
        item { Text("Blocked accounts", style = MaterialTheme.typography.titleLarge); if (loaded && blocks.isEmpty()) Text("No blocked accounts") }
        items(blocks, key = { "block-" + it.getString("id") }) { person -> Row { Text(person.optString("display_name"), Modifier.weight(1f)); TextButton(enabled = !busy, onClick = { onUnblock(person.getString("id")) }) { Text("Unblock") } } }
    }
}

@Composable fun DraftsDialog(drafts: List<PostDraftEntity>, busy: Boolean, onDismiss: () -> Unit, onEdit: (PostDraftEntity) -> Unit, onSubmit: (PostDraftEntity) -> Unit, onDiscard: (PostDraftEntity) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Local post drafts") }, text = {
        Column {
            Text("Stored on this device. Submit or retry while signed in. Posts are public and are not confirmed until the server responds.", style = MaterialTheme.typography.bodySmall)
            if (drafts.isEmpty()) Text("No local drafts")
            LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(SWTokens.spaceSm)) {
                items(drafts, key = { it.id }) { draft -> SWCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(SWTokens.spaceSm)) {
                    Text(draft.content)
                    SWStatus(when (draft.state) { "confirmed" -> "Published · server confirmed"; "draft" -> "Local draft · not sent"; "sending" -> "Submission outcome unknown · retry safely"; "conflict" -> "Needs attention · cannot retry this operation"; else -> "Not confirmed · retry safely" })
                    if (draft.lastError.isNotEmpty()) Text(draft.lastError, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        if (draft.state == "draft") TextButton(enabled = !busy, onClick = { onEdit(draft) }) { Text("Edit") }
                        if (draft.state != "confirmed" && draft.state != "conflict") TextButton(enabled = !busy, onClick = { onSubmit(draft) }) { Text(if (draft.state == "draft") "Submit" else "Retry") }
                        TextButton(enabled = !busy, onClick = { onDiscard(draft) }) { Text("Remove local copy") }
                    }
                } } }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}
@Composable fun EditDraftDialog(draft: PostDraftEntity, busy: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var content by remember(draft.id) { mutableStateOf(draft.content) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Edit local draft") }, text = { OutlinedTextField(content, { content = it }, label = { Text("Post") }) }, confirmButton = { TextButton(enabled = !busy, onClick = { onSave(content) }) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
