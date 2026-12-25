package store

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"sort"
	"time"

	sqlite3 "modernc.org/sqlite/lib"

	"github.com/vetalguru/moneylog/server/internal/records"
	"github.com/vetalguru/offline-sync/go/sqlitedb"
)

// SyncError is a pushed book or record the server refuses; Field is its JSON
// path in the request, such as records[3].body.pair.
type SyncError struct {
	Field   string
	Message string
}

func (e *SyncError) Error() string { return e.Field + ": " + e.Message }

// Book is a book a user may read.
type Book struct {
	ID   string `json:"id"`
	Kind string `json:"kind"`
}

// StoredRecord is a record as the server keeps it.
type StoredRecord struct {
	records.Record
	AuthorUserID int64 `json:"author_user_id"`
	ServerSeq    int64 `json:"server_seq"`
}

// SyncResult is what the device gets back.
type SyncResult struct {
	Cursor  int64
	More    bool
	Books   []Book
	Records []StoredRecord
	// Dropped are pushed records that were not stored and that the server
	// has no version of: the new half of an operation whose other half was
	// changed later elsewhere. The device removes them.
	Dropped []Key
}

// Key names a record: its id is unique only inside a book and kind.
type Key struct {
	Book string `json:"book"`
	Kind string `json:"kind"`
	ID   string `json:"id"`
}

func keyOf(r records.Record) Key { return Key{r.Book, r.Kind, r.ID} }

// newer orders two versions of one record: the later updated_at wins, and
// on a tie the larger device_id. 0 means the same version.
func newer(updA int64, devA string, updB int64, devB string) int {
	switch {
	case updA > updB:
		return 1
	case updA < updB:
		return -1
	case devA > devB:
		return 1
	case devA < devB:
		return -1
	}
	return 0
}

// Books returns the books u may read: their own and the household's.
func (s *Store) Books(ctx context.Context, u User) ([]Book, error) {
	return booksOf(ctx, s.DB, u)
}

type querier interface {
	QueryContext(ctx context.Context, query string, args ...any) (*sql.Rows, error)
	QueryRowContext(ctx context.Context, query string, args ...any) *sql.Row
}

func booksOf(ctx context.Context, q querier, u User) ([]Book, error) {
	rows, err := q.QueryContext(ctx, `SELECT id, kind FROM books
		WHERE household_id = ? AND (owner_user_id IS NULL OR owner_user_id = ?)
		ORDER BY kind DESC`, u.HouseholdID, u.ID)
	if err != nil {
		return nil, fmt.Errorf("books: %w", err)
	}
	defer rows.Close()
	out := []Book{}
	for rows.Next() {
		var b Book
		if err := rows.Scan(&b.ID, &b.Kind); err != nil {
			return nil, fmt.Errorf("books: %w", err)
		}
		out = append(out, b)
	}
	return out, rows.Err()
}

// Sync registers the pushed books, applies the pushed records in one
// transaction, then returns up to limit records of the books u may read
// with server_seq greater than since, in that order. Pushed records that
// lost to the server's version come back too, so the device can correct
// itself. Any refused book or record refuses the whole sync. The records
// must already be valid (records.Validate).
//
// The two halves of an operation that touches both books are decided
// together: if one of them lost, neither is applied. After that the halves
// must agree (records.CheckPair).
func (s *Store) Sync(ctx context.Context, u User, since int64, books []Book, recs []records.Record, limit int, now time.Time) (SyncResult, error) {
	tx, err := s.DB.BeginTx(ctx, nil)
	if err != nil {
		return SyncResult{}, fmt.Errorf("begin: %w", err)
	}
	defer tx.Rollback()

	if err := pushBooks(ctx, tx, u, books, now); err != nil {
		return SyncResult{}, err
	}
	mine, err := booksOf(ctx, tx, u)
	if err != nil {
		return SyncResult{}, err
	}
	lost, err := pushRecords(ctx, tx, u, mine, recs, now)
	if err != nil {
		return SyncResult{}, err
	}
	res, err := pull(ctx, tx, mine, since, limit)
	if err != nil {
		return SyncResult{}, err
	}
	res.Books = mine
	if err := addLost(ctx, tx, &res, lost); err != nil {
		return SyncResult{}, err
	}
	if err := tx.Commit(); err != nil {
		return SyncResult{}, fmt.Errorf("commit: %w", err)
	}
	return res, nil
}

// pushBooks adds the books the server does not know yet. A device that has
// kept books on its own must take over the ids of the books that exist here
// before its first sync (GET /api/v1/books).
func pushBooks(ctx context.Context, tx *sql.Tx, u User, books []Book, now time.Time) error {
	mine, err := booksOf(ctx, tx, u)
	if err != nil {
		return err
	}
	byID, byKind := map[string]string{}, map[string]string{}
	for _, b := range mine {
		byID[b.ID], byKind[b.Kind] = b.Kind, b.ID
	}
	for i, b := range books {
		field := fmt.Sprintf("books[%d]", i)
		if kind, known := byID[b.ID]; known {
			if kind != b.Kind {
				return &SyncError{Field: field + ".kind", Message: "differs from the book's kind"}
			}
			continue
		}
		if _, has := byKind[b.Kind]; has {
			return &SyncError{Field: field + ".id", Message: "you already have a " + b.Kind + " book"}
		}
		var owner *int64
		if b.Kind == records.BookPersonal {
			owner = &u.ID
		}
		_, err := tx.ExecContext(ctx, `INSERT INTO books (id, household_id, kind, owner_user_id, created_at)
			VALUES (?, ?, ?, ?, ?)`, b.ID, u.HouseholdID, b.Kind, owner, ms(now))
		if sqlitedb.Code(err) == sqlite3.SQLITE_CONSTRAINT_PRIMARYKEY {
			return &SyncError{Field: field + ".id", Message: "is used by another book"}
		}
		if err != nil {
			return fmt.Errorf("add book: %w", err)
		}
		byID[b.ID], byKind[b.Kind] = b.Kind, b.ID
	}
	return nil
}

// pushed is one record of the request against what the server has.
type pushed struct {
	i    int
	rec  records.Record
	tx   *records.Tx   // the parsed body of an operation
	have *StoredRecord // the server's version, or nil
	cmp  int           // newer(pushed, have); 1 without have
}

func pushRecords(ctx context.Context, tx *sql.Tx, u User, mine []Book, recs []records.Record, now time.Time) ([]Key, error) {
	readable := map[string]bool{}
	for _, b := range mine {
		readable[b.ID] = true
	}
	all := make([]*pushed, 0, len(recs))
	byKey := map[Key]*pushed{}
	for i, r := range recs {
		field := fmt.Sprintf("records[%d]", i)
		if !readable[r.Book] {
			return nil, &SyncError{Field: field + ".book", Message: "is not a book of yours"}
		}
		if byKey[keyOf(r)] != nil {
			return nil, &SyncError{Field: field + ".id", Message: "is sent twice"}
		}
		p := &pushed{i: i, rec: r, cmp: 1}
		if r.Kind == records.KindTx {
			t, err := records.ParseTx(r.Body)
			if err != nil {
				return nil, &SyncError{Field: field + ".body", Message: err.Error()}
			}
			p.tx = &t
		}
		have, err := one(ctx, tx, keyOf(r))
		if err != nil {
			return nil, err
		}
		if have != nil {
			p.have, p.cmp = have, newer(r.UpdatedAt, r.DeviceID, have.UpdatedAt, have.DeviceID)
		}
		all = append(all, p)
		byKey[keyOf(r)] = p
	}

	// A half that lost takes the other half with it.
	for _, p := range all {
		if o := byKey[Key{pairOf(p), records.KindTx, p.rec.ID}]; o != nil && p.cmp < 0 && o.cmp > 0 {
			o.cmp = -1
		}
	}

	var lost []Key
	for _, p := range all {
		switch {
		case p.cmp == 0:
			continue
		case p.cmp < 0:
			if err := keep(ctx, tx, StoredRecord{Record: p.rec, AuthorUserID: u.ID}, "late", now); err != nil {
				return nil, err
			}
			lost = append(lost, keyOf(p.rec))
			continue
		case p.have != nil:
			if err := keep(ctx, tx, *p.have, "replaced", now); err != nil {
				return nil, err
			}
		}
		if err := put(ctx, tx, u, p.rec); err != nil {
			return nil, err
		}
	}
	for _, p := range all {
		if err := checkPair(ctx, tx, p); err != nil {
			return nil, err
		}
	}
	return lost, nil
}

func pairOf(p *pushed) string {
	if p.tx == nil {
		return ""
	}
	return p.tx.Pair
}

// checkPair looks at the operation as it now stands in both books.
func checkPair(ctx context.Context, tx *sql.Tx, p *pushed) error {
	if p.tx == nil || p.cmp <= 0 {
		return nil
	}
	field := fmt.Sprintf("records[%d].body", p.i)
	pairs := map[string]bool{p.tx.Pair: true}
	if p.have != nil {
		// The version this one replaced had another half: it may not be left alone.
		old, err := records.ParseTx(p.have.Body)
		if err != nil {
			return fmt.Errorf("stored operation %s: %w", p.rec.ID, err)
		}
		pairs[old.Pair] = true
	}
	delete(pairs, "")
	for book := range pairs {
		other, err := one(ctx, tx, Key{book, records.KindTx, p.rec.ID})
		if err != nil {
			return err
		}
		if book != p.tx.Pair {
			if other != nil && !other.Deleted {
				return &SyncError{Field: field + ".pair", Message: "leaves the other half alone"}
			}
			continue
		}
		if other == nil {
			return &SyncError{Field: field + ".pair", Message: "the other half is missing"}
		}
		o, err := records.ParseTx(other.Body)
		if err != nil {
			return fmt.Errorf("stored operation %s: %w", p.rec.ID, err)
		}
		if p.rec.Deleted && o.Pair == "" {
			continue // the operation went on without this half
		}
		if other.Deleted != p.rec.Deleted {
			return &SyncError{Field: field + ".pair", Message: "only one half is deleted"}
		}
		if fe := records.CheckPair(p.rec.Book, *p.tx, book, o); fe != nil {
			fe = fe.Prefix(field)
			return &SyncError{Field: fe.Field, Message: fe.Message}
		}
	}
	return nil
}

const recordCols = `book_id, kind, id, body, author_user_id, device_id, updated_at, deleted, server_seq`

type rowScanner interface{ Scan(dest ...any) error }

func scanRecord(r rowScanner) (StoredRecord, error) {
	var x StoredRecord
	var body string
	err := r.Scan(&x.Book, &x.Kind, &x.ID, &body, &x.AuthorUserID, &x.DeviceID, &x.UpdatedAt, &x.Deleted, &x.ServerSeq)
	x.Body = json.RawMessage(body)
	return x, err
}

// one returns the stored record, or nil.
func one(ctx context.Context, q querier, k Key) (*StoredRecord, error) {
	r, err := scanRecord(q.QueryRowContext(ctx, `SELECT `+recordCols+` FROM records
		WHERE book_id = ? AND kind = ? AND id = ?`, k.Book, k.Kind, k.ID))
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, fmt.Errorf("record: %w", err)
	}
	return &r, nil
}

func put(ctx context.Context, tx *sql.Tx, u User, r records.Record) error {
	var body bytes.Buffer
	if err := json.Compact(&body, r.Body); err != nil {
		return fmt.Errorf("body: %w", err)
	}
	var seq int64
	if err := tx.QueryRowContext(ctx, `UPDATE seq SET value = value + 1 WHERE id = 1 RETURNING value`).Scan(&seq); err != nil {
		return fmt.Errorf("next seq: %w", err)
	}
	_, err := tx.ExecContext(ctx, `INSERT INTO records (`+recordCols+`) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT (book_id, kind, id) DO UPDATE SET body = excluded.body, author_user_id = excluded.author_user_id,
			device_id = excluded.device_id, updated_at = excluded.updated_at, deleted = excluded.deleted,
			server_seq = excluded.server_seq`,
		r.Book, r.Kind, r.ID, body.String(), u.ID, r.DeviceID, r.UpdatedAt, r.Deleted, seq)
	if err != nil {
		return fmt.Errorf("put record: %w", err)
	}
	return nil
}

// keep adds a version to the history. A late version sent again is kept once.
func keep(ctx context.Context, tx *sql.Tx, r StoredRecord, reason string, now time.Time) error {
	_, err := tx.ExecContext(ctx, `
		INSERT INTO history (book_id, kind, id, body, author_user_id, device_id, updated_at, deleted, reason, kept_at)
		SELECT ?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10
		WHERE NOT EXISTS (SELECT 1 FROM history WHERE book_id = ?1 AND kind = ?2 AND id = ?3
			AND device_id = ?6 AND updated_at = ?7)`,
		r.Book, r.Kind, r.ID, string(r.Body), r.AuthorUserID, r.DeviceID, r.UpdatedAt, r.Deleted, reason, ms(now))
	if err != nil {
		return fmt.Errorf("keep history: %w", err)
	}
	return nil
}

// pull returns up to limit records of the books after since.
func pull(ctx context.Context, tx *sql.Tx, books []Book, since int64, limit int) (SyncResult, error) {
	res := SyncResult{Cursor: since, Records: []StoredRecord{}, Dropped: []Key{}}
	for _, b := range books {
		rows, err := tx.QueryContext(ctx, `SELECT `+recordCols+` FROM records
			WHERE book_id = ? AND server_seq > ? ORDER BY server_seq LIMIT ?`, b.ID, since, limit+1)
		if err != nil {
			return res, fmt.Errorf("pull: %w", err)
		}
		for rows.Next() {
			r, err := scanRecord(rows)
			if err != nil {
				rows.Close()
				return res, fmt.Errorf("pull: %w", err)
			}
			res.Records = append(res.Records, r)
		}
		rows.Close()
		if err := rows.Err(); err != nil {
			return res, fmt.Errorf("pull: %w", err)
		}
	}
	sort.Slice(res.Records, func(a, b int) bool { return res.Records[a].ServerSeq < res.Records[b].ServerSeq })
	if len(res.Records) > limit {
		res.More = true
		res.Records = res.Records[:limit]
	}
	if n := len(res.Records); n > 0 {
		res.Cursor = res.Records[n-1].ServerSeq
	}
	return res, nil
}

// addLost appends the server's version of pushed records that lost, unless
// the pull already holds them, or names them dropped when there is none.
func addLost(ctx context.Context, tx *sql.Tx, res *SyncResult, lost []Key) error {
	have := map[Key]bool{}
	for _, r := range res.Records {
		have[keyOf(r.Record)] = true
	}
	for _, k := range lost {
		if have[k] {
			continue
		}
		r, err := one(ctx, tx, k)
		if err != nil {
			return err
		}
		if r == nil {
			res.Dropped = append(res.Dropped, k)
			continue
		}
		res.Records = append(res.Records, *r)
	}
	sort.SliceStable(res.Records, func(a, b int) bool { return res.Records[a].ServerSeq < res.Records[b].ServerSeq })
	return nil
}
