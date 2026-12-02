# SWOLO — development prototype

Native SwiftUI and Kotlin/Compose clients backed by a FastAPI social-community prototype. **Not production- or store-ready.** There is no workout tracker. `IMPLEMENTATION_STATUS.md` distinguishes working API slices from unfinished features; the current client changes have not been built in this environment.

## Requirements
Python 3.11, a virtual environment and internet for Python packages. Optional PostgreSQL 16 and Docker Compose. For iOS: macOS, Xcode 15+ and an iOS 16+ simulator. For Android: JDK 17, Android Studio/SDK 35 and Gradle wrapper download access. Device testing, signing and release distribution require developer accounts and devices.

## Local API (SQLite)
From the repository root:

```sh
python3 -m venv .venv
. .venv/bin/activate
pip install -r backend/requirements.txt
cd backend
cp .env.example .env
alembic upgrade head
python -m app.seed
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

The seed creates activity categories only, no fictitious users or events, and is repeatable. API documentation: `http://localhost:8000/docs`; checked-in schema: `backend/openapi.json`. Health: `/health`. Database file is `backend/swolo_dev.db`. To use PostgreSQL, set `DATABASE_URL=postgresql+psycopg://user:password@host:5432/database` before migration. Alternatively `docker compose -f infra/compose.yaml up --build` starts a **development-only** Postgres and API; this path has not been tested here. Never use the sample secret or database credentials in production. Migration versioning is provided by Alembic. SQLite is a local convenience, not a tested deployment target for scale.

## Admin
Create an account through the app/API, then (from `backend/` with the venv activated) run `python -m app.grant_staff you@example.com --role moderator`. Open `http://localhost:8000/admin` and sign in. The operator command has full database access and must not be exposed publicly. Staff can list and mark reports resolved; this logs the decision but does **not** remove content, notify users or implement appeals. The UI is incomplete and requires MFA, stronger RBAC and hardened deployment before real operation.

## Browser-based mobile testing

For a **disposable, fake-data-only** Appetize backend and GitHub Codespaces setup, see [`docs/appetize-testing.md`](docs/appetize-testing.md). It uses a temporary capability URL and public forwarded port, not production security; anyone with the complete URL can use the prototype. The previous Arena preview address failed externally and should not be used. Native Appetize sessions and Codespaces forwarding remain unverified.

## Event registrations (development only)

The server controls capacity and returns confirmed or waitlisted status; offline registration is not supported. **My registrations** in the Account screen lists the caller's active registrations and allows cancellation even when the event is no longer visible. Details of inaccessible events are redacted. The list is paginated in groups of 100 and requires a connection; if a cancellation response is lost, refresh to check server state. The native screens on this branch are uncompiled and untested.

On cancellation or account deletion the server promotes the earliest currently eligible waitlisted member while holding the event lock. It skips people blocked by or blocking the organiser or club owner, suspended/deleted accounts and inactive club members; it does not promote for closed registrations or paid events. Skipped entries remain waitlisted; eligibility changes do not automatically trigger promotion. PostgreSQL block/membership changes and promotion are not yet tested or serialized as a single policy; do not treat this prototype as production booking infrastructure.

## Account and data deletion (development only)

The Account screen in both native source projects and `/delete-account` on the API offer password reauthentication, a review and an explicit `DELETE` confirmation. The current implementation immediately hard-deletes the account and relational dependants. **Clubs owned by the account and events organised by it or belonging to those clubs are removed, including other members’ memberships, registrations, and associated club/event contributions.** Before deletion, an owner can offer a club to an active member using **Offer club ownership** in the club list; the member must explicitly accept under Account → **Club ownership offers**. The owner can cancel and the recipient can decline. Only an accepted transfer changes the owner; a pending offer does not protect the club. Both native handover interfaces are source-only and unverified. The interface reports counts of owned clubs, organised events and posts; it does not enumerate every affected person or item. Waitlisted users on surviving events are promoted where a confirmed place is freed.

The handover transfers club ownership and the owner role only. **It does not transfer event organiser identity or the departing user's posts/comments.** Events organised by the departing user (including club events) and their dependent registrations and contributions are still deleted; other independent members' content on the surviving club remains. Transferring a club is optional and never required to delete an account. Offers are online-only, limited to active unblocked members, and require a fresh confirmation; a stale or blocked offer cannot be accepted. Candidate selection is paged in groups of 100; the pending-offer list currently returns at most 100. No expiration or push notification is implemented. SQLite handover and deletion tests pass; PostgreSQL and native journeys remain unverified.

This prototype fails closed if it finds referenced media, credentials or payment records rather than falsely claiming their cleanup. Backups, object storage, legal holds, payment retention, distributed deletion and restore reconciliation are **not implemented**. A successful response only describes the live relational database; this flow is not ready for production or a compliance claim. Existing tokens stop working because the account is removed, but general session revocation for sign-out is not implemented. Do not expose this development service to real users.

Database-backed peer-address fixed-window limits protect login, registration and deletion; they are not comprehensive abuse controls. The direct peer address is used. Behind a proxy it may identify the proxy for every client, and blindly trusting forwarded headers is unsafe. Configure a verified proxy/client-IP policy, distributed controls, monitoring and HTTPS before deployment. Limits store a keyed hash rather than raw IP and expire eligible buckets during later requests.

## iOS
Open `ios/SWOLO.xcodeproj` in Xcode and run the `SWOLO` scheme on an iOS simulator. Command line:

```sh
cd ios
xcodebuild -project SWOLO.xcodeproj -scheme SWOLO -sdk iphonesimulator -configuration Debug CODE_SIGNING_ALLOWED=NO build
```

The default API address is `http://localhost:8000` for a simulator running on the same Mac. Enter an appropriate reachable HTTPS API address for a device; App Transport Security only permits local-network HTTP for development. Token is held in memory, not persisted; signing out clears it. The Appetize iOS simulator target built in hosted CI after explicitly setting supported platforms; no simulator or device journey has been tested. For Appetize, download the `SWOLO-iOS` artifact from [the successful run](https://github.com/FredTheFork/SWOLO/actions/runs/46894976633), unzip the outer GitHub artifact, and upload the inner `SWOLO-iOS-simulator.zip`.

## Android
Open `android/` in Android Studio, install SDK 35 and run the `app` configuration on an emulator, or:

```sh
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

On success the usual debug APK path is `android/app/build/outputs/apk/debug/app-debug.apk` (no APK was produced here). The Android emulator reaches a backend on the host using the default `http://10.0.2.2:8000`. Debug builds permit cleartext HTTP for local development; release builds require HTTPS. The address can be changed at sign-in. Token is memory-only. The project has not been built or emulator-tested here.

## Offline text-draft prototype

Both native source projects now save text posts locally (iOS SQLite; Android Room). After signing in, open **Local post drafts / Local drafts**, edit unsent drafts, and explicitly submit or retry. Posts are public in this first slice. A draft is not shown as published until the server returns a post ID; after a lost response, retrying preserves the same UUID and payload. `sending` after an interruption means the outcome is unknown. A 409, 410 or 422 is shown as a conflict; do not create a new draft until the original outcome has been reconciled. Removing a local copy does not remove a possibly published server post.

Drafts are scoped by the signed-in user ID and the exact API address (less a trailing slash). Tokens remain memory-only. If the process is killed, an online sign-in to the same account and API address is required before drafts can be accessed; there is no offline sign-in. **Sign out and remove local drafts** clears the current scope; **Sign in again, keep local drafts** preserves them for reauthentication on this device. Account deletion attempts to clear local drafts after server confirmation. iOS excludes the draft database from backup and uses file protection; Android disables app backup. Android storage is app-private, not separately Keystore-encrypted. Neither implementation has been compiled or device-tested here.

This is **manual, foreground-only text posting**, not full offline-first sync: no automatic retry, WorkManager, BGTaskScheduler, persistent credentials, cached feed, media, messages or offline RSVP is implemented. The server retains successful UUID idempotency records until account deletion; requests without the header are not idempotent. Database growth, abuse limits, expiry/migration policy and PostgreSQL concurrency require production work. API contract: `/docs`, `POST /v1/posts`, optional `Idempotency-Key` UUID.

## Tests

```sh
cd backend
../.venv/bin/python -m pytest -q
```

These are isolated SQLite integration tests; they do not prove production safety, Postgres concurrency or device/offline behavior. An Android instrumented Room test is provided: `cd android && ./gradlew :app:connectedDebugAndroidTest` with an emulator/device; it has not been run here. No iOS test target is present. Earlier hosted CI passed backend and iOS compilation but Android failed during SDK setup; a proposed workflow change to use the hosted SDK remains unverified. See `IMPLEMENTATION_STATUS.md`.
