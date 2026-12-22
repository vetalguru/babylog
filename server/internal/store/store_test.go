package store

import (
	"context"
	"database/sql"
	"path/filepath"
	"sort"
	"strings"
	"testing"
)

func openTemp(t *testing.T) (*Store, string) {
	t.Helper()
	path := filepath.Join(t.TempDir(), "babylog.db")
	s, err := Open(context.Background(), path)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { s.Close() })
	return s, path
}

func tables(t *testing.T, db *sql.DB) []string {
	t.Helper()
	rows, err := db.Query(`SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'`)
	if err != nil {
		t.Fatal(err)
	}
	defer rows.Close()
	var names []string
	for rows.Next() {
		var n string
		if err := rows.Scan(&n); err != nil {
			t.Fatal(err)
		}
		names = append(names, n)
	}
	sort.Strings(names)
	return names
}

func TestOpenCreatesLatestSchema(t *testing.T) {
	s, _ := openTemp(t)
	v, err := s.SchemaVersion(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	if v != 4 || LatestSchemaVersion() != 4 {
		t.Fatalf("schema version %d, latest %d, want 4 and 4", v, LatestSchemaVersion())
	}
	got := strings.Join(tables(t, s.DB), ",")
	want := "children,contacts,events,households,photos,schema_version,seq,tokens,users"
	if got != want {
		t.Fatalf("tables %q, want %q", got, want)
	}
}

func TestReopenKeepsDataAndVersion(t *testing.T) {
	s, path := openTemp(t)
	if _, err := s.DB.Exec(`INSERT INTO households (name, created_at) VALUES ('Home', 1)`); err != nil {
		t.Fatal(err)
	}
	s.Close()

	s2, err := Open(context.Background(), path)
	if err != nil {
		t.Fatal(err)
	}
	defer s2.Close()
	var name string
	if err := s2.DB.QueryRow(`SELECT name FROM households`).Scan(&name); err != nil {
		t.Fatal(err)
	}
	if name != "Home" {
		t.Fatalf("household %q after reopen, want Home", name)
	}
	if v, _ := s2.SchemaVersion(context.Background()); v != 4 {
		t.Fatalf("schema version %d after reopen, want 4", v)
	}
}

func TestPragmas(t *testing.T) {
	s, _ := openTemp(t)
	var fk int
	var mode string
	if err := s.DB.QueryRow(`PRAGMA foreign_keys`).Scan(&fk); err != nil {
		t.Fatal(err)
	}
	if err := s.DB.QueryRow(`PRAGMA journal_mode`).Scan(&mode); err != nil {
		t.Fatal(err)
	}
	if fk != 1 || mode != "wal" {
		t.Fatalf("foreign_keys=%d journal_mode=%q, want 1 and wal", fk, mode)
	}
}

func TestForeignKeysEnforced(t *testing.T) {
	s, _ := openTemp(t)
	_, err := s.DB.Exec(`INSERT INTO users (household_id, login, display_name, password_hash, created_at)
		VALUES (42, 'a', 'A', 'x', 1)`)
	if err == nil || !strings.Contains(err.Error(), "FOREIGN KEY") {
		t.Fatalf("insert with a missing household: err %v, want a FOREIGN KEY error", err)
	}
}

func TestEventChecks(t *testing.T) {
	s, _ := openTemp(t)
	mustExec(t, s.DB, `INSERT INTO households (id, name, created_at) VALUES (1, 'Home', 1)`)
	mustExec(t, s.DB, `INSERT INTO users (id, household_id, login, display_name, password_hash, created_at) VALUES (1, 1, 'a', 'A', 'x', 1)`)
	mustExec(t, s.DB, `INSERT INTO children (id, household_id, name, updated_at, device_id, server_seq) VALUES ('c1', 1, 'Baby', 1, 'd', 1)`)

	insert := func(typ string, started, ended any, seq int) error {
		_, err := s.DB.Exec(`INSERT INTO events (id, household_id, child_id, type, started_at, ended_at, payload, author_user_id, device_id, updated_at, server_seq)
			VALUES (?, 1, 'c1', ?, ?, ?, '{}', 1, 'd', 1, ?)`, typ+string(rune('0'+seq)), typ, started, ended, seq)
		return err
	}
	if err := insert("sleep", 100, 200, 2); err != nil {
		t.Fatalf("valid event rejected: %v", err)
	}
	if err := insert("sleep", 100, nil, 3); err != nil {
		t.Fatalf("running timer (no end) rejected: %v", err)
	}
	if err := insert("sleep", 200, 100, 4); err == nil {
		t.Fatal("event ending before it starts was accepted")
	}
	// The list of types is the rules' job (events.Validate); the table only
	// refuses an empty or overlong type.
	if err := insert("", 100, 200, 5); err == nil {
		t.Fatal("empty event type was accepted")
	}
	if err := insert(strings.Repeat("x", 33), 100, 200, 6); err == nil {
		t.Fatal("overlong event type was accepted")
	}
	if err := insert("walk", 100, 100, 3); err == nil {
		t.Fatal("duplicate server_seq was accepted")
	}
}

func TestFailedMigrationRollsBack(t *testing.T) {
	path := filepath.Join(t.TempDir(), "m.db")
	db, err := sql.Open("sqlite", "file:"+path)
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	ctx := context.Background()
	steps := []string{
		`CREATE TABLE a (x INTEGER);`,
		`CREATE TABLE b (y INTEGER); THIS IS NOT SQL;`,
	}
	if err := migrate(ctx, db, steps); err == nil || !strings.Contains(err.Error(), "migration 2") {
		t.Fatalf("err %v, want an error naming migration 2", err)
	}
	v, err := schemaVersion(ctx, db)
	if err != nil {
		t.Fatal(err)
	}
	if v != 1 {
		t.Fatalf("version %d after a failed migration 2, want 1", v)
	}
	if got := strings.Join(tables(t, db), ","); got != "a,schema_version" {
		t.Fatalf("tables %q, want a,schema_version (b rolled back)", got)
	}
}

func TestNewerDatabaseIsRefused(t *testing.T) {
	path := filepath.Join(t.TempDir(), "n.db")
	db, err := sql.Open("sqlite", "file:"+path)
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	ctx := context.Background()
	if err := migrate(ctx, db, []string{`CREATE TABLE a (x INTEGER);`, `CREATE TABLE b (x INTEGER);`}); err != nil {
		t.Fatal(err)
	}
	err = migrate(ctx, db, []string{`CREATE TABLE a (x INTEGER);`})
	if err == nil || !strings.Contains(err.Error(), "newer than this server") {
		t.Fatalf("err %v, want a refusal of a newer schema", err)
	}
}

func mustExec(t *testing.T, db *sql.DB, q string) {
	t.Helper()
	if _, err := db.Exec(q); err != nil {
		t.Fatalf("%s: %v", q, err)
	}
}

// A database made by the 0.1.0 server (schema 1) is upgraded in place and
// keeps its records.
func TestUpgradeFromSchema1(t *testing.T) {
	ctx := context.Background()
	path := filepath.Join(t.TempDir(), "babylog.db")
	db, err := sql.Open("sqlite", "file:"+path+"?_pragma=foreign_keys(1)")
	if err != nil {
		t.Fatal(err)
	}
	if err := migrate(ctx, db, migrations[:1]); err != nil {
		t.Fatal(err)
	}
	if _, err := db.Exec(`INSERT INTO households (name, created_at) VALUES ('Home', 1);
		UPDATE seq SET value = 41 WHERE id = 1;`); err != nil {
		t.Fatal(err)
	}
	db.Close()

	s, err := Open(ctx, path)
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	if v, _ := s.SchemaVersion(ctx); v != len(migrations) {
		t.Fatalf("schema version %d, want %d", v, len(migrations))
	}
	var name string
	var seq int64
	if err := s.DB.QueryRow(`SELECT (SELECT name FROM households), (SELECT value FROM seq)`).Scan(&name, &seq); err != nil {
		t.Fatal(err)
	}
	if name != "Home" || seq != 41 {
		t.Fatalf("after upgrade: household %q, seq %d; want Home, 41", name, seq)
	}
}

// Schema 4 rebuilds the events table so that new types need no migration:
// the records, their cursor and the indexes stay.
func TestUpgradeFromSchema3KeepsEvents(t *testing.T) {
	ctx := context.Background()
	path := filepath.Join(t.TempDir(), "babylog.db")
	db, err := sql.Open("sqlite", "file:"+path+"?_pragma=foreign_keys(1)")
	if err != nil {
		t.Fatal(err)
	}
	if err := migrate(ctx, db, migrations[:3]); err != nil {
		t.Fatal(err)
	}
	if _, err := db.Exec(`
		INSERT INTO households (id, name, created_at) VALUES (1, 'Home', 1);
		INSERT INTO users (id, household_id, login, display_name, password_hash, created_at)
			VALUES (1, 1, 'mom', 'Mom', 'x', 1);
		INSERT INTO children (id, household_id, name, updated_at, device_id, server_seq)
			VALUES ('c', 1, 'Kid', 1, 'd', 1);
		INSERT INTO events (id, household_id, child_id, type, started_at, ended_at, payload,
				author_user_id, device_id, updated_at, deleted, server_seq)
			VALUES ('e', 1, 'c', 'sleep', 10, 20, '{}', 1, 'd', 30, 1, 2);
		UPDATE seq SET value = 2 WHERE id = 1;`); err != nil {
		t.Fatal(err)
	}
	db.Close()

	s, err := Open(ctx, path)
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	var typ, payload string
	var started, ended, updated, deleted, seq int64
	if err := s.DB.QueryRow(`SELECT type, started_at, ended_at, payload, updated_at, deleted, server_seq
		FROM events WHERE id = 'e'`).Scan(&typ, &started, &ended, &payload, &updated, &deleted, &seq); err != nil {
		t.Fatal(err)
	}
	if typ != "sleep" || started != 10 || ended != 20 || payload != "{}" || updated != 30 || deleted != 1 || seq != 2 {
		t.Fatalf("after upgrade: %s %d %d %s %d %d %d", typ, started, ended, payload, updated, deleted, seq)
	}
	insert := `INSERT INTO events (id, household_id, child_id, type, started_at, ended_at, payload,
		author_user_id, device_id, updated_at, server_seq) VALUES (?, 1, 'c', ?, 5, 5, '{}', 1, 'd', 5, ?)`
	if _, err := s.DB.Exec(insert, "g", "growth", 3); err != nil {
		t.Fatalf("growth after upgrade: %v", err)
	}
	if _, err := s.DB.Exec(insert, "x", "", 4); err == nil {
		t.Fatal("an empty type was accepted")
	}
	var indexes int
	if err := s.DB.QueryRow(`SELECT count(*) FROM sqlite_master WHERE type = 'index'
		AND name IN ('events_household_seq', 'events_child_started')`).Scan(&indexes); err != nil {
		t.Fatal(err)
	}
	if indexes != 2 {
		t.Fatalf("%d of the 2 events indexes after upgrade", indexes)
	}
}
