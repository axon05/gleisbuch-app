# Gleisbuch for developers

## Build

```bash
./gradlew :app:assembleDebug                      # debug build
./gradlew :app:testDebugUnitTest :shared:test    # unit tests
./gradlew :app:lintDebug                          # code check
```

Gradle downloads the right JDK itself. Release builds need the owner's signing key, which is not in the repository.

## Autopilot

### Data sources and request budget

- **Timetable:** Träwelling (`autopilot/TraewellingTimetable.kt`): stops around the rider (centre rounded to 0.005°),
  departure boards and trips, through `SharedTimetable` (cache and budget). Requests use the background share of the
  app's limit of 420 per 5 minutes, so pages and check-ins never wait for them. Träwelling has no route geometry and no
  platform positions: the autopilot then uses straight lines between stops with a wider tolerance (`routeDistance`).
- **Attribution:** Träwelling's timetable data comes from Transitous and DELFI e. V. (CC BY 4.0). The Autopilot start
  screen and Settings → Legal name them.
- **Check-in:** reads the trip once more by its id. Rides from the simulator have foreign ids and are matched by
  station, line and minute. Trace events `trwl.trip`, `trwl.match`, `trwl.match.error`.
- **Shared cache and budget** (`autopilot/SharedTimetable.kt`): one cache for all journeys of an app run. Stations and
  platforms 1 day; departures per station and 5-minute bucket and trips 2 minutes near "now", 30 minutes otherwise;
  same request in flight only once. Budgets in real time: important requests 80/min (they wait only at that limit),
  background requests (possible transfers) 20/min and skipped when empty. Trace `timetable.stats` once a minute
  (`asked`, `hits`, `skipped`, `entries`, `hard`, `soft`).
- **Errors** from the timetable never end a journey: `CachingTimetable` traces `timetable.error` and returns nothing.

### Start conversation, tags and closing page

- **Conversation** (`ui/autopilot/StartChat.kt`, state in `StartChatState.kt`): purpose, friends, event, then hold to
  start. The answers are a `JourneySetup`; it is stored in the journal header, so a restarted app keeps them, and as
  `lastSetup` in the settings for "Like last time".
- **Drawing** (`JourneyRail.kt`): one path from the plan through all stops to the button, shared by the conversation and
  the closing page (`JourneyFinale.kt`). A stop colours the section after it. `LINE_WIDTH` and `PLAN_FADE` keep plan and
  rail the same line; the dark casing is drawn only between stops.
- **Träwelling tags:** the Autopilot sets no tag of its own. `gleisbuch:autopilot` (set up to version 0.2.3) is still
  shown on older rides and can be removed there. `gleisbuch:event` holds an event name typed by hand. Träwelling's own events are sent as the event of the check-in.
- **Trace events:** `journey.start` and `net.checkIn` carry `business`, `friends` (count) and `event` (yes/no).
  `net.checkIn.friends` appears when Träwelling refuses a friend and the check-in is repeated without them, `net.tag`
  when a typed event is saved as a tag, `net.setDestination` with `skipped=removed` when the check-in was deleted meanwhile.

### Model parameters

All tunable numbers of the ride model live in `autopilot/ModelParams.kt` and are loaded from
`app/src/main/assets/autopilot-model.json` at the start of a journey (defaults if missing or broken: trace
`model.params.error`). Trace `model.mode` names the loaded `source`.

### Preloading before a tunnel

While the rider waits at a stop, `CachingTimetable.prefetch` loads its departures of the next 15 minutes with all stops.
`prefetchTransfers` then goes one step further: boards and trips at the next stops these trips reach (nearest first, at
most 8 stops and 60 requests, low-priority budget). A check-in starts it again for that one trip. Both timetable sources
share one `CachingTimetable.Memory`, so everything loaded is available offline. Trace `timetable.prefetch.transfers`
(`stops`, `trips`, `asked`), offline answers `timetable.offline`. Tests: `PrefetchTest`.

### Short underground rides

Two stops take less time than the model needs to be sure, so `Autopilot.decide` works on the whole path:

- "Taken" = still aboard or just got off (`takenP`). Both count together for a check-in.
- `bookMissed` checks in earlier rides of the path that nobody booked, `bookRidden` a ride that is already over, straight
  to the stop where the rider got off. Up to the terminus it would overlap with the next ride on Träwelling.
- In a tunnel (no position for 30 s) `rolledS` seconds of rolling replace the distance from the platform; then
  `sureForRolledS` seconds above `sure` are enough.
- At a departure only `boardShareStill` / `boardShareWalking` of the "on foot" weight boards if the phone was still or
  walking. Trains hardly leave early (`earlySigmaS`); buses may.
- "Got off" also holds at `leftSure` after `leftWalkS` seconds of walking, although something always departs nearby.

Trace: `certain` with `by` = `model, earlier ride`, `model change after the ride`. Tests: `UndergroundTest` (made-up city,
a train every minute). Rides that fit two trains equally well are left out, not guessed.

### Shaking as evidence

`MotionFit.kt` weighs what the accelerometer felt against the timetable. `ShakeWindows` turns one sample per second into
windows of ten seconds (`Still`, `Rolling`, `Walking`; unclear windows are dropped), sent as `AutopilotInput.Shaking`.
Every possible trip has to explain them: still while the train should be moving counts against it, and the train whose
departure matches the first jolt gains. Each trip carries a distribution over delays from -45 s to +4 min, so departure
and arrival have to be late by the same amount. Only the first six minutes after boarding count; later the position says
more. Jitter of the position while standing counts by time and allows `jitterM` beyond the reported
accuracy. Parameters `delaySigmaS`, `shakeTemper` and `jitterM`; trace `model.shake` (`shake`, `riding` afterwards). Tests: `MotionFitTest`.

### Rides that contradict the timetable

Trace events: `model.halt` (felt stops against reported ones), `model.late` (a train boarded after its reported time),
`model.leap` (real-time jump not believed yet), `model.again` (observations replayed after a start without a network),
`model.back`, `model.rejoin` and `wrong.back` (return to an earlier ride), `contest` (another train overtakes the
checked-in one), `model.ask` with `reason` (`two trains side by side` is the silent question), `model.heldUp` (`line`, `late` in
seconds: a held up train goes on as the same ride), `exit.auto` with `model: surely out, last sure stop`.
Inputs that arrive after a journey has ended are dropped when the next one starts (`AutopilotController.start`).
Tests: `SeatedRulesTest`, `StandingTrainTest`, `LateTrainTest`, `WrongChangeTest`.

### Sync edge

A thin bar behind the status bar (`ui/sync/SyncEdge.kt`, state from `data/TraewellingHealth.kt` and
`AutopilotController.sync`): red after 401/403, orange after 429, pulsing blue while a check-in is sent, grey when
offline during a journey, amber when Träwelling is slow (> 3 s). In the simulator: green, amber or orange by how far the
app lags behind the sent position.

### Position, times and exit check

- `RideProgress.kt`: every fix is projected onto the route. The progress bar follows the position; the timetable only
  sets the pace between two fixes. After 90 s without a fix the bar runs by the clock plus the last measured delay and
  is labelled as estimated.
- Times are fetched again when approaching a stop (400 m or 1 min) and after leaving it, at most every 30 s
  (`Timetable.refresh`, input `TripTimes`). Trace `trip.refresh` with `changed`.
- `ExitWatch.kt`: checks from speed, steps and position whether the rider got off. Trace `exit.check` (`station`, `p`,
  `reasons`, `ended`). From `ExitWatch.SURE` (90 %, a trial value) held for 15 s it checks out by itself:
  `exit.auto` with `got off …`. Riding on along the route within 90 s reopens the ride: `exit.reopened`.
- Around stops `AutopilotService` holds a partial wake lock (20 s, renewed) so the check and the refresh also run with
  the screen off: `adb shell dumpsys power | grep gleisbuch:autopilot`.
- To tune the threshold, compare `exit.check` with `exit.auto`, `exit.declined` and `exit.reopened` of real rides.

## Setup after sign-in

`SettingsRepository.welcome` holds what is still to be set up: `Account` right after sign-in, `Autopilot` when its tab is opened
for the first time. Show both again (debug builds only):

```bash
adb shell am start -n app.gleisbuch.debug/io.github.axon05.gleisbuch.app.MainActivity --ez welcome true
```

Show the sign-in page without signing out, optionally in one of its states: `WAITING`, `BUSY`, `AGAIN` (session expired),
`CANCELLED`, `EXPIRED`, `SUSPENDED`, `TRAEWELLING`, `OFFLINE`. In demo mode `--ez empty true` shows home without any rides:

```bash
adb shell am start -S -n app.gleisbuch.debug/io.github.axon05.gleisbuch.app.MainActivity --ez login true --es problem WAITING
```

More switches for debug and `measure` builds, all on the same start command:

| Extra | Effect |
|---|---|
| `--ez demo true` | turns demo mode on or off; the app restarts |
| `--ez greet false` | starts without the greeting film |
| `--es day 2027-05-01` | greeting film on that date, for the special days |
| `--ei hour 0..23`, `--ei seed N` | greeting film at that hour, with a repeatable choice of sentences |
| `--es net slow` / `off` | demo mode answers after 6 s / not at all |
| `--es notes many` / `none` | demo mode with a full / an empty notifications page |

## Designs

Start in a given design (debug builds only; it is saved as the chosen one). `month` previews another season of `SAISONAL`:

```bash
adb shell am start -S -n app.gleisbuch.debug/io.github.axon05.gleisbuch.app.MainActivity --es theme SAISONAL --ei month 7
```
