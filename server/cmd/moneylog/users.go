package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"text/tabwriter"

	"github.com/vetalguru/moneylog/server/internal/auth"
	"github.com/vetalguru/moneylog/server/internal/store"
)

const passwdUsage = "usage: moneylog passwd [-sign-out] LOGIN\n" +
	"The new password is read from stdin. -sign-out also signs out every\n" +
	"phone and computer of that user.\n"

// passwd sets a user's password, read like adduser's: without echo on a
// terminal, or the first line of a pipe.
func passwd(ctx context.Context, args []string, stdin io.Reader, stdout, stderr io.Writer, dbPath string) int {
	fs := flag.NewFlagSet("passwd", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	signOut := fs.Bool("sign-out", false, "sign out every device of the user")
	if err := fs.Parse(args); err != nil || fs.NArg() != 1 {
		fmt.Fprint(stderr, passwdUsage)
		return 2
	}
	fail := func(err error) int {
		fmt.Fprintf(stderr, "passwd: %v\n", err)
		return 1
	}
	login, err := auth.NormalizeLogin(fs.Arg(0))
	if err != nil {
		return fail(err)
	}
	st, err := store.Open(ctx, dbPath)
	if err != nil {
		return fail(err)
	}
	defer st.Close()
	if _, _, err := st.UserByLogin(ctx, login); errors.Is(err, store.ErrNotFound) {
		return fail(fmt.Errorf("no user %q", login))
	} else if err != nil {
		return fail(err)
	}
	pw, err := readPassword(stdin, stderr)
	if err != nil {
		return fail(err)
	}
	if err := auth.ValidatePassword(pw); err != nil {
		return fail(err)
	}
	hash, err := auth.HashPassword(pw)
	if err != nil {
		return fail(err)
	}
	gone, err := st.SetPassword(ctx, login, hash, *signOut)
	if err != nil {
		return fail(err)
	}
	if *signOut {
		fmt.Fprintf(stdout, "password of %q changed; %d devices signed out\n", login, gone)
	} else {
		fmt.Fprintf(stdout, "password of %q changed; signed-in devices stay signed in\n", login)
	}
	return 0
}

// listUsers prints every user with the number of signed-in devices.
func listUsers(ctx context.Context, stdout, stderr io.Writer, dbPath string) int {
	st, err := store.Open(ctx, dbPath)
	if err != nil {
		fmt.Fprintf(stderr, "users: %v\n", err)
		return 1
	}
	defer st.Close()
	us, err := st.Users(ctx)
	if err != nil {
		fmt.Fprintf(stderr, "users: %v\n", err)
		return 1
	}
	w := tabwriter.NewWriter(stdout, 0, 0, 2, ' ', 0)
	fmt.Fprintln(w, "ID\tHOUSEHOLD\tLOGIN\tNAME\tDEVICES\tLAST USED (UTC)")
	for _, u := range us {
		last := "-"
		if !u.LastUsed.IsZero() {
			last = u.LastUsed.Format("2006-01-02 15:04")
		}
		fmt.Fprintf(w, "%d\t%d\t%s\t%s\t%d\t%s\n", u.ID, u.HouseholdID, u.Login, u.DisplayName, u.Devices, last)
	}
	if err := w.Flush(); err != nil {
		fmt.Fprintf(stderr, "users: %v\n", err)
		return 1
	}
	return 0
}
