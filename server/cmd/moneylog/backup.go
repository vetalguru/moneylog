package main

import (
	"context"
	"flag"
	"fmt"
	"io"
	"log/slog"
	"os"
	"strconv"
	"time"

	"github.com/vetalguru/moneylog/server/internal/store"
	"github.com/vetalguru/offline-sync/go/backup"
)

func itoa(n int64) string { return strconv.FormatInt(n, 10) }

// backupCmd is "moneylog backup [-keep N] [DIR]": a consistent copy of the
// database into DIR (default: the configured backup directory), then only
// the newest N copies are kept. Safe while the server runs.
func backupCmd(ctx context.Context, args []string, stdout, stderr io.Writer, dbPath, defDir string, defKeep int, now time.Time) int {
	fs := flag.NewFlagSet("backup", flag.ContinueOnError)
	fs.SetOutput(stderr)
	keep := fs.Int("keep", defKeep, "how many copies to keep")
	if err := fs.Parse(args); err != nil {
		return 2
	}
	if fs.NArg() > 1 {
		fmt.Fprintln(stderr, "usage: moneylog backup [-keep N] [DIR]")
		return 2
	}
	if *keep < 1 {
		fmt.Fprintf(stderr, "keep must be at least 1, got %d\n", *keep)
		return 2
	}
	dir := defDir
	if fs.NArg() == 1 {
		dir = fs.Arg(0)
	}
	if _, err := os.Stat(dbPath); err != nil {
		fmt.Fprintf(stderr, "no database at %s: %v\n", dbPath, err)
		return 1
	}
	st, err := store.Open(ctx, dbPath)
	if err != nil {
		fmt.Fprintln(stderr, err)
		return 1
	}
	defer st.Close()
	res, err := backup.Run(ctx, "moneylog", st.DB, dir, *keep, now)
	printResult(stdout, res)
	if err != nil {
		fmt.Fprintln(stderr, err)
		return 1
	}
	return 0
}

func printResult(w io.Writer, res backup.Result) {
	if res.Path != "" {
		fmt.Fprintf(w, "backup written: %s (%d bytes)\n", res.Path, res.Size)
	}
	for _, n := range res.Removed {
		fmt.Fprintf(w, "removed old backup: %s\n", n)
	}
}

// nightly makes a backup every day at the given local time until ctx ends.
// now and after are the clock, replaced in tests.
func nightly(ctx context.Context, log *slog.Logger, st *store.Store, dir string, keep int, at backup.Clock,
	now func() time.Time, after func(time.Duration) <-chan time.Time) {
	for {
		t := now()
		wait := backup.NextRun(t, at).Sub(t)
		log.Info("next backup", "at", t.Add(wait).Format(time.RFC3339), "dir", dir, "keep", keep)
		select {
		case <-ctx.Done():
			return
		case <-after(wait):
		}
		res, err := backup.Run(ctx, "moneylog", st.DB, dir, keep, now())
		if err != nil {
			log.Error("backup", "err", err, "path", res.Path)
			continue
		}
		log.Info("backup written", "path", res.Path, "bytes", res.Size, "removed", len(res.Removed))
	}
}
