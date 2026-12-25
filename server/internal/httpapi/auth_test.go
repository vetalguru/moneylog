package httpapi

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"regexp"
	"strings"
	"testing"

	"github.com/vetalguru/moneylog/server/internal/auth"
	"github.com/vetalguru/moneylog/server/internal/store"
)

// seedUser adds household "Home" and user maria / correct-horse.
func seedUser(t *testing.T, st *store.Store) store.User {
	t.Helper()
	ctx := context.Background()
	hid, err := st.CreateHousehold(ctx, "Home", fixedNow())
	if err != nil {
		t.Fatal(err)
	}
	hash, err := auth.HashPassword("correct-horse")
	if err != nil {
		t.Fatal(err)
	}
	u, err := st.CreateUser(ctx, store.NewUser{HouseholdID: hid, Login: "maria", DisplayName: "Марійка", PasswordHash: hash}, fixedNow())
	if err != nil {
		t.Fatal(err)
	}
	return u
}

func post(t *testing.T, url, body string) (*http.Response, string) {
	t.Helper()
	resp, err := http.Post(url, "application/json", strings.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(resp.Body)
	return resp, string(b)
}

func TestLoginOK(t *testing.T) {
	srv, st := newServerDeps(t)
	seedUser(t, st)

	resp, body := post(t, srv.URL+"/api/v1/auth/login",
		`{"login":"  Maria ","password":"correct-horse","device_name":"Pixel 9"}`)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("status %d, body %s", resp.StatusCode, body)
	}
	if ct := resp.Header.Get("Content-Type"); ct != "application/json" {
		t.Fatalf("content type %q", ct)
	}
	if cc := resp.Header.Get("Cache-Control"); cc != "no-store" {
		t.Fatalf("Cache-Control %q, want no-store", cc)
	}
	// Exact shape: no other keys.
	var raw map[string]json.RawMessage
	if err := json.Unmarshal([]byte(body), &raw); err != nil {
		t.Fatal(err)
	}
	if len(raw) != 2 || raw["token"] == nil || raw["user"] == nil {
		t.Fatalf("keys of %s, want exactly token and user", body)
	}
	var tok string
	if err := json.Unmarshal(raw["token"], &tok); err != nil {
		t.Fatal(err)
	}
	if !regexp.MustCompile(`^[A-Za-z0-9_-]{43}$`).MatchString(tok) {
		t.Fatalf("token %q", tok)
	}
	if got, want := string(raw["user"]), `{"id":1,"login":"maria","display_name":"Марійка","household_id":1}`; got != want {
		t.Fatalf("user %s, want %s", got, want)
	}

	// The server keeps only the SHA-256 of the token, with the device name.
	var stored []byte
	var device string
	if err := st.DB.QueryRow(`SELECT token_hash, device_name FROM tokens`).Scan(&stored, &device); err != nil {
		t.Fatal(err)
	}
	sum := auth.TokenHash(tok)
	if string(stored) != string(sum[:]) || device != "Pixel 9" {
		t.Fatalf("stored %x %q", stored, device)
	}
	if strings.Contains(string(stored), tok) {
		t.Fatal("token stored in clear")
	}
}

func TestLoginTwoDevicesGetTwoTokens(t *testing.T) {
	srv, st := newServerDeps(t)
	seedUser(t, st)
	var toks []string
	for _, d := range []string{"Pixel 8", "Pixel 9"} {
		resp, body := post(t, srv.URL+"/api/v1/auth/login",
			`{"login":"maria","password":"correct-horse","device_name":"`+d+`"}`)
		if resp.StatusCode != http.StatusOK {
			t.Fatalf("%s: %d %s", d, resp.StatusCode, body)
		}
		var r struct{ Token string }
		_ = json.Unmarshal([]byte(body), &r)
		toks = append(toks, r.Token)
	}
	if toks[0] == toks[1] {
		t.Fatal("two devices got the same token")
	}
	var n int
	_ = st.DB.QueryRow(`SELECT count(*) FROM tokens`).Scan(&n)
	if n != 2 {
		t.Fatalf("%d tokens stored, want 2", n)
	}
}

func TestLoginRejected(t *testing.T) {
	srv, st := newServerDeps(t)
	seedUser(t, st)
	const unauthorized = `{"error":"unauthorized","message":"wrong login or password"}` + "\n"
	cases := []struct {
		name, body string
		status     int
		want       string
	}{
		{"wrong password", `{"login":"maria","password":"correct-horsE","device_name":"x"}`, 401, unauthorized},
		{"unknown login", `{"login":"ivan","password":"correct-horse","device_name":"x"}`, 401, unauthorized},
		{"bad login chars", `{"login":"марійка","password":"correct-horse","device_name":"x"}`, 422,
			`{"error":"invalid_field","field":"login","message":"login must be 1 to 64 characters: a-z, 0-9, dot, dash, underscore"}` + "\n"},
		{"empty password", `{"login":"maria","password":"","device_name":"x"}`, 422,
			`{"error":"invalid_field","field":"password","message":"password must be 1 to 256 characters"}` + "\n"},
		{"long password", `{"login":"maria","password":"` + strings.Repeat("a", 257) + `","device_name":"x"}`, 422,
			`{"error":"invalid_field","field":"password","message":"password must be 1 to 256 characters"}` + "\n"},
		{"no device", `{"login":"maria","password":"correct-horse","device_name":"  "}`, 422,
			`{"error":"invalid_field","field":"device_name","message":"device_name must be 1 to 64 characters"}` + "\n"},
		{"long device", `{"login":"maria","password":"correct-horse","device_name":"` + strings.Repeat("я", 65) + `"}`, 422,
			`{"error":"invalid_field","field":"device_name","message":"device_name must be 1 to 64 characters"}` + "\n"},
		{"unknown key", `{"login":"maria","password":"correct-horse","device_name":"x","admin":true}`, 400,
			`{"error":"bad_json","message":"json: unknown field \"admin\""}` + "\n"},
		{"not json", `login=maria`, 400,
			`{"error":"bad_json","message":"invalid character 'l' looking for beginning of value"}` + "\n"},
		{"two objects", `{"login":"maria","password":"correct-horse","device_name":"x"}{}`, 400,
			`{"error":"bad_json","message":"one JSON object expected"}` + "\n"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			resp, body := post(t, srv.URL+"/api/v1/auth/login", c.body)
			if resp.StatusCode != c.status || body != c.want {
				t.Fatalf("got %d %s\nwant %d %s", resp.StatusCode, body, c.status, c.want)
			}
		})
	}
	var n int
	_ = st.DB.QueryRow(`SELECT count(*) FROM tokens`).Scan(&n)
	if n != 0 {
		t.Fatalf("%d tokens after failed sign-ins, want 0", n)
	}
}

func TestLoginBodyTooLarge(t *testing.T) {
	srv, st := newServerDeps(t)
	seedUser(t, st)
	big := `{"login":"maria","password":"` + strings.Repeat("a", 5000) + `","device_name":"x"}`
	resp, body := post(t, srv.URL+"/api/v1/auth/login", big)
	want := `{"error":"too_large","message":"request body is larger than 4096 bytes"}` + "\n"
	if resp.StatusCode != http.StatusRequestEntityTooLarge || body != want {
		t.Fatalf("got %d %s", resp.StatusCode, body)
	}
}

func TestLoginMethodNotAllowed(t *testing.T) {
	srv := newServer(t)
	resp, err := http.Get(srv.URL + "/api/v1/auth/login")
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusMethodNotAllowed {
		t.Fatalf("got %d", resp.StatusCode)
	}
}

func TestRequireUser(t *testing.T) {
	_, st := newServerDeps(t)
	u := seedUser(t, st)
	tok, sum, err := auth.NewToken()
	if err != nil {
		t.Fatal(err)
	}
	if err := st.CreateToken(context.Background(), u.ID, sum, "phone", fixedNow()); err != nil {
		t.Fatal(err)
	}

	a := &api{store: st, now: fixedNow}
	h := a.requireUser(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		got, ok := userFrom(r.Context())
		if !ok || got != u {
			t.Errorf("user in context %+v %v, want %+v", got, ok, u)
		}
		w.WriteHeader(http.StatusNoContent)
	}))

	const unauthorized = `{"error":"unauthorized","message":"missing or unknown token"}` + "\n"
	cases := []struct {
		name, header string
		status       int
		body         string
	}{
		{"valid", "Bearer " + tok, 204, ""},
		{"lower-case scheme", "bearer " + tok, 204, ""},
		{"no header", "", 401, unauthorized},
		{"basic", "Basic dmV0YWw6eA==", 401, unauthorized},
		{"unknown token", "Bearer " + strings.Repeat("A", 43), 401, unauthorized},
		{"empty token", "Bearer ", 401, unauthorized},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			req := httptest.NewRequest(http.MethodGet, "/api/v1/sync", nil)
			if c.header != "" {
				req.Header.Set("Authorization", c.header)
			}
			rec := httptest.NewRecorder()
			h.ServeHTTP(rec, req)
			if rec.Code != c.status || rec.Body.String() != c.body {
				t.Fatalf("got %d %q, want %d %q", rec.Code, rec.Body.String(), c.status, c.body)
			}
			if c.status == 401 && rec.Header().Get("WWW-Authenticate") != "Bearer" {
				t.Fatalf("WWW-Authenticate %q", rec.Header().Get("WWW-Authenticate"))
			}
		})
	}
}
