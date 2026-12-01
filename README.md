# Tvaroh Terminal

Android app (Kotlin + Jetpack Compose, QuickPush gold-on-black design) that watches kupi.cz for deals on the
groceries you follow — odtučněný tvaroh, párky striptýzky, šunka, … — around your city (default **Brno**) and
alerts you.

## What it does

- **Watchlist**: follow any search term. *Smart* matching keeps only products whose name contains every word
  (tolerates Czech endings: tvaroh/tvarohu, prsa/prsní — but not tvarohový/tvarůžky). *Loose* trusts kupi.
  Exclude words and hide individual products. Live preview while you type.
- **Scans**: twice a day by default (07:00 & 18:00, any hours selectable, optional every-other-day). An hourly
  WorkManager tick runs a scan once a slot has passed, so missed slots (offline, Doze) catch up. Opening the
  app also catches up. Manual **Scan** button and a refresh button on the widget.
- **Alerts** (each toggleable): new deal, upcoming heads-up (deals announced in leaflets before they start),
  starts-today reminder, ends-tomorrow reminder. Per item: caps for max Kč/pack, max Kč/kg, max Kč/g protein,
  "only record lows", mute. Global minimum discount. The first scan of a new item is silent (it records what is
  already on sale), so you only get pinged for *new* deals.
- **Protein economics**: kcal per 1 g protein and Kč per g protein for every deal, using the nutrition table
  from kupi.cz product pages (fallback: your own macros per item).
- **Price history charts**: kupi.cz's own ~90-day graph per product merged with the app's scans, per item
  (lowest Kč/kg per day) and per product (with regular price). Record-low badges.
- **Home-screen widget**: every followed item with its best live deal (price, shop, Kč/kg, Kč/g protein,
  validity), items under your caps highlighted, upcoming marked SOON, tap to open, ↻ to scan.
- **Filters**: shops on/off, club-card prices (Clubcard, Lidl Plus, …) shown & marked or hidden, hide
  "selected stores only" deals.

## Build

```bash
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk` (minified, signed with the local debug key so it
sideloads directly). Debug build: `./gradlew assembleDebug`.

Tests (parser on saved kupi.cz pages; `KUPI_LIVE=1` also hits the live site):

```bash
KUPI_LIVE=1 ./gradlew testDebugUnitTest
```

## How kupi.cz is read

- Search: `GET /hledej?f=<query>[&page=2]` → products (`div.product--wrap`) and deal rows (`div.discount_row`).
- Location: cookies `user_locality` (ares code) + `user_slocality` (kupi locality id), exactly what kupi's own
  location popup sets. Brno = `582786` / `360`. City search: `GET /get-mesto?mesto=<q>&sgm=1`.
- Nutrition: product page `/sleva/<slug>`, table `brandbank_list`.
- Price history: `POST /graph` with `graph[product]=<id>`.

Requests are spaced ~0.45 s apart; a scan is a few requests per followed item. If kupi.cz changes its HTML,
`KupiParser` is the only file to fix — the unit tests point at what broke.
