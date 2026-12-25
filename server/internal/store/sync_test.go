package store

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"testing"
	"time"

	"github.com/vetalguru/moneylog/server/internal/records"
)

var (
	ctx = context.Background()
	at  = time.Date(2026, 12, 25, 8, 0, 0, 0, time.UTC)
)

const (
	mine     = "book-maria"
	partners = "book-partner"
	family   = "book-family"
)

type home struct {
	t       *testing.T
	s       *Store
	maria   User
	partner User
	cursors map[int64]int64
}

func newHome(t *testing.T) *home {
	t.Helper()
	s, _ := openTemp(t)
	v, err := s.CreateHouseholdWithUser(ctx, "Home", NewUser{Login: "maria", DisplayName: "Maria", PasswordHash: "x"}, at)
	if err != nil {
		t.Fatal(err)
	}
	w, err := s.CreateUser(ctx, NewUser{HouseholdID: v.HouseholdID, Login: "partner", DisplayName: "Partner", PasswordHash: "x"}, at)
	if err != nil {
		t.Fatal(err)
	}
	h := &home{t: t, s: s, maria: v, partner: w, cursors: map[int64]int64{}}
	if _, err := h.sync(v, []Book{{mine, "personal"}, {family, "family"}}); err != nil {
		t.Fatal(err)
	}
	if _, err := h.sync(w, []Book{{partners, "personal"}}); err != nil {
		t.Fatal(err)
	}
	return h
}

// sync pushes and pulls everything new for the user.
func (h *home) sync(u User, books []Book, recs ...records.Record) (SyncResult, error) {
	res, err := h.s.Sync(ctx, u, h.cursors[u.ID], books, recs, 1000, at)
	if err == nil {
		h.cursors[u.ID] = res.Cursor
	}
	return res, err
}

func (h *home) must(u User, recs ...records.Record) SyncResult {
	h.t.Helper()
	res, err := h.sync(u, nil, recs...)
	if err != nil {
		h.t.Fatal(err)
	}
	return res
}

func (h *home) refused(u User, want string, recs ...records.Record) {
	h.t.Helper()
	before := h.count("records")
	_, err := h.sync(u, nil, recs...)
	var se *SyncError
	if !errors.As(err, &se) || err.Error() != want {
		h.t.Fatalf("got %v, want %s", err, want)
	}
	if after := h.count("records"); after != before {
		h.t.Fatalf("a refused sync stored %d records", after-before)
	}
}

func (h *home) count(table string) int {
	h.t.Helper()
	var n int
	if err := h.s.DB.QueryRow(`SELECT count(*) FROM ` + table).Scan(&n); err != nil {
		h.t.Fatal(err)
	}
	return n
}

func rec(book, kind, id string, upd int64, body any) records.Record {
	b, err := json.Marshal(body)
	if err != nil {
		panic(err)
	}
	r := records.Record{Book: book, Kind: kind, ID: id, Body: b, UpdatedAt: at.UnixMilli() + upd, DeviceID: "phone"}
	if err := records.Validate(r, at); err != nil {
		panic(err)
	}
	return r
}

func hryvnias(acc string, v int64) records.Line {
	return records.Line{Acc: acc, Amount: v, Currency: "UAH", Value: v}
}

// purchase is a family purchase from my card: both halves.
func purchase(id string, upd, sum int64) []records.Record {
	own := records.Tx{Type: "expense", Date: "2026-12-25", Pair: family,
		Lines: []records.Line{hryvnias("a:card", -sum), hryvnias("s:back:"+mine, sum)}}
	common := records.Tx{Type: "expense", Date: "2026-12-25", Pair: mine, Payer: mine,
		Lines: []records.Line{hryvnias("c:food", sum), hryvnias("s:back:"+mine, -sum)}}
	return []records.Record{rec(mine, "tx", id, upd, own), rec(family, "tx", id, upd, common)}
}

func ids(res SyncResult) string {
	out := make([]string, 0, len(res.Records))
	for _, r := range res.Records {
		out = append(out, r.Book+"/"+r.ID)
	}
	return strings.Join(out, " ")
}

func TestSyncSendsOnlyMyBooks(t *testing.T) {
	h := newHome(t)
	h.must(h.maria, purchase("t1", 0, 860)...)
	h.must(h.maria, rec(mine, "setting", "secret", 0, records.Setting{Value: "gift"}))

	if got := ids(h.must(h.partner)); got != family+"/t1" {
		t.Fatalf("the partner got %q, want only the family half", got)
	}
	h.refused(h.partner, "records[0].book: is not a book of yours", rec(mine, "setting", "x", 0, records.Setting{}))
	bs, err := h.s.Books(ctx, h.partner)
	if err != nil {
		t.Fatal(err)
	}
	if len(bs) != 2 || bs[0].ID != partners || bs[1].ID != family {
		t.Fatalf("the partner's books %v", bs)
	}
}

func TestAnotherHouseholdSeesNothing(t *testing.T) {
	h := newHome(t)
	h.must(h.maria, purchase("t1", 0, 860)...)
	other, err := h.s.CreateHouseholdWithUser(ctx, "Next door", NewUser{Login: "neighbour", DisplayName: "N", PasswordHash: "x"}, at)
	if err != nil {
		t.Fatal(err)
	}
	res := h.must(other)
	if len(res.Books) != 0 || len(res.Records) != 0 {
		t.Fatalf("a neighbour got %+v", res)
	}
	h.refused(other, "records[0].book: is not a book of yours", purchase("t2", 0, 1)...)
	if _, err := h.sync(other, []Book{{family, "family"}}); err == nil || err.Error() != "books[0].id: is used by another book" {
		t.Fatalf("taking a book over: %v", err)
	}
}

func TestBooksOneOfEachKind(t *testing.T) {
	h := newHome(t)
	for _, c := range []struct {
		b    Book
		want string
	}{
		{Book{"another", "personal"}, "books[0].id: you already have a personal book"},
		{Book{"another", "family"}, "books[0].id: you already have a family book"},
		{Book{mine, "family"}, "books[0].kind: differs from the book's kind"},
	} {
		if _, err := h.sync(h.maria, []Book{c.b}); err == nil || err.Error() != c.want {
			t.Errorf("%v: got %v, want %s", c.b, err, c.want)
		}
	}
	// Saying the same again changes nothing.
	if _, err := h.sync(h.maria, []Book{{mine, "personal"}, {family, "family"}}); err != nil {
		t.Fatal(err)
	}
	if n := h.count("books"); n != 3 {
		t.Fatalf("%d books, want 3", n)
	}
}

func TestLaterChangeWins(t *testing.T) {
	h := newHome(t)
	h.must(h.maria, purchase("t1", 0, 860)...)
	h.must(h.maria, purchase("t1", 1000, 900)...)
	// A device that was offline sends an older change: it gets the newer one back.
	res := h.must(h.maria, purchase("t1", 500, 100)...)
	if ids(res) != mine+"/t1 "+family+"/t1" || len(res.Dropped) != 0 {
		t.Fatalf("got %q, dropped %v", ids(res), res.Dropped)
	}
	for _, r := range res.Records {
		if !strings.Contains(string(r.Body), "900") {
			t.Fatalf("the older change won: %s", r.Body)
		}
	}
	// Both the replaced and the late version are kept.
	var reasons string
	if err := h.s.DB.QueryRow(`SELECT group_concat(reason, ',') FROM (SELECT reason FROM history WHERE book_id = ? ORDER BY n)`, mine).Scan(&reasons); err != nil {
		t.Fatal(err)
	}
	if reasons != "replaced,late" {
		t.Fatalf("history %q", reasons)
	}
	h.must(h.maria, purchase("t1", 500, 100)...)
	if n := h.count("history"); n != 4 {
		t.Fatalf("%d versions kept after the same late change came again, want 4", n)
	}
}

func TestSameTimeLargerDeviceWins(t *testing.T) {
	h := newHome(t)
	set := func(dev, v string) records.Record {
		r := rec(mine, "setting", "s", 0, records.Setting{Value: v})
		r.DeviceID = dev
		return r
	}
	h.must(h.maria, set("b", "from b"))
	h.must(h.maria, set("a", "from a"))
	got, err := one(ctx, h.s.DB, Key{mine, "setting", "s"})
	if err != nil || !strings.Contains(string(got.Body), "from b") {
		t.Fatalf("got %+v, %v", got, err)
	}
}

func TestSendingAgainChangesNothing(t *testing.T) {
	h := newHome(t)
	h.must(h.maria, purchase("t1", 0, 860)...)
	if res := h.must(h.maria, purchase("t1", 0, 860)...); len(res.Records) != 0 {
		t.Fatalf("got %q back", ids(res))
	}
	if n := h.count("history"); n != 0 {
		t.Fatalf("%d versions in the history", n)
	}
}

// The partner changes the family half later than my own change, which has not
// arrived yet. Taking only one half of mine would leave the books in
// disagreement, so neither is taken.
func TestHalvesAreDecidedTogether(t *testing.T) {
	h := newHome(t)
	h.must(h.maria, purchase("t1", 0, 860)...)
	theirs := purchase("t1", 2000, 860)[1]
	theirs.Body = json.RawMessage(strings.Replace(string(theirs.Body), "c:food", "c:home", 1))
	h.must(h.partner, theirs)

	res := h.must(h.maria, purchase("t1", 1000, 500)...)
	if got := ids(res); got != mine+"/t1 "+family+"/t1" {
		t.Fatalf("got %q, want both halves back", got)
	}
	for _, r := range res.Records {
		if !strings.Contains(string(r.Body), "860") {
			t.Fatalf("%s took the change: %s", r.Book, r.Body)
		}
	}
}

// An operation that was only the family's gets a personal half on one device
// while another changes it later: the new half has no version to go back to.
func TestNewHalfOfALateChangeIsDropped(t *testing.T) {
	h := newHome(t)
	alone := func(upd int64) records.Record {
		return rec(family, "tx", "t1", upd, records.Tx{Type: "expense", Date: "2026-12-25", Payer: partners,
			Lines: []records.Line{hryvnias("c:food", 10), hryvnias("s:back:"+partners, -10)}})
	}
	h.must(h.maria, alone(0))
	h.must(h.partner, alone(2000))
	res := h.must(h.maria, purchase("t1", 1000, 10)...)
	if len(res.Dropped) != 1 || res.Dropped[0] != (Key{mine, "tx", "t1"}) {
		t.Fatalf("dropped %v", res.Dropped)
	}
}

func TestHalvesMustAgree(t *testing.T) {
	h := newHome(t)
	p := purchase("t1", 0, 860)
	h.refused(h.maria, "records[0].body.pair: the other half is missing", p[0])
	h.refused(h.maria, "records[0].body.lines: do not agree with the other half", p[0], purchase("t1", 0, 850)[1])

	h.must(h.maria, p...)
	h.refused(h.partner, "records[0].body.lines: do not agree with the other half", purchase("t1", 1, 850)[1])

	gone := purchase("t1", 2, 860)
	gone[0].Deleted = true
	h.refused(h.maria, "records[0].body.pair: only one half is deleted", gone[0])
	gone[1].Deleted = true
	h.must(h.maria, gone...)

	// A purchase that turns out to be all mine: the family half goes too.
	h.must(h.maria, purchase("t2", 0, 100)...)
	own := rec(mine, "tx", "t2", 1, records.Tx{Type: "expense", Date: "2026-12-25",
		Lines: []records.Line{hryvnias("a:card", -100), hryvnias("c:fun", 100)}})
	h.refused(h.maria, "records[0].body.pair: leaves the other half alone", own)
	half := purchase("t2", 1, 100)[1]
	half.Deleted = true
	h.must(h.maria, own, half)
}

func TestOneRecordOnceInAPush(t *testing.T) {
	h := newHome(t)
	r := rec(mine, "setting", "s", 0, records.Setting{})
	h.refused(h.maria, "records[1].id: is sent twice", r, r)
}

func TestPagesNeverSkip(t *testing.T) {
	h := newHome(t)
	var all []records.Record
	for i := range 25 {
		all = append(all, purchase(fmt.Sprintf("t%02d", i), 0, 100)...)
	}
	h.must(h.maria, all...)
	seen := map[string]bool{}
	var since int64
	for pages := 1; ; pages++ {
		res, err := h.s.Sync(ctx, h.maria, since, nil, nil, 7, at)
		if err != nil {
			t.Fatal(err)
		}
		for _, r := range res.Records {
			seen[r.Book+r.ID] = true
		}
		since = res.Cursor
		if !res.More {
			if pages != 8 {
				t.Fatalf("%d pages, want 8", pages)
			}
			break
		}
	}
	if len(seen) != 50 {
		t.Fatalf("%d records, want 50", len(seen))
	}
}

func TestClosedDatabase(t *testing.T) {
	h := newHome(t)
	h.s.Close()
	if _, err := h.sync(h.maria, nil); err == nil {
		t.Fatal("a sync on a closed database succeeded")
	}
	if _, err := h.s.Books(ctx, h.maria); err == nil {
		t.Fatal("books on a closed database succeeded")
	}
	if err := h.s.DeleteToken(ctx, [32]byte{}); err == nil {
		t.Fatal("a sign-out on a closed database succeeded")
	}
}
