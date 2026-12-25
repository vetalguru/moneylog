package main

import (
	"bufio"
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"strings"
	"time"
	"unicode/utf8"

	"golang.org/x/term"

	"github.com/vetalguru/moneylog/server/internal/auth"
	"github.com/vetalguru/moneylog/server/internal/store"
)

const addUserUsage = "usage: moneylog adduser [-name NAME] [-household NAME | -household-id ID] LOGIN\n" +
	"The password is read from stdin.\n"

// addUser creates a user. Without -household-id it also creates a new
// household. The password comes from stdin: typed without echo on a
// terminal, or the first line of a pipe. It never goes on the command line,
// where other processes and the shell history could see it.
func addUser(ctx context.Context, args []string, stdin io.Reader, stdout, stderr io.Writer, dbPath string, now time.Time) int {
	fs := flag.NewFlagSet("adduser", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	name := fs.String("name", "", "display name (default: the login)")
	household := fs.String("household", "", "name of a new household (default: Home)")
	householdID := fs.Int64("household-id", 0, "id of an existing household")
	if err := fs.Parse(args); err != nil || fs.NArg() != 1 {
		fmt.Fprint(stderr, addUserUsage)
		return 2
	}
	if *household != "" && *householdID != 0 {
		fmt.Fprintln(stderr, "adduser: use -household or -household-id, not both")
		return 2
	}
	fail := func(err error) int {
		fmt.Fprintf(stderr, "adduser: %v\n", err)
		return 1
	}

	login, err := auth.NormalizeLogin(fs.Arg(0))
	if err != nil {
		return fail(err)
	}
	display := strings.TrimSpace(*name)
	if *name == "" {
		display = login
	}
	if n := utf8.RuneCountInString(display); n < 1 || n > 64 {
		return fail(errors.New("name must be 1 to 64 characters"))
	}
	hhName := strings.TrimSpace(*household)
	if hhName == "" {
		hhName = "Home"
	}
	if n := utf8.RuneCountInString(hhName); n > 64 {
		return fail(errors.New("household name must be 1 to 64 characters"))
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

	st, err := store.Open(ctx, dbPath)
	if err != nil {
		return fail(err)
	}
	defer st.Close()

	nu := store.NewUser{HouseholdID: *householdID, Login: login, DisplayName: display, PasswordHash: hash}
	var u store.User
	if *householdID == 0 {
		u, err = st.CreateHouseholdWithUser(ctx, hhName, nu, now)
	} else {
		u, err = st.CreateUser(ctx, nu, now)
	}
	switch {
	case errors.Is(err, store.ErrLoginTaken):
		return fail(fmt.Errorf("login %q is taken", login))
	case errors.Is(err, store.ErrNoHousehold):
		return fail(fmt.Errorf("household %d does not exist", *householdID))
	case err != nil:
		return fail(err)
	}
	if *householdID == 0 {
		fmt.Fprintf(stdout, "added user %q (id %d) to new household %d %q\n", u.Login, u.ID, u.HouseholdID, hhName)
	} else {
		fmt.Fprintf(stdout, "added user %q (id %d) to household %d\n", u.Login, u.ID, u.HouseholdID)
	}
	return 0
}

// readPassword reads the password without echo when stdin is a terminal
// (asking twice), or the first line otherwise.
func readPassword(stdin io.Reader, prompt io.Writer) (string, error) {
	if f, ok := stdin.(*os.File); ok && term.IsTerminal(int(f.Fd())) {
		fmt.Fprint(prompt, "Password: ")
		a, err := term.ReadPassword(int(f.Fd()))
		fmt.Fprintln(prompt)
		if err != nil {
			return "", err
		}
		fmt.Fprint(prompt, "Repeat password: ")
		b, err := term.ReadPassword(int(f.Fd()))
		fmt.Fprintln(prompt)
		if err != nil {
			return "", err
		}
		if string(a) != string(b) {
			return "", errors.New("passwords differ")
		}
		return string(a), nil
	}
	line, err := bufio.NewReader(stdin).ReadString('\n')
	if err != nil && !errors.Is(err, io.EOF) {
		return "", err
	}
	line = strings.TrimRight(line, "\r\n")
	if line == "" {
		return "", errors.New("no password on stdin")
	}
	return line, nil
}
