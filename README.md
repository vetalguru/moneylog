# moneylog

[![CI](https://github.com/vetalguru/moneylog/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/vetalguru/moneylog/actions/workflows/ci.yml)

A personal finance manager: my own book and the family book side by side,
kept on a phone and a computer and synced through a small server at home.

- **Clients**: Android, Linux and Windows from one Kotlin code base
  (Compose Multiplatform). Everything works offline and without the
  server; a server can be connected later, and nothing is lost or doubled.
- **Server**: Go and SQLite in one static binary, for a NAS
  (`linux/arm/v7`) and `linux/amd64`. No open ports: Tailscale from
  outside, plain HTTP at home.
- **Books**: double entry inside, plain spending and income on the screen.
  How the two books work together: [`docs/accounting.md`](docs/accounting.md).

Status: the foundation. Not usable yet. What changed:
[`CHANGELOG.md`](CHANGELOG.md).

## Layout

| Directory | What |
|---|---|
| `lib/core/` | the accounting rules, plain Kotlin with no dependencies |
| `lib/client/` | the store on a device, sync, a copy in a file |
| `lib/screens/` | what the screens hold and do, in Russian and Ukrainian |
| `lib/jdbc/` | SQLite on a computer for `lib/client` |
| `server/` | the sync server: Go, SQLite |
| `api/` | `openapi.yaml`, the contract between the app and the server |
| `deploy/` | `compose.yaml` for running the server on a NAS |
| `docs/` | how the books work |

## Build

The Kotlin part, with JDK 17 or newer:

```bash
./gradlew -p lib test
# also with the real server between the devices:
(cd server && go build -o /tmp/moneylog-server ./cmd/moneylog)
MONEYLOG_SERVER_BIN=/tmp/moneylog-server ./gradlew -p lib test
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
