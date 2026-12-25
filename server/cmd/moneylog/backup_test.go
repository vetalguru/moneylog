package main

import (
	"bytes"
	"context"
	"io"
	"log/slog"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/vetalguru/moneylog/server/internal/backup"
	"github.com/vetalguru/moneylog/server/internal/store"
)

func newDB(t *testing.T) string {
	t.Helper()
	db := filepath.Join(t.TempDir(), "moneylog.db")
	st, err := store.Open(context.Background(), db)
	if err != nil {
		t.Fatal(err)
	}
	st.Close()
	return db
}

func runBackup(t *testing.T, db, defDir string, keep int, at time.Time, args ...string) (int, string, string) {
	t.Helper()
	var out, errb bytes.Buffer
	code := backupCmd(context.Background(), args, &out, &errb, db, defDir, keep, at)
	return code, out.String(), errb.String()
}

func TestBackupCommand(t *testing.T) {
	db := newDB(t)
	dir := filepath.Join(t.TempDir(), "b")
	at := time.Date(2026, 12, 23, 1, 30, 0, 0, time.UTC)

	code, out, errOut := runBackup(t, db, "/unused", 14, at, "-keep", "1", dir)
	if code != 0 || errOut != "" {
		t.Fatalf("code %d, stderr %q", code, errOut)
	}
	p1 := filepath.Join(dir, "moneylog-20261223T013000Z.db")
	fi, err := os.Stat(p1)
	if err != nil {
		t.Fatal(err)
	}
	if want := "backup written: " + p1 + " (" + itoa(fi.Size()) + " bytes)\n"; out != want {
		t.Fatalf("stdout %q, want %q", out, want)
	}

	code, out, _ = runBackup(t, db, "/unused", 14, at.Add(24*time.Hour), "-keep", "1", dir)
	p2 := filepath.Join(dir, "moneylog-20261224T013000Z.db")
	fi, _ = os.Stat(p2)
	want := "backup written: " + p2 + " (" + itoa(fi.Size()) + " bytes)\n" +
		"removed old backup: moneylog-20261223T013000Z.db\n"
	if code != 0 || out != want {
		t.Fatalf("code %d, stdout %q, want %q", code, out, want)
	}
}

func TestBackupCommandUsesDefaultDir(t *testing.T) {
	db := newDB(t)
	def := filepath.Join(t.TempDir(), "backups")
	code, _, errOut := runBackup(t, db, def, 14, time.Date(2026, 12, 23, 1, 30, 0, 0, time.UTC))
	if code != 0 || errOut != "" {
		t.Fatalf("code %d, stderr %q", code, errOut)
	}
	if _, err := os.Stat(filepath.Join(def, "moneylog-20261223T013000Z.db")); err != nil {
		t.Fatal(err)
	}
}

func TestBackupCommandErrors(t *testing.T) {
	db := newDB(t)
	cases := []struct {
		args []string
		db   string
		code int
		err  string
	}{
		{[]string{"-keep", "0", t.TempDir()}, db, 2, "keep must be at least 1, got 0\n"},
		{[]string{"a", "b"}, db, 2, "usage: moneylog backup [-keep N] [DIR]\n"},
		{[]string{t.TempDir()}, filepath.Join(t.TempDir(), "missing.db"), 1, "no database at "},
	}
	for _, c := range cases {
		code, out, errOut := runBackup(t, c.db, "/unused", 14, time.Now(), c.args...)
		if code != c.code || out != "" || !strings.HasPrefix(errOut, c.err) {
			t.Errorf("%q: code %d, stdout %q, stderr %q; want %d, prefix %q", c.args, code, out, errOut, c.code, c.err)
		}
	}
	// A missing database is not created by a backup.
	missing := filepath.Join(t.TempDir(), "missing.db")
	runBackup(t, missing, t.TempDir(), 14, time.Now())
	if _, err := os.Stat(missing); !os.IsNotExist(err) {
		t.Fatalf("backup created %s", missing)
	}
}

func TestNightlyBackups(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	st, err := store.Open(ctx, filepath.Join(t.TempDir(), "moneylog.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()
	dir := t.TempDir()

	kyiv, _ := time.LoadLocation("Europe/Kyiv")
	clock := time.Date(2026, 12, 23, 1, 0, 0, 0, kyiv)
	var waits []time.Duration
	after := func(d time.Duration) <-chan time.Time {
		waits = append(waits, d)
		if len(waits) == 3 {
			cancel() // stop after two backups
			return make(chan time.Time)
		}
		clock = clock.Add(d)
		ch := make(chan time.Time, 1)
		ch <- clock
		return ch
	}
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	nightly(ctx, log, st, dir, 1, backup.Clock{Hour: 3, Minute: 30}, func() time.Time { return clock }, after)

	if len(waits) != 3 || waits[0] != 150*time.Minute || waits[1] != 24*time.Hour {
		t.Fatalf("waits %v, want [2h30m 24h ...]", waits)
	}
	es, _ := os.ReadDir(dir)
	if len(es) != 1 || es[0].Name() != "moneylog-20261224T013000Z.db" {
		t.Fatalf("dir has %v, want only moneylog-20261224T013000Z.db (keep 1)", es)
	}
}
