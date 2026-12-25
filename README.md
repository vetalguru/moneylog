# moneylog

[![CI](https://github.com/vetalguru/moneylog/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/vetalguru/moneylog/actions/workflows/ci.yml)

A personal finance manager: my own book and the family book side by side,
kept on a phone and a computer and synced through a small server at home.

- **Clients**: Android, Linux and Windows from one Kotlin code base
  (Compose Multiplatform). Everything works offline.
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
| `docs/` | how the books work |

## Build

JDK 17 or newer:

```bash
./gradlew -p lib test
```

## Contributing

One feature, one commit, written as
[Conventional Commits](https://www.conventionalcommits.org/). No secrets
and no real data in the repository: every person and sum in the tests is
made up. CI scans the whole history for secrets on every push.

## License

[MIT](LICENSE)
