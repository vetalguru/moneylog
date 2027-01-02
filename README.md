# moneylog

[![CI](https://github.com/vetalguru/moneylog/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/vetalguru/moneylog/actions/workflows/ci.yml)

A personal finance manager: my own book and the family book side by side,
kept on a phone and a computer and synced through a folder on a NAS or a
small server at home.

- **Clients**: Android, Linux and Windows from one Kotlin code base
  (Compose Multiplatform). Everything works offline and with nothing
  connected; a folder or a server can come later, and nothing is lost or
  doubled.
- **Server**, for those who want one: Go and SQLite in one static binary, for a NAS
  (`linux/arm/v7`) and `linux/amd64`. No open ports: Tailscale from
  outside, plain HTTP at home.
- **Books**: double entry inside, plain spending and income on the screen.
  How the two books work together: [`docs/accounting.md`](docs/accounting.md).

| Purchase | Split receipt | Family | From the bank |
|---|---|---|---|
| ![Purchase](https://raw.githubusercontent.com/vetalguru/moneylog/screenshots/phone-entry.png) | ![Split receipt](https://raw.githubusercontent.com/vetalguru/moneylog/screenshots/phone-split.png) | ![Family](https://raw.githubusercontent.com/vetalguru/moneylog/screenshots/phone-family.png) | ![From the bank](https://raw.githubusercontent.com/vetalguru/moneylog/screenshots/phone-inbox.png) |

![On a computer](https://raw.githubusercontent.com/vetalguru/moneylog/screenshots/desktop-operations.png)

The people and sums in the pictures are made up; CI draws them from the
tests on every change of `main`.

Status: purchases, the family's debts, monobank, statements from a file,
limits, planned payments with reminders, the plan of a year, charts,
currencies, coins, deposits, goals, loans, a forecast for a year and
calculators of loans, deposits and bonds work; it speaks Russian, Ukrainian
and English. What changed:
[`CHANGELOG.md`](CHANGELOG.md).

## Install

From [Releases](https://github.com/vetalguru/moneylog/releases):

- **Android 9 or newer**: open the `.apk` on the phone and allow the browser
  to install it.
- **Windows**: the `.msi`; no administrator rights needed.
- **Linux**: `sudo apt install ./moneylog-*-linux-amd64.deb`.

The first start asks for a name, then a guide tells what an account is, helps
to say what is on each already, and shows what else there is; any step can be
passed by, and Settings open it again. Settings → Copy in a file
saves everything to one file and loads it on another device. Pick a folder
there and the copies make themselves after every change; the app installed
anew takes the newest one from it. The newest ten stay, one for each of the
last 30 days and one for each month.

### The same records on a phone and a computer

Two ways, both in Settings, both optional; with neither, or with no network,
the app works all the same.

- **A folder on a NAS.** Nothing to install there. Type its address on the
  first device: `//nas/share/moneylog` for a network folder (SMB) or
  `https://…` for WebDAV, with a NAS user and password. The device shows a
  code; type it on the others along with the same address. The records in the
  folder are encrypted with that code, so keep it somewhere safe. At home
  only, unless the address is `https://` or goes through a VPN.
- **The server** (below), for a Docker host.

### Rates from the internet

Off until you switch it on under Accounts → Rates. Dollars and euros come once
a day from the [National Bank of Ukraine](https://bank.gov.ua/), coins every
hour from Binance's [address for open data](https://developers.binance.com/docs/binance-spot-api-docs/faqs/market_data_only),
where USDT counts as a dollar. Neither needs a key; a request carries the code
of a currency and nothing about you. Any rate can be typed by hand.

### Purchases from monobank

Settings → monobank: get a personal token on
[api.monobank.ua](https://api.monobank.ua/), paste it and pick which account
here each bank account is, and from which day to take its purchases. The token
can read statements and nothing else; it stays on the device. On Android it lies
encrypted, see below. The bank answers
once a minute and gives a month at a time, so a year takes a quarter of an
hour with the app open; if it is closed, it goes on from there. New purchases
wait under History → Sort; nothing is recorded without a tap.

When many wait, "Clear ones" shows those that leave nothing to ask: transfers
between your accounts, purchases where the last ones were all alike, and what
is recorded already. Untick what is wrong, and one button records the rest;
it can be taken back.

The day can be changed later. An earlier one brings what is missing and
leaves alone what you have sorted or skipped, and the balance that you typed;
a later one takes nothing away.

A jar can be an account here too, yours or the family's: what the card puts
into it or takes out is then offered as a transfer. The bank tells only a
jar's balance, so interest and what others put in show when you compare.

"Compare with monobank" on an account tells whether the balance here agrees
with the bank's, and if not, by how much, since when and why. The credit limit
is left out of it. It only looks: the balance changes when you type it.

### Purchases from a file

Settings → A statement from a file takes what a bank lets you download: Excel
(`.xlsx` and the old `.xls`), CSV, or a web page named `.xls`. The app looks
for the day, the sum and the description by the names of the columns and shows
the first rows. If it got them wrong, point at the right columns. The
purchases then wait like those of monobank, and the same purchase from two
files that overlap comes once.

- **PrivatBank**: the columns of the Excel file from Privat24's web version are
  known.
- **Other banks**: by the usual names, or by pointing.
- PDF is not read yet.

### Starting anew with a bank's history

When the old records are not worth keeping, two months sort themselves out
better on a clean start: save a copy and put it away, install the app, choose
"Start" and not the folder with copies, type the balances of today, then
connect monobank from the day you want. Older purchases do not change the
balances you typed. Wait until all accounts are loaded, and sort from the
oldest on. For the new copies pick an empty folder; a NAS folder or a server
that holds the old records would bring them back.

### What lies where

- **Android**: the tokens of monobank and of the server, and the password and
  the code of a NAS folder, are encrypted with a key from Android's keystore
  that never leaves the phone. The records lie in the app's own storage, which
  other apps cannot read. Settings → Unlock with a fingerprint makes the app
  ask when it is opened and after a minute in the background.
- **Linux and Windows**: the same secrets lie in `settings.properties`, in a
  folder that only your account on the computer can read. They are not
  encrypted: whoever is signed in as you can read them. Encrypt the disk.
- A copy in a file holds the records and no token. It is not encrypted.

## Layout

| Directory | What |
|---|---|
| `lib/core/` | the accounting rules, plain Kotlin with no dependencies |
| `lib/client/` | the store on a device, sync, a copy in a file |
| `lib/screens/` | what the screens hold and do, in Russian, Ukrainian and English |
| `offline-sync/` | [the library](https://github.com/vetalguru/offline-sync) that keeps the records and syncs them, a git submodule |
| `app/ui/` | the screens, Compose Multiplatform |
| `app/android/`, `app/desktop/` | the phone app; the Linux and Windows app |
| `server/` | the sync server: Go, SQLite |
| `api/` | `openapi.yaml`, the contract between the app and the server |
| `deploy/` | `compose.yaml` for running the server on a NAS |
| `docs/` | how the books work |

## Build

`git clone --recurse-submodules`, or `git submodule update --init` in a clone
made without it.

The Kotlin part, with JDK 17 or newer:

```bash
./gradlew -p lib test
# also with the real server between the devices:
(cd server && go build -o /tmp/moneylog-server ./cmd/moneylog)
MONEYLOG_SERVER_BIN=/tmp/moneylog-server ./gradlew -p lib test
```

The app, with JDK 17 and, for Android, the Android SDK:

```bash
./gradlew -p app :desktop:run
./gradlew -p app :android:assembleDebug
./gradlew -p app :ui:desktopTest        # draws app/ui/build/screenshots
```

The server, with Go 1.26 or newer:

```bash
cd server
go test ./...
go run ./cmd/moneylog            # http://localhost:8080/api/version
```

Its container image:

```bash
docker buildx build server --platform linux/arm/v7,linux/amd64 \
  --build-arg VERSION=$(cat VERSION) -t moneylog-server:dev
```

## The server

It keeps every record and its earlier versions, and gives each user only
their own book and the family book. There is no sign-up over the network;
users are added on the server and the password is read from stdin:

```bash
docker exec -it moneylog /moneylog adduser -name "Alex" alex
docker exec -it moneylog /moneylog adduser -household-id 1 -name "Sam" sam
docker exec -it moneylog /moneylog passwd -sign-out alex
docker exec moneylog /moneylog users
docker exec moneylog /moneylog backup
```

Each device gets a token of its own; the server keeps only its SHA-256.
Every night at `MONEYLOG_BACKUP_TIME` (03:30, or `off`) it copies its
database into `/data/backups` and keeps the newest `MONEYLOG_BACKUP_KEEP`
(14) copies. Copy that folder off the NAS too.

## Contributing

One feature, one commit, written as
[Conventional Commits](https://www.conventionalcommits.org/). No secrets
and no real data in the repository: every person and sum in the tests is
made up. CI scans the whole history for secrets on every push.

## License

[MIT](LICENSE)
