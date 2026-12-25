package httpapi

import (
	"context"
	"fmt"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"sync/atomic"
	"testing"
	"time"

	"github.com/vetalguru/moneylog/server/internal/buildinfo"
	"github.com/vetalguru/moneylog/server/internal/store"
)

func TestLimiterCountsFailuresInTheWindow(t *testing.T) {
	l := newLoginLimiter()
	t0 := fixedNow()
	for i := range loginMaxFails - 1 {
		l.fail("maria", t0.Add(time.Duration(i)*time.Second))
	}
	if w := l.wait("maria", t0.Add(time.Minute)); w != 0 {
		t.Fatalf("after %d failures: wait %v, want 0", loginMaxFails-1, w)
	}
	l.fail("maria", t0.Add(time.Minute))
	// The tenth failure blocks until the first one leaves the window.
	if w := l.wait("maria", t0.Add(2*time.Minute)); w != loginWindow-2*time.Minute {
		t.Fatalf("wait %v, want %v", w, loginWindow-2*time.Minute)
	}
	if w := l.wait("ivan", t0.Add(2*time.Minute)); w != 0 {
		t.Fatalf("another login waits %v", w)
	}
	if w := l.wait("maria", t0.Add(loginWindow)); w != 0 {
		t.Fatalf("once the first failure is old: wait %v, want 0", w)
	}
	l.reset("maria")
	if w := l.wait("maria", t0.Add(2*time.Minute)); w != 0 {
		t.Fatalf("after a reset: wait %v", w)
	}
}

func TestLimiterStaysBounded(t *testing.T) {
	l := newLoginLimiter()
	t0 := fixedNow()
	for i := range loginMaxKeys + 5 {
		l.fail(fmt.Sprintf("user%d", i), t0)
	}
	if n := len(l.fails); n > loginMaxKeys {
		t.Fatalf("%d logins kept, at most %d", n, loginMaxKeys)
	}
	// Old entries go first: an hour later, every key has expired.
	l.fail("late", t0.Add(time.Hour))
	if n := len(l.fails); n > loginMaxKeys {
		t.Fatalf("%d logins kept", n)
	}
}

// Ten wrong passwords lock the login for the rest of the window, even with
// the right password; then it signs in, and a success clears the count.
func TestLoginLockedAfterTenWrongPasswords(t *testing.T) {
	var clock atomic.Int64
	clock.Store(fixedNow().UnixNano())
	now := func() time.Time { return time.Unix(0, clock.Load()).UTC() }
	st, err := store.Open(context.Background(), filepath.Join(t.TempDir(), "moneylog.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { st.Close() })
	srv := httptest.NewServer(NewHandler(buildinfo.Info{APIVersion: "v1"}, slog.New(slog.DiscardHandler), st, now))
	t.Cleanup(srv.Close)
	seedUser(t, st)

	const wrong = `{"login":"maria","password":"wrong","device_name":"p"}`
	const right = `{"login":"maria","password":"correct-horse","device_name":"p"}`
	for i := range loginMaxFails {
		if resp, body := post(t, srv.URL+"/api/v1/auth/login", wrong); resp.StatusCode != http.StatusUnauthorized {
			t.Fatalf("try %d: %d %s", i+1, resp.StatusCode, body)
		}
	}
	resp, body := post(t, srv.URL+"/api/v1/auth/login", right)
	if resp.StatusCode != http.StatusTooManyRequests ||
		body != `{"error":"too_many_attempts","message":"too many wrong passwords: try again later"}`+"\n" {
		t.Fatalf("locked: %d %s", resp.StatusCode, body)
	}
	if ra := resp.Header.Get("Retry-After"); ra != "900" {
		t.Fatalf("Retry-After %q, want 900", ra)
	}
	// Unknown logins count the same, so a guess does not tell which exist.
	for range loginMaxFails {
		post(t, srv.URL+"/api/v1/auth/login", `{"login":"nobody","password":"x","device_name":"p"}`)
	}
	if resp, _ := post(t, srv.URL+"/api/v1/auth/login", `{"login":"nobody","password":"x","device_name":"p"}`); resp.StatusCode != http.StatusTooManyRequests {
		t.Fatalf("unknown login: %d, want 429", resp.StatusCode)
	}

	clock.Add(int64(loginWindow))
	if resp, body := post(t, srv.URL+"/api/v1/auth/login", right); resp.StatusCode != http.StatusOK {
		t.Fatalf("after the window: %d %s", resp.StatusCode, body)
	}
	// The success cleared the count: nine more failures do not lock.
	for range loginMaxFails - 1 {
		post(t, srv.URL+"/api/v1/auth/login", wrong)
	}
	if resp, body := post(t, srv.URL+"/api/v1/auth/login", right); resp.StatusCode != http.StatusOK {
		t.Fatalf("after a success and nine failures: %d %s", resp.StatusCode, body)
	}
}
