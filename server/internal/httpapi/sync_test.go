package httpapi

import (
	"context"
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/vetalguru/moneylog/server/internal/auth"
	"github.com/vetalguru/moneylog/server/internal/store"
)

func tokenFor(t *testing.T, st *store.Store, u store.User) string {
	t.Helper()
	tok, sum, err := auth.NewToken()
	if err != nil {
		t.Fatal(err)
	}
	if err := st.CreateToken(context.Background(), u.ID, sum, "phone", fixedNow()); err != nil {
		t.Fatal(err)
	}
	return tok
}

func call(t *testing.T, method, url, tok, body string) (int, string) {
	t.Helper()
	req, err := http.NewRequest(method, url, strings.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	if tok != "" {
		req.Header.Set("Authorization", "Bearer "+tok)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	b, err := io.ReadAll(resp.Body)
	if err != nil {
		t.Fatal(err)
	}
	return resp.StatusCode, strings.TrimSuffix(string(b), "\n")
}

const person = `{"book":"fam","kind":"person","id":"partner","body":{"name":"Партнёр"},"updated_at":1797969600000,"device_id":"s26","deleted":false`

func TestSyncEndToEnd(t *testing.T) {
	srv, st := newServerDeps(t)
	tok := tokenFor(t, st, seedUser(t, st))

	if code, body := call(t, http.MethodGet, srv.URL+"/api/v1/books", tok, ""); code != 200 || body != `{"books":[]}` {
		t.Fatalf("books: %d %s", code, body)
	}
	code, body := call(t, http.MethodPost, srv.URL+"/api/v1/sync", tok,
		`{"since":0,"books":[{"id":"me","kind":"personal"},{"id":"fam","kind":"family"}],"records":[`+person+`}]}`)
	want := `{"cursor":1,"more":false,"books":[{"id":"me","kind":"personal"},{"id":"fam","kind":"family"}],"records":[` +
		person + `,"author_user_id":1,"server_seq":1}],"dropped":[]}`
	if code != 200 || body != want {
		t.Fatalf("push\n got %d %s\nwant 200 %s", code, body, want)
	}
	// The read-only fields may come back; the same version changes nothing.
	code, body = call(t, http.MethodPost, srv.URL+"/api/v1/sync", tok,
		`{"since":1,"records":[`+person+`,"author_user_id":1,"server_seq":1}]}`)
	want = `{"cursor":1,"more":false,"books":[{"id":"me","kind":"personal"},{"id":"fam","kind":"family"}],"records":[],"dropped":[]}`
	if code != 200 || body != want {
		t.Fatalf("again\n got %d %s\nwant 200 %s", code, body, want)
	}
}

func TestSyncRefused(t *testing.T) {
	srv, st := newServerDeps(t)
	tok := tokenFor(t, st, seedUser(t, st))
	many := `{"since":0,"records":[` + strings.TrimSuffix(strings.Repeat(person+"},", 1001), ",") + `]}`
	invalid := func(field, msg string) string {
		return `{"error":"invalid_field","field":"` + field + `","message":"` + msg + `"}`
	}
	for _, c := range []struct {
		name, tok, body string
		code            int
		want            string
	}{
		{"no token", "", `{}`, 401, `{"error":"unauthorized","message":"missing or unknown token"}`},
		{"no since", tok, `{"records":[]}`, 422, invalid("since", "is required")},
		{"negative since", tok, `{"since":-1,"records":[]}`, 422, invalid("since", "must be 0 or more")},
		{"no records", tok, `{"since":0}`, 422, invalid("records", "is required")},
		{"too many", tok, many, 422, invalid("records", "must have at most 1000 items")},
		{"three books", tok, `{"since":0,"books":[{},{},{}],"records":[]}`, 422, invalid("books", "must have at most 2 items")},
		{"book id", tok, `{"since":0,"books":[{"id":"","kind":"family"}],"records":[]}`, 422, invalid("books[0].id", "is not an id")},
		{"book kind", tok, `{"since":0,"books":[{"id":"x","kind":"work"}],"records":[]}`, 422, invalid("books[0].kind", "must be personal or family")},
		{"bad record", tok, `{"since":0,"records":[` + strings.Replace(person, "Партнёр", "", 1) + `}]}`, 422,
			invalid("records[0].body.name", "must be 1 to 64 characters, without spaces at the ends")},
		{"no such book", tok, `{"since":0,"records":[` + person + `}]}`, 422, invalid("records[0].book", "is not a book of yours")},
		{"unknown key", tok, `{"since":0,"records":[],"x":1}`, 400, `{"error":"bad_json","message":"json: unknown field \"x\""}`},
	} {
		t.Run(c.name, func(t *testing.T) {
			code, body := call(t, http.MethodPost, srv.URL+"/api/v1/sync", c.tok, c.body)
			if code != c.code || body != c.want {
				t.Fatalf("got %d %s\nwant %d %s", code, body, c.code, c.want)
			}
		})
	}
	var n int
	if err := st.DB.QueryRow(`SELECT (SELECT count(*) FROM books) + (SELECT count(*) FROM records)`).Scan(&n); err != nil || n != 0 {
		t.Fatalf("%d rows after refused syncs, %v", n, err)
	}
}

func TestLogoutEndsTheToken(t *testing.T) {
	srv, st := newServerDeps(t)
	u := seedUser(t, st)
	gone, stays := tokenFor(t, st, u), tokenFor(t, st, u)
	if code, body := call(t, http.MethodPost, srv.URL+"/api/v1/auth/logout", gone, ""); code != 204 || body != "" {
		t.Fatalf("logout: %d %s", code, body)
	}
	if code, _ := call(t, http.MethodGet, srv.URL+"/api/v1/books", gone, ""); code != 401 {
		t.Fatalf("the token still works: %d", code)
	}
	if code, _ := call(t, http.MethodGet, srv.URL+"/api/v1/books", stays, ""); code != 200 {
		t.Fatalf("the other device was signed out: %d", code)
	}
}

func TestBrokenDatabaseIsAnInternalError(t *testing.T) {
	srv, st := newServerDeps(t)
	tok := tokenFor(t, st, seedUser(t, st))
	st.Close()
	code, body := call(t, http.MethodGet, srv.URL+"/api/v1/books", tok, "")
	if code != 500 || body != `{"error":"internal"}` {
		t.Fatalf("got %d %s", code, body)
	}
}
