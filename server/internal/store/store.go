// Package store keeps the server's data in SQLite.
package store

import (
	"context"
	"time"

	"github.com/vetalguru/offline-sync/go/accounts"
	"github.com/vetalguru/offline-sync/go/sqlitedb"
)

// Store is the server's database, with the accounts' methods.
type Store struct {
	*accounts.Store
}

// The accounts' types and errors, under the names this package has had.
type (
	User     = accounts.User
	NewUser  = accounts.NewUser
	UserInfo = accounts.UserInfo
)

var (
	ErrNotFound    = accounts.ErrNotFound
	ErrLoginTaken  = accounts.ErrLoginTaken
	ErrNoHousehold = accounts.ErrNoHousehold
)

// Open opens (or creates) the database at path and brings its schema up to date.
func Open(ctx context.Context, path string) (*Store, error) {
	db, err := sqlitedb.Open(ctx, path, migrations)
	if err != nil {
		return nil, err
	}
	return &Store{&accounts.Store{DB: db}}, nil
}

// Close closes the database.
func (s *Store) Close() error { return s.DB.Close() }

// SchemaVersion returns the number of applied migrations.
func (s *Store) SchemaVersion(ctx context.Context) (int, error) { return s.DB.SchemaVersion(ctx) }

// LatestSchemaVersion is the version this binary migrates to.
func LatestSchemaVersion() int { return len(migrations) }

func ms(t time.Time) int64 { return t.UnixMilli() }
