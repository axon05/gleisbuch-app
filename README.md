<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/readme/hero-light.svg">
  <img src="docs/readme/hero-dark.svg" width="100%" alt="Gleisbuch: just ride, Gleisbuch does the rest. Automatic check-ins for trains, trams, buses and ferries.">
</picture>

Gleisbuch is an Android app for people who love riding trains, trams, buses and ferries in Germany. It works with your
[Träwelling](https://traewelling.de) account: see what your friends ride, check in yourself, or let the Autopilot do it.

Gleisbuch is an independent project. It is not made or run by Träwelling or Deutsche Bahn.

**[Website](https://gleisbuch.de/)** · currently in a closed test on Google Play

## Autopilot

Put the phone in your pocket and get on. The Autopilot compares your position with the departures around you, checks
you in once it is sure, and sets the stop where you got off. It is still experimental.

<img src="docs/readme/app.webp" width="100%" alt="Three screens: the start page of the Autopilot, three departures compared by probability, and the feed">

- **Before the trip** it asks what kind of trip it is, who is coming along and whether you are going to an event.
- **During the trip** it shows every candidate and how sure it is.
- **After the trip** it sums up stops, time, distance and points.

<sub>Screens of the app in demo mode. People, trips and numbers in them are made up.</sub>

## What else is in it

- Edit or delete your own check-ins, check in friends, pick or suggest one of Träwelling's events
- Your rides, friends and statistics drawn as a line plan
- Feed, profiles, likes and follows. No comments, on purpose
- Home screen widgets for the current ride, the feed, the Autopilot and your statistics

## How it fits together

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/readme/architecture-light.svg">
  <img src="docs/readme/architecture-dark.svg" width="100%" alt="The app talks directly to Träwelling, there is no Gleisbuch server in between">
</picture>

| Folder | What |
|---|---|
| `app/` | Android app: Kotlin, Jetpack Compose, Material 3 Expressive, Hilt |
| `shared/` | Models for Träwelling's API |
| `tools/` | Script that collects the licences of all libraries |

## Privacy

- The Autopilot runs only after you start it, and always with a visible notification.
- Your track stays on the phone and is deleted when the trip is over.
- Timetable requests carry a rounded position, not your exact one.
- There is no Gleisbuch server. The app talks directly to Träwelling, and your sign-in stays on the phone.
- Photos are re-encoded before upload, which removes GPS and other metadata.

## Run it

```bash
./gradlew :app:installDebug                      # app on a connected phone
./gradlew :shared:test :app:testDebugUnitTest    # tests
```

Gradle downloads the right JDK itself. Everything else is in the [developer guide](docs/DEVELOPERS.md).

## Thanks

Check-ins and timetables by [Träwelling](https://traewelling.de), whose timetable data comes from
[Transitous](https://transitous.org/sources) and DELFI e. V. (CC BY 4.0). Map data ©
[OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.

## How it was made

AI tools were used during development, among other things for the automated tests and for training the Autopilot
on simulated rides. How the Autopilot works inside is described in the [developer guide](docs/DEVELOPERS.md).

## Licence

Gleisbuch is free software under the [GNU General Public License 3.0](LICENSE) or any later version. Copyright (c) 2026 Felix
Beckmann. The name Gleisbuch and its logo are not covered by it: please publish your own version under another name and with
its own Träwelling OAuth client. Libraries, fonts and pictures keep their own licences, see `app/src/main/assets`.

Found a bug or have an idea? Please use the [issues](https://github.com/axon05/gleisbuch/issues).
