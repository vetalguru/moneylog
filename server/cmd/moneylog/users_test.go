package main

import (
	"bytes"
	"context"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/vetalguru/moneylog/server/internal/auth"
	"github.com/vetalguru/moneylog/server/internal/store"
)

func run2(f func(stdin *strings.Reader, out, errb *bytes.Buffer) int, stdin string) (int, string, string) {
	var out, errb bytes.Buffer
	code := f(strings.NewReader(stdin), &out, &errb)
	return code, out.String(), errb.String()
}

func TestPasswdChangesThePasswordAndCanSignOut(t *testing.T) {
	ctx := context.Background()
	db := filepath.Join(t.TempDir(), "moneylog.db")
	if code, _, e := runAddUser(t, db, "old-password\n", "Maria"); code != 0 {
		t.Fatal(e)
	}
	st, err := store.Open(ctx, db)
	if err != nil {
		t.Fatal(err)
	}
	u, _, _ := st.UserByLogin(ctx, "maria")
	for i := range 2 {
		_, sum, _ := auth.NewToken()
		if err := st.CreateToken(ctx, u.ID, sum, "phone", now.Add(-time.Duration(i)*time.Hour)); err != nil {
			t.Fatal(err)
		}
	}
	st.Close()

	passwdRun := func(stdin string, args ...string) (int, string, string) {
		return run2(func(in *strings.Reader, out, errb *bytes.Buffer) int {
			return passwd(ctx, args, in, out, errb, db)
		}, stdin)
	}
	code, out, errOut := passwdRun("new-password\n", " MARIA ")
	if code != 0 || out != "password of \"maria\" changed; signed-in devices stay signed in\n" || errOut != "" {
		t.Fatalf("passwd: %d %q %q", code, out, errOut)
	}
	verify := func(pw string) bool {
		st, err := store.Open(ctx, db)
		if err != nil {
			t.Fatal(err)
		}
		defer st.Close()
		_, hash, err := st.UserByLogin(ctx, "maria")
		if err != nil {
			t.Fatal(err)
		}
		ok, err := auth.VerifyPassword(pw, hash)
		if err != nil {
			t.Fatal(err)
		}
		return ok
	}
	if !verify("new-password") || verify("old-password") {
		t.Fatal("the new password does not verify, or the old one still does")
	}
	devices := func() int {
		st, err := store.Open(ctx, db)
		if err != nil {
			t.Fatal(err)
		}
		defer st.Close()
		us, err := st.Users(ctx)
		if err != nil {
			t.Fatal(err)
		}
		return us[0].Devices
	}
	if d := devices(); d != 2 {
		t.Fatalf("%d devices after passwd, want 2", d)
	}

	code, out, _ = passwdRun("third-password\n", "-sign-out", "maria")
	if code != 0 || out != "password of \"maria\" changed; 2 devices signed out\n" {
		t.Fatalf("passwd -sign-out: %d %q", code, out)
	}
	if d := devices(); d != 0 {
		t.Fatalf("%d devices after -sign-out, want 0", d)
	}
}

func TestPasswdErrors(t *testing.T) {
	ctx := context.Background()
	db := filepath.Join(t.TempDir(), "moneylog.db")
	if code, _, e := runAddUser(t, db, "old-password\n", "maria"); code != 0 {
		t.Fatal(e)
	}
	for _, c := range []struct {
		name, stdin string
		args        []string
		code        int
		stderr      string
	}{
		{"no login", "x\n", nil, 2, passwdUsage},
		{"two logins", "x\n", []string{"a", "b"}, 2, passwdUsage},
		{"unknown", "new-password\n", []string{"nobody"}, 1, "passwd: no user \"nobody\"\n"},
		{"short", "short\n", []string{"maria"}, 1, "passwd: password must be"},
	} {
		code, _, errOut := run2(func(in *strings.Reader, out, errb *bytes.Buffer) int {
			return passwd(ctx, c.args, in, out, errb, db)
		}, c.stdin)
		if code != c.code || !strings.HasPrefix(errOut, c.stderr) {
			t.Errorf("%s: %d %q, want %d %q...", c.name, code, errOut, c.code, c.stderr)
		}
	}
}

func TestUsersLists(t *testing.T) {
	ctx := context.Background()
	db := filepath.Join(t.TempDir(), "moneylog.db")
	runAddUser(t, db, "correct-horse\n", "-name", "Марійка", "maria")
	runAddUser(t, db, "another-pass\n", "-household-id", "1", "ivan")
	st, err := store.Open(ctx, db)
	if err != nil {
		t.Fatal(err)
	}
	u, _, _ := st.UserByLogin(ctx, "ivan")
	_, sum, _ := auth.NewToken()
	if err := st.CreateToken(ctx, u.ID, sum, "s22", now); err != nil {
		t.Fatal(err)
	}
	st.Close()

	var out, errb bytes.Buffer
	if code := listUsers(ctx, &out, &errb, db); code != 0 {
		t.Fatalf("users: %d %s", code, errb.String())
	}
	want := "ID  HOUSEHOLD  LOGIN  NAME     DEVICES  LAST USED (UTC)\n" +
		"1   1          maria  Марійка  0        -\n" +
		"2   1          ivan   ivan     1        2026-12-22 20:00\n"
	if out.String() != want {
		t.Fatalf("users:\n%s\nwant:\n%s", out.String(), want)
	}
}
