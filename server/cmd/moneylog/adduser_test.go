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

var now = time.Date(2026, 12, 22, 20, 0, 0, 0, time.UTC)

func runAddUser(t *testing.T, db string, stdin string, args ...string) (int, string, string) {
	t.Helper()
	var out, errb bytes.Buffer
	code := addUser(context.Background(), args, strings.NewReader(stdin), &out, &errb, db, now)
	return code, out.String(), errb.String()
}

func TestAddUserNewHouseholdThenSecondParent(t *testing.T) {
	db := filepath.Join(t.TempDir(), "moneylog.db")

	code, out, errOut := runAddUser(t, db, "correct-horse\n", "-name", "Марійка", "Maria")
	if code != 0 || errOut != "" {
		t.Fatalf("code %d, stderr %q", code, errOut)
	}
	if want := "added user \"maria\" (id 1) to new household 1 \"Home\"\n"; out != want {
		t.Fatalf("stdout %q, want %q", out, want)
	}

	code, out, errOut = runAddUser(t, db, "another-pass\r\n", "-household-id", "1", "ivan")
	if code != 0 || errOut != "" {
		t.Fatalf("code %d, stderr %q", code, errOut)
	}
	if want := "added user \"ivan\" (id 2) to household 1\n"; out != want {
		t.Fatalf("stdout %q, want %q", out, want)
	}

	st, err := store.Open(context.Background(), db)
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()
	for _, c := range []struct{ login, pw, name string }{
		{"maria", "correct-horse", "Марійка"},
		{"ivan", "another-pass", "ivan"},
	} {
		u, hash, err := st.UserByLogin(context.Background(), c.login)
		if err != nil {
			t.Fatal(err)
		}
		if u.HouseholdID != 1 || u.DisplayName != c.name {
			t.Errorf("%s: %+v", c.login, u)
		}
		ok, err := auth.VerifyPassword(c.pw, hash)
		if err != nil || !ok {
			t.Errorf("%s: password does not verify (%v)", c.login, err)
		}
		if strings.Contains(hash, c.pw) {
			t.Errorf("%s: password stored in clear", c.login)
		}
	}
}

func TestAddUserErrors(t *testing.T) {
	db := filepath.Join(t.TempDir(), "moneylog.db")
	if code, _, e := runAddUser(t, db, "correct-horse\n", "maria"); code != 0 {
		t.Fatalf("seed: %d %s", code, e)
	}
	cases := []struct {
		name, stdin string
		args        []string
		code        int
		stderr      string
	}{
		{"no login", "correct-horse\n", nil, 2,
			"usage: moneylog adduser [-name NAME] [-household NAME | -household-id ID] LOGIN\n" +
				"The password is read from stdin.\n"},
		{"two logins", "correct-horse\n", []string{"a", "b"}, 2,
			"usage: moneylog adduser [-name NAME] [-household NAME | -household-id ID] LOGIN\n" +
				"The password is read from stdin.\n"},
		{"both household flags", "correct-horse\n", []string{"-household", "X", "-household-id", "1", "a"}, 2,
			"adduser: use -household or -household-id, not both\n"},
		{"taken", "correct-horse\n", []string{"-household-id", "1", "MARIA"}, 1,
			"adduser: login \"maria\" is taken\n"},
		{"no household", "correct-horse\n", []string{"-household-id", "7", "oleh"}, 1,
			"adduser: household 7 does not exist\n"},
		{"bad login", "correct-horse\n", []string{"марійка"}, 1,
			"adduser: login must be 1 to 64 characters: a-z, 0-9, dot, dash, underscore\n"},
		{"short password", "1234567\n", []string{"oleh"}, 1,
			"adduser: password must be at least 8 characters\n"},
		{"no password", "", []string{"oleh"}, 1,
			"adduser: no password on stdin\n"},
		{"long name", "correct-horse\n", []string{"-name", strings.Repeat("я", 65), "oleh"}, 1,
			"adduser: name must be 1 to 64 characters\n"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			code, out, errOut := runAddUser(t, db, c.stdin, c.args...)
			if code != c.code || errOut != c.stderr || out != "" {
				t.Fatalf("got %d %q %q\nwant %d %q", code, out, errOut, c.code, c.stderr)
			}
		})
	}
	// Nothing was added by the failures.
	st, err := store.Open(context.Background(), db)
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()
	var users, households int
	_ = st.DB.QueryRow(`SELECT count(*) FROM users`).Scan(&users)
	_ = st.DB.QueryRow(`SELECT count(*) FROM households`).Scan(&households)
	if users != 1 || households != 1 {
		t.Fatalf("%d users, %d households after failures; want 1 and 1", users, households)
	}
}
