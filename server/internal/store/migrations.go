package store

// migrations are applied in order; the position in the slice + 1 is the
// schema version. Never edit or reorder an applied migration: add a new one.
var migrations = []string{
	// 1: households, users, tokens, children, events.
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

-- server_seq: one counter for children and events, so one cursor covers both.
CREATE TABLE seq (
	id    INTEGER PRIMARY KEY CHECK (id = 1),
	value INTEGER NOT NULL
);
INSERT INTO seq (id, value) VALUES (1, 0);

CREATE TABLE children (
	id           TEXT    PRIMARY KEY,
	household_id INTEGER NOT NULL REFERENCES households(id),
	name         TEXT    NOT NULL,
	birth_date   TEXT,
	sex          TEXT    CHECK (sex IN ('female', 'male')),
	updated_at   INTEGER NOT NULL,
	device_id    TEXT    NOT NULL,
	deleted      INTEGER NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1)),
	server_seq   INTEGER NOT NULL UNIQUE
);
CREATE INDEX children_household_seq ON children (household_id, server_seq);

CREATE TABLE events (
	id             TEXT    PRIMARY KEY,
	household_id   INTEGER NOT NULL REFERENCES households(id),
	child_id       TEXT    NOT NULL REFERENCES children(id),
	type           TEXT    NOT NULL CHECK (type IN ('feeding', 'sleep', 'diaper', 'walk', 'health')),
	started_at     INTEGER NOT NULL,
	ended_at       INTEGER,
	payload        TEXT    NOT NULL,
	author_user_id INTEGER NOT NULL REFERENCES users(id),
	device_id      TEXT    NOT NULL,
	updated_at     INTEGER NOT NULL,
	deleted        INTEGER NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1)),
	server_seq     INTEGER NOT NULL UNIQUE,
	CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE INDEX events_household_seq ON events (household_id, server_seq);
CREATE INDEX events_child_started ON events (child_id, started_at);
`,
	// 2: contacts (the pediatrician and others), synced like children.
	`
CREATE TABLE contacts (
	id           TEXT    PRIMARY KEY,
	household_id INTEGER NOT NULL REFERENCES households(id),
	name         TEXT    NOT NULL,
	role         TEXT    NOT NULL CHECK (role IN ('pediatrician', 'doctor', 'nurse', 'other')),
	phone        TEXT,
	telegram     TEXT,
	note         TEXT,
	updated_at   INTEGER NOT NULL,
	device_id    TEXT    NOT NULL,
	deleted      INTEGER NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1)),
	server_seq   INTEGER NOT NULL UNIQUE
);
CREATE INDEX contacts_household_seq ON contacts (household_id, server_seq);
`,
	// 3: photos attached to events. The file is uploaded on its own and
	// kept in the data directory; uploaded tells whether the server holds the
	// file of this version (sha256).
	`
CREATE TABLE photos (
	id           TEXT    PRIMARY KEY,
	household_id INTEGER NOT NULL REFERENCES households(id),
	event_id     TEXT    NOT NULL,
	taken_at     INTEGER NOT NULL,
	problem      INTEGER NOT NULL DEFAULT 0 CHECK (problem IN (0, 1)),
	note         TEXT,
	sha256       TEXT    NOT NULL,
	size         INTEGER NOT NULL CHECK (size > 0),
	uploaded     INTEGER NOT NULL DEFAULT 0 CHECK (uploaded IN (0, 1)),
	updated_at   INTEGER NOT NULL,
	device_id    TEXT    NOT NULL,
	deleted      INTEGER NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1)),
	server_seq   INTEGER NOT NULL UNIQUE
);
CREATE INDEX photos_household_seq ON photos (household_id, server_seq);
CREATE INDEX photos_event ON photos (event_id);
`, // 4: the "growth" event type. SQLite cannot change a CHECK, so the
	// events table is rebuilt with the same columns and indexes.
	`
CREATE TABLE events_new (
	id             TEXT    PRIMARY KEY,
	household_id   INTEGER NOT NULL REFERENCES households(id),
	child_id       TEXT    NOT NULL REFERENCES children(id),
	type           TEXT    NOT NULL CHECK (type IN ('feeding', 'sleep', 'diaper', 'walk', 'health', 'growth')),
	started_at     INTEGER NOT NULL,
	ended_at       INTEGER,
	payload        TEXT    NOT NULL,
	author_user_id INTEGER NOT NULL REFERENCES users(id),
	device_id      TEXT    NOT NULL,
	updated_at     INTEGER NOT NULL,
	deleted        INTEGER NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1)),
	server_seq     INTEGER NOT NULL UNIQUE,
	CHECK (ended_at IS NULL OR ended_at >= started_at)
);
INSERT INTO events_new (id, household_id, child_id, type, started_at, ended_at, payload,
		author_user_id, device_id, updated_at, deleted, server_seq)
	SELECT id, household_id, child_id, type, started_at, ended_at, payload,
		author_user_id, device_id, updated_at, deleted, server_seq FROM events;
DROP TABLE events;
ALTER TABLE events_new RENAME TO events;
CREATE INDEX events_household_seq ON events (household_id, server_seq);
CREATE INDEX events_child_started ON events (child_id, started_at);
`,
}
