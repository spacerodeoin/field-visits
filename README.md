# Field Visits

Offline-first Android app for a field agent who visits small shops all day, often with no signal.
Log a visit, see today's visits, and trust that nothing is lost when the network drops.

**Demo:** [docs/demo.mp4](docs/demo.mp4) (about 60 seconds: go offline, log two visits with a photo, kill the app, reopen, regain signal, watch both sync).

<p align="center">
  <img src="docs/screenshot-offline.png" alt="No signal: both visits are saved locally and show 'Sync failed · will retry'" width="300">
  &nbsp;&nbsp;
  <img src="docs/screenshot-today.png" alt="Signal back: both visits show Synced" width="300">
</p>
<p align="center"><sub>Left: no signal, visits are safe on the phone and retrying. Right: signal is back, everything synced.</sub></p>

<p align="center">
  <img src="docs/screenshot-rejected.png" alt="One visit synced; another permanently rejected by the server and flagged in red, not retried" width="300">
</p>
<p align="center"><sub>A permanent server rejection is flagged with its reason and not retried; other visits sync normally.</sub></p>

## What it does

- **Today's visits**: list of today's visits, each with a badge: `Waiting to sync`, `Sync failed (try N) · will retry`, `Synced`, or `Rejected: <reason>`. A summary line shows how many are waiting or rejected, plus a `Sync now` button.
- **Log a visit**: shop name, outcome (Sale / Follow-up / Not interested / Shop closed), optional note, optional shop-front photo.
- **Saved on the phone**: every visit is written to a Room (SQLite) database *before* anything touches the network, so it survives app restarts, process death and reboots.
- **Syncs to a fake endpoint** and retries on failure until the server accepts it.

A "Simulate no signal" switch on the Today screen makes the fake server unreachable so you can see the offline behaviour without leaving your desk. The switch is remembered across restarts.

## How sync works

```
Log visit ──► Room (state = PENDING) ──► WorkManager "visit-sync"
                                              │  needs network, exponential backoff
                                              ▼
                                         SyncEngine.syncPending()
                                              │  for each un-synced visit, oldest first
                                              ▼
                                  VisitApi.submit(visit)   (FakeVisitApi)
                                   ├─ ok    → SYNCED  (+ syncedAt)
                                   ├─ throws (no signal, timeout, 5xx, 408, 429)
                                   │     → FAILED (+ attempts++, lastError) → worker returns retry()
                                   └─ throws PermanentSyncException (other 4xx)
                                         → REJECTED (+ reason), never retried, doesn't trigger retry()
```

Decisions worth knowing about:

- **Local DB is the source of truth.** The UI only reads from Room; sync state is just a column. Nothing is "in memory only".
- **Idempotent by client-generated id.** Each visit gets a UUID on the phone and that id is the idempotency key. If the server stored a visit but the response was lost, the retry sends the same id and the server dedupes (the fake server does this, and a test proves it). So retries can never create duplicates.
- **WorkManager owns *when* to retry**: only with a connection, exponential backoff (10 s base), survives process death and reboot. `SyncEngine` owns *what* to send and has no scheduling logic, which keeps it trivially testable.
- **Retryable vs permanent.** `VisitApi.submit` throws; any exception is treated as transient (retry with backoff) *except* `PermanentSyncException`, which a real HTTP client would throw for a 4xx other than 408/429. Permanent rejections are stored as `REJECTED` with the server's reason, shown in red, excluded from future syncs, and don't keep WorkManager retrying. Without this, one bad payload would be re-sent forever and burn battery for nothing.
- **One failure doesn't block the others.** A bad visit is marked `FAILED` or `REJECTED` and the engine moves on.
- **No double sends.** `SyncEngine` serializes runs with a mutex, so a `Sync now` tap overlapping a background run can't submit the same visit twice.
- **Saving a visit or tapping `Sync now` replaces any queued sync** so it tries immediately and resets the backoff. The app also requests a sync on every launch to flush anything left over from last time.

## Project layout

```
app/src/main/java/com/example/fieldvisits/
  data/   Visit entity, VisitDao (Room), VisitRepository
  sync/   VisitApi + FakeVisitApi, SyncEngine, SyncScheduler (WorkManager)
  ui/     Compose screens (Today, Log visit), view models, navigation
app/src/test/.../sync/SyncEngineTest.kt   sync + retry unit tests
```

Stack: Kotlin, Jetpack Compose (Material 3), Room, WorkManager, Coil. Hand-rolled DI (`AppContainer`) because the app is too small to justify a framework. minSdk 26.

## Run it

Requires JDK 17 and the Android SDK (compileSdk 35).

```bash
./gradlew :app:installDebug      # with an emulator or device connected
./gradlew :app:testDebugUnitTest # sync + retry tests (plain JVM, no emulator, ~seconds)
```

Or open the project in Android Studio.

## Tests

`SyncEngineTest` covers the sync and retry logic against an in-memory DAO and the fake API:

- success marks a visit synced with a timestamp
- an offline failure keeps the visit, stores the error and increments the attempt count
- a failed visit is retried and succeeds once signal returns
- one failing visit doesn't block the rest
- a permanent rejection is recorded as `REJECTED` and is not reported as retryable
- rejected visits are never sent again, even if the server would now accept them
- a rejected visit doesn't block successes or transient retries on other visits
- the fake server rejects an oversized shop name permanently, but reports "no signal" first when offline
- already-synced visits are never re-sent
- a lost response followed by a retry leaves exactly one copy on the server
- overlapping sync requests don't double-send
- the fake server dedupes by id

## Trade-offs and what I'd do next

- **The "server" is a stub.** `FakeVisitApi` lives in-process (and forgets its received visits when the process dies). Swap in a real `VisitApi` (Retrofit/Ktor) to go live; nothing else changes. The interface contract is "idempotent on `Visit.id`, throw on any failure".
- **Rejected visits are a dead end in the UI.** They're clearly flagged with the server's reason but can't yet be edited and re-submitted; that's the next thing to add. The demo rule is "shop name over 60 characters" (the form doesn't cap input, so you can trigger it by typing a long name). A real client must map HTTP status to retryable/permanent itself.
- **Transient failures retry indefinitely** (WorkManager backoff, capped at a few hours). Fine for "no signal"; a real app might give up after N days and flag the visit.
- **Photos are stored locally but not uploaded**; the sync payload carries the visit fields only. A real version would upload the image (with the visit id as the key) before or alongside the record.
- **"Today" is fixed when the screen is first shown**, so a screen left open across midnight won't roll over until it's re-opened.
- No edit/delete of visits, no login, no pagination, since none were asked for.
