package store

import (
	"context"
	"errors"
	"os"
	"path/filepath"
	"testing"
)

func TestBackupToCopiesEverythingWhileOpen(t *testing.T) {
	ctx := context.Background()
	s, _ := openTemp(t)
	hid, err := s.CreateHousehold(ctx, "Home", t0)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := s.CreateUser(ctx, NewUser{HouseholdID: hid, Login: "oleh", DisplayName: "Oleh", PasswordHash: "h"}, t0); err != nil {
		t.Fatal(err)
	}

	dst := filepath.Join(t.TempDir(), "copy.db")
	if err := s.BackupTo(ctx, dst); err != nil {
		t.Fatal(err)
	}
	// The store stays usable after the backup.
	if _, err := s.CreateHousehold(ctx, "Later", t0); err != nil {
		t.Fatal(err)
	}

	c, err := Open(ctx, dst)
	if err != nil {
		t.Fatal(err)
	}
	defer c.Close()
	var check string
	if err := c.DB.QueryRow(`PRAGMA integrity_check`).Scan(&check); err != nil || check != "ok" {
		t.Fatalf("integrity_check %q, %v", check, err)
	}
	var households, users int
	var login string
	if err := c.DB.QueryRow(`SELECT (SELECT count(*) FROM households), (SELECT count(*) FROM users), (SELECT login FROM users)`).Scan(&households, &users, &login); err != nil {
		t.Fatal(err)
	}
	if households != 1 || users != 1 || login != "oleh" {
		t.Fatalf("copy has %d households, %d users, login %q; want 1, 1, oleh", households, users, login)
	}
	if v, _ := c.SchemaVersion(ctx); v != LatestSchemaVersion() {
		t.Fatalf("copy schema %d, want %d", v, LatestSchemaVersion())
	}
	// No temporary file is left next to the copy.
	if _, err := os.Stat(dst + ".tmp"); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("temporary file left behind: %v", err)
	}
}

func TestBackupToRefusesToOverwrite(t *testing.T) {
	s, _ := openTemp(t)
	dst := filepath.Join(t.TempDir(), "copy.db")
	if err := os.WriteFile(dst, []byte("keep me"), 0o600); err != nil {
		t.Fatal(err)
	}
	err := s.BackupTo(context.Background(), dst)
	if !errors.Is(err, os.ErrExist) {
		t.Fatalf("err %v, want os.ErrExist", err)
	}
	b, _ := os.ReadFile(dst)
	if string(b) != "keep me" {
		t.Fatalf("existing file changed to %q", b)
	}
}
