package httpapi

import (
	"context"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"sync/atomic"
	"testing"
	"time"

	"github.com/vetalguru/moneylog/server/internal/buildinfo"
	"github.com/vetalguru/moneylog/server/internal/store"
	"github.com/vetalguru/offline-sync/go/loginlimit"
)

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
	for i := range loginlimit.MaxFails {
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
	for range loginlimit.MaxFails {
		post(t, srv.URL+"/api/v1/auth/login", `{"login":"nobody","password":"x","device_name":"p"}`)
	}
	if resp, _ := post(t, srv.URL+"/api/v1/auth/login", `{"login":"nobody","password":"x","device_name":"p"}`); resp.StatusCode != http.StatusTooManyRequests {
		t.Fatalf("unknown login: %d, want 429", resp.StatusCode)
	}

	clock.Add(int64(loginlimit.Window))
	if resp, body := post(t, srv.URL+"/api/v1/auth/login", right); resp.StatusCode != http.StatusOK {
		t.Fatalf("after the window: %d %s", resp.StatusCode, body)
	}
	// The success cleared the count: nine more failures do not lock.
	for range loginlimit.MaxFails - 1 {
		post(t, srv.URL+"/api/v1/auth/login", wrong)
	}
	if resp, body := post(t, srv.URL+"/api/v1/auth/login", right); resp.StatusCode != http.StatusOK {
		t.Fatalf("after a success and nine failures: %d %s", resp.StatusCode, body)
	}
}
