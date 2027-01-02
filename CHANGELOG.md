# Changelog

All notable changes, newest first. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), versions follow
[SemVer](https://semver.org/).

## [Unreleased]

### Added

- Purchases from monobank start from any day, not only from today, the first of
  the month or three months ago. It can be changed for an account that is
  connected already: what is missing is loaded, the newest first, and the
  settings show how far back it has come. Nothing that was sorted or skipped
  comes again, a purchase that a file brought is not doubled, and older
  purchases do not lower a balance that was typed, not even in 0.5.
- An account beside the bank's: "Compare with monobank" on an account shows
  what it holds here and there, without the credit limit, how far apart they
  are and since which day, and what it comes from: purchases that wait to be
  sorted or were skipped, another sum, an operation that the bank does not
  have, a balance that was typed wrong. It only looks; the balance changes
  when it is typed.
- Sort can go from the oldest purchase on. When months are brought at once,
  that is the order in which the family's share and what it repays come out
  right.
- Common money may pass through one's own card. A transfer from a common
  account first pays what the family owes; the rest is no longer refused but
  stays the family's money in your hands, and goes back first when you return
  it or pass it on to another common account.
- What the family owes you and what you hold of its money can be set off
  against each other with a button. By themselves they are still never netted.
- A transfer to the family that was recorded before the income it is the share
  of counted as a gift for good. The family screen shows it, and one tap makes
  it the share, so months of statements may be sorted in any order.
- monobank's jars. Link a jar to an account of yours or of the family, or make
  a new one with what is in it; what the card puts in and takes out is then
  offered as a transfer. A renamed jar is still known. The jar's balance can
  be compared too: interest and what others put in show there.
- Sort in one go: a button shows all lines that leave nothing to ask, that is
  transfers between accounts of one book, purchases at a place where the last
  ones were all alike, and what is recorded already. Each can be unticked; the
  rest is recorded with one tap and can be taken back. Income, its share and
  debts within the family stay to be looked at.

### Changed

- The calendar offers "Yesterday" and "Today" only where that is the likely
  answer: for a purchase, a transfer, a payment to the family. For the first
  day of a statement, a loan, a deposit or a plan there are only the days.

### Fixed

- Opening the settings of a connected monobank account and tapping Done kept
  the account but started again from the first of this month, so purchases of
  the days when the app was closed could be missed.
- A day or an account chosen while the bank was answering could be lost.
- "Is it one of these?" came several times for one transfer between two cards
  of one's own, when the statement of the second card was read later. Each
  line of a bank now gets one operation, by the time of the transfer, the day
  and the sum, and what is beyond doubt is joined with one button.
- A transfer from a card to cash or to savings on the day when the balance was
  typed, but before it, was added to that balance once more.

### Security

- On Android the tokens of monobank and of the server, and the password and
  the code of a folder, lie encrypted with a key from the phone's keystore.
  Those of an older version are encrypted at the first start. On computers
  they stay in a file that only its owner can read.
- Settings → Unlock with a fingerprint, off at first: the app asks for a
  fingerprint, a face or the phone's PIN when it is opened and after a minute
  in the background. The app gets only the answer.

## [0.7.0] - 2026-12-29

On Linux and Windows it installs over the old version. On Android see the name
of the file, and first pick a folder under Settings → Copy in a file and see
that a copy is there.

- `…-android.apk` has the permanent key. It is installed beside the old app:
  choose "I have a folder with copies" on its first screen, see that all is
  there, then remove the old one. Later versions will install over it.
- `…-android-debug.apk` has a key of its own again: remove the old app, install
  this one, and choose "I have a folder with copies" on its first screen.

The records are the same as in 0.6.0. Copies made by 0.5.0 and 0.6.0 are read
whole. The token of monobank is in no copy: type it again.

### Added

- Calculators, under Accounts and beside the loans. They only count: nothing
  goes into the records.
  - A loan: the payment, what it costs in all, and the real yearly rate with
    the fees and the insurance.
  - A deposit: what is left after tax when the interest is paid at the end,
    every month, or added to the deposit, with money added every month too.
  - Bonds: what is paid now and what comes back, the coupon inside the price,
    and the yield to maturity. Ukrainian government bonds are counted without
    tax, others with it.

## [0.6.0] - 2026-12-26

On Linux and Windows it installs over the old version. On Android see the name
of the file, and first pick a folder under Settings → Copy in a file and see
that a copy is there.

- `…-android.apk` has the permanent key. It is installed beside the old app:
  choose "I have a folder with copies" on its first screen, see that all is
  there, then remove the old one. Later versions will install over it.
- `…-android-debug.apk` has a key of its own again: remove the old app, install
  this one, and choose "I have a folder with copies" on its first screen.

### Added

- A family purchase paid from your own account stands in "Mine" too, marked
  "family will repay", and "family repaid" once it did. It still counts as the
  family's spending, not yours.
- When a balance does not match, the account's screen asks why: something is
  not recorded, or it was different at the start. The second one changes the
  opening balance and no spending.
- Someone else can pay the family's loan.
- An income has a tick for the family's share. It is on from the start; without
  it nothing is promised. A planned income remembers it.
- Money that someone hands over, of the family or not, is no income: the
  balance grows, and it is in no income, chart, forecast or share. It can
  come every month, and the bank's next one from the same person is offered so.
- Money back for a purchase is a refund and no income: it makes the purchase
  cheaper, mine or the family's. A cancellation from a bank is recognised, with
  the purchase it belongs to, and an income recorded by mistake can be turned
  into one.
- Purchases from a statement in a file: Excel, old Excel or CSV. The app finds
  the columns by their names and shows how it read them; other columns can be
  pointed at. Overlapping statements do not double a purchase, and the whole
  file can be taken back.

### Changed

- A common account is no longer offered where a purchase, a loan's payment or
  a goal is paid: someone pays, and the family gives it back. Purchases that
  were recorded from one stay, open and count as before. A payment planned from
  one asks who paid.

### Fixed

- "Recorded, undo" stands in a row of its own and no longer hides the buttons
  under it.
- A purchase from before the balance was typed, brought by the bank or typed
  later, no longer lowers the balance a second time. This works for balances
  typed from this version on; for an older one use "It was different at the
  start" once.
- A copy or a database of an older version also brings the mark that the
  family's half of an operation was given up before the operation's last
  change. Nothing on the screens was missing without it, but a server that had
  not heard of it yet refused to sync.

## [0.5.0] - 2026-12-25

Everything of 0.3 and 0.4 below is new here too: they were not published on
their own.

On Android this version does not install over 0.2.0, because it is signed with
another key. The records move by a copy: in the old version pick a folder
under Settings → Copy in a file and see that a copy is there, remove the old
version, install this one, and choose "I have a folder with copies" on its
first screen. On Linux and Windows it installs over the old one.

### Added

- What will be in a month, half a year and a year if everything goes on as it
  does: the line with a band of doubt, the same with the limits kept to, where
  the number comes from, what takes the most, and what less of it would give.
  It is counted on the device, and says so when there is little to go by.
- Purchases to save for: a price in hryvnias, dollars or euros, a day, a
  picture. Money put aside stays on its account and is only no longer free;
  the app says when there will be enough and what it takes to be in time.
- Loans: what is left, when they end, what the interest costs, every payment
  ahead, and what an extra payment changes. Equal payments, equal parts and
  0%; only the interest is spending. A credit card can be kept as a sum.
- Pictures of purchases and loans: made small and drawn anew on the device, so
  no place or time of the photo is left in them; they go with the records.
- The plan of a month counts loans by their whole payments, and what goals take.

### Changed

- A server, if there is one, has to be of this version too: an older one
  refuses goals, loans and pictures, and they wait on the device until then.

## [0.4.0] - 2026-12-25

Not published on its own: all of it is in the next version.

### Added

- A guide at the first start: what an account is and why, ready accounts of
  every kind with what is on them already, and what else the app can do. Each
  step can be passed by; Settings open it again.
- Accounts in coins: BTC, ETH, USDT, USDC, BNB, SOL, XRP and TON, to eight
  decimals. Only a record: no keys, no addresses, no trades.
- What everything is worth in hryvnias, for my accounts and the family's.
  Rates come from recorded operations, are typed by hand, or, if you switch
  it on, come from the internet: currencies once a day from the National Bank
  of Ukraine, coins every hour at Binance's open prices. Only codes of
  currencies are sent. The screen says when they came, or why they did not; the
  last ones stay. A new rate changes what is owned and is no income.
- Deposits and bonds: say the per cent, the tax, the days and how often they
  pay, and the interest and the money's return stand among the planned
  payments.
- A limit can carry what is left, or overspent, to the next month.
- A widget for the home screen on Android: what can be spent in a day, and
  frequent categories that open the entry with one tap.
- Payments to come: pick a day ahead, or a repeat (from a week to
  a year, with an end or without), and the operation waits for its day. "Paid" opens it with its
  sum, day and account, each to be changed; the plan stays unless you change
  it too. If it is recorded already, such as from a bank's statement, the app
  shows it instead of recording it twice. Paid on two devices with no network,
  it is still recorded once. On a phone a notice comes in the morning, on the
  day or some days before, with "Paid" and "Later"; its sum shows only if you
  want it. The app never pays anything itself.
- The plan of a year by months, for my book and the family's: what was spent,
  the limits ahead, planned payments and usual sums; a month that costs more
  than it brings is red, with how much to put aside before it. A month can
  have a limit of its own that the next ones do not follow.
- Charts for my book and the family's: twelve months of income and spending,
  and the years before; a month day by day against its limits; categories of
  a month, a quarter, a year or all the time, each opening its operations; and
  all the money at the end of each month, by kind of account.
- What will be left: day by day for 60 days, with the planned payments, usual
  spending and the family's share of an income, and the day when it is least
  or not enough.
- The same records on a phone and a computer through a folder on a NAS, with
  no server on it: SMB (`//nas/share/moneylog`) or WebDAV. What is in the
  folder is encrypted; the first device shows a code and the others join
  with it. Offline works as before: changes wait and go later.

### Changed

- The records are kept by [offline-sync](https://github.com/vetalguru/offline-sync),
  the library that babylog uses too. The first start moves what 0.1 to 0.3
  kept into its tables and leaves the old ones as they were. A version before
  this one does not open the new database.
- Automatic copies reach back for years: the newest ten, one for each of the
  last 30 days, one for each month for good, and the fullest one. They are
  compressed; copies of earlier versions still load.
- A server, if there is one, has to be of this version too: an older one
  refuses planned payments and the new currencies, and they wait on the device
  until then.

## [0.3.0] - 2026-12-25

Not published on its own: all of it is in the next version.

### Added

- Limits by category for my book and the family's: what is left, how it goes
  against the days of the month, how much a day it makes. What is left shows
  while a purchase is typed. A family purchase counts on its day, whoever
  paid and whenever it is compensated.
- The plan of this month and the next: the usual sums of the last three
  months beside the limits, and what an ordinary income leaves without a
  purpose.
- English, with its own way of writing sums and dates. The language is the
  system's, or the one picked at the first start or in the settings; a system
  in any other language reads English.

### Fixed

- A balance told after the first purchases counted as an income or a purchase;
  now it is what was on the account at the start.
- The day of a purchase is a button, and stands in a computer's line too; a
  compensation or a share can be moved to another day.
- The accounts ask for the balances until one is there.

### Changed

- The CSV table follows the system's decimal sign, so that a spreadsheet on
  it opens the file in columns.
- On a phone the settings open from the corner of a screen; their place in
  the bar went to the budget.

## [0.2.0] - 2026-12-25

The first published version: 0.1.0 below is part of it.

### Added

- Purchases from monobank with a personal token that only reads statements.
  The token stays on the device: not on the server, not in copies.
- "Sort": what the bank knows and the books do not. A purchase typed by hand
  before is found and joined, with the exact sum and the place from the bank;
  a known shop, a cash machine and money to oneself take one tap; the rest
  asks what it was. Nothing is recorded without a tap, every tap can be
  taken back.
- The server keeps lines of bank statements, so that a line sorted on the
  phone is sorted on the computer too.

## [0.1.0] - 2026-12-25

The first version to use every day.

### Added

- The app for Android, Linux and Windows: entry, operations, family,
  accounts and settings on a phone; a table with a line to type into on a
  computer; light and dark; Russian and Ukrainian.
- Copies that make themselves: into a folder you pick, a minute after a
  change, the newest ten kept. The app installed anew takes the newest one.
- The rules of the personal and the family book: purchases with a split
  receipt, the share of an income, compensations, refunds, transfers and
  currency exchange, with the twenty worked examples as tests.
- The sync server: sign-in with a token for each device, records of the two
  books with every earlier version kept, both halves of an operation taken
  or refused together, a nightly backup, a container image for `arm/v7` and
  `amd64`.
- The store on a device: works with no network and no server, syncs with a
  server when one is connected, takes over the books that are already there,
  and can write everything to a file and load it back.
- What the screens hold and do: quick entry with a keypad that adds up,
  split receipts, exchange, family debts, accounts, search, a table for
  spreadsheets, Russian and Ukrainian.
