package store

// migrations are applied in order; the position in the slice + 1 is the
// schema version. Never edit or reorder an applied migration: add a new one.
var migrations = []string{
	// 1: households, users, tokens, books, records and their history.
	`
CREATE TABLE households (
	id         INTEGER PRIMARY KEY,
	name       TEXT    NOT NULL CHECK (length(name) BETWEEN 1 AND 64),
	created_at INTEGER NOT NULL
);

CREATE TABLE users (
	id            INTEGER PRIMARY KEY,
	household_id  INTEGER NOT NULL REFERENCES households(id),
	login         TEXT    NOT NULL UNIQUE CHECK (length(login) BETWEEN 1 AND 64),
	display_name  TEXT    NOT NULL CHECK (length(display_name) BETWEEN 1 AND 64),
	password_hash TEXT    NOT NULL,
	created_at    INTEGER NOT NULL
);

CREATE TABLE tokens (
	id           INTEGER PRIMARY KEY,
	user_id      INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	token_hash   BLOB    NOT NULL UNIQUE CHECK (length(token_hash) = 32),
	device_name  TEXT    NOT NULL CHECK (length(device_name) BETWEEN 1 AND 64),
	created_at   INTEGER NOT NULL,
	last_used_at INTEGER NOT NULL
);

-- server_seq: one counter for all records, so one cursor covers them.
CREATE TABLE seq (
	id    INTEGER PRIMARY KEY CHECK (id = 1),
	value INTEGER NOT NULL
);
INSERT INTO seq (id, value) VALUES (1, 0);

-- A personal book belongs to one user and nobody else may read it; the
-- family book belongs to the household. One of each at most.
CREATE TABLE books (
	id            TEXT    PRIMARY KEY CHECK (length(id) BETWEEN 1 AND 64),
	household_id  INTEGER NOT NULL REFERENCES households(id),
	kind          TEXT    NOT NULL CHECK (kind IN ('personal', 'family')),
	owner_user_id INTEGER REFERENCES users(id),
	created_at    INTEGER NOT NULL,
	CHECK ((kind = 'personal') = (owner_user_id IS NOT NULL))
);
CREATE UNIQUE INDEX books_one_personal ON books (owner_user_id) WHERE kind = 'personal';
CREATE UNIQUE INDEX books_one_family ON books (household_id) WHERE kind = 'family';

CREATE TABLE records (
	book_id        TEXT    NOT NULL REFERENCES books(id),
	kind           TEXT    NOT NULL CHECK (length(kind) BETWEEN 1 AND 32),
	id             TEXT    NOT NULL,
	body           TEXT    NOT NULL,
	author_user_id INTEGER NOT NULL REFERENCES users(id),
	device_id      TEXT    NOT NULL,
	updated_at     INTEGER NOT NULL,
	deleted        INTEGER NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1)),
	server_seq     INTEGER NOT NULL UNIQUE,
	PRIMARY KEY (book_id, kind, id)
) WITHOUT ROWID;
CREATE INDEX records_book_seq ON records (book_id, server_seq);

-- Every version that was replaced, and every version that arrived too late
-- to count, so that nothing anyone recorded is lost.
CREATE TABLE history (
	n              INTEGER PRIMARY KEY,
	book_id        TEXT    NOT NULL REFERENCES books(id),
	kind           TEXT    NOT NULL,
	id             TEXT    NOT NULL,
	body           TEXT    NOT NULL,
	author_user_id INTEGER NOT NULL REFERENCES users(id),
	device_id      TEXT    NOT NULL,
	updated_at     INTEGER NOT NULL,
	deleted        INTEGER NOT NULL CHECK (deleted IN (0, 1)),
	reason         TEXT    NOT NULL CHECK (reason IN ('replaced', 'late')),
	kept_at        INTEGER NOT NULL
);
CREATE INDEX history_record ON history (book_id, kind, id);
`,
}
