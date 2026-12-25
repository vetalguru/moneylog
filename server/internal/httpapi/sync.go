package httpapi

import (
	"errors"
	"fmt"
	"net/http"

	"github.com/vetalguru/moneylog/server/internal/records"
	"github.com/vetalguru/moneylog/server/internal/store"
)

const (
	// syncBodyLimit fits 1000 operations with long notes.
	syncBodyLimit = 8 << 20
	maxSyncItems  = 1000
	maxSyncBooks  = 2
	// syncPage is the most records one response carries; more tells the
	// device to call again with the new cursor.
	syncPage = 1000
)

// The device may send back the read-only fields it got; they are ignored.
type pushRecord struct {
	records.Record
	AuthorUserID *int64 `json:"author_user_id"`
	ServerSeq    *int64 `json:"server_seq"`
}

type syncRequest struct {
	Since   *int64        `json:"since"`
	Books   []store.Book  `json:"books"`
	Records *[]pushRecord `json:"records"`
}

type syncResponse struct {
	Cursor  int64                `json:"cursor"`
	More    bool                 `json:"more"`
	Books   []store.Book         `json:"books"`
	Records []store.StoredRecord `json:"records"`
	Dropped []store.Key          `json:"dropped"`
}

type booksResponse struct {
	Books []store.Book `json:"books"`
}

func (a *api) invalid(w http.ResponseWriter, field, msg string) {
	a.fail(w, http.StatusUnprocessableEntity, apiError{Error: "invalid_field", Field: field, Message: msg})
}

// books lists the books the user may read. A device asks before its first
// sync, to take over the ids of books that already exist.
func (a *api) books(w http.ResponseWriter, r *http.Request) {
	u, _ := userFrom(r.Context())
	bs, err := a.store.Books(r.Context(), u)
	if err != nil {
		a.internal(w, err)
		return
	}
	a.writeJSON(w, http.StatusOK, booksResponse{Books: bs})
}

func (a *api) sync(w http.ResponseWriter, r *http.Request) {
	u, _ := userFrom(r.Context())
	var req syncRequest
	if !a.readJSON(w, r, syncBodyLimit, &req) {
		return
	}
	switch {
	case req.Since == nil:
		a.invalid(w, "since", "is required")
		return
	case *req.Since < 0:
		a.invalid(w, "since", "must be 0 or more")
		return
	case req.Records == nil:
		a.invalid(w, "records", "is required")
		return
	case len(*req.Records) > maxSyncItems:
		a.invalid(w, "records", fmt.Sprintf("must have at most %d items", maxSyncItems))
		return
	case len(req.Books) > maxSyncBooks:
		a.invalid(w, "books", fmt.Sprintf("must have at most %d items", maxSyncBooks))
		return
	}
	for i, b := range req.Books {
		if !records.ValidID(b.ID) {
			a.invalid(w, fmt.Sprintf("books[%d].id", i), "is not an id")
			return
		}
		if b.Kind != records.BookPersonal && b.Kind != records.BookFamily {
			a.invalid(w, fmt.Sprintf("books[%d].kind", i), "must be personal or family")
			return
		}
	}

	now := a.now()
	recs := make([]records.Record, len(*req.Records))
	for i, p := range *req.Records {
		if err := records.Validate(p.Record, now); err != nil {
			fe := err.Prefix(fmt.Sprintf("records[%d]", i))
			a.invalid(w, fe.Field, fe.Message)
			return
		}
		recs[i] = p.Record
	}

	res, err := a.store.Sync(r.Context(), u, *req.Since, req.Books, recs, syncPage, now)
	var se *store.SyncError
	switch {
	case errors.As(err, &se):
		a.invalid(w, se.Field, se.Message)
		return
	case err != nil:
		a.internal(w, err)
		return
	}
	a.writeJSON(w, http.StatusOK, syncResponse{
		Cursor: res.Cursor, More: res.More, Books: res.Books, Records: res.Records, Dropped: res.Dropped,
	})
}
