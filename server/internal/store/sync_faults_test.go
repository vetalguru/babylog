package store

import (
	"context"
	"testing"

	"github.com/vetalguru/babylog/server/internal/events"
)

// countRows reads one count; the tests use it to prove a failed sync wrote
// nothing.
func countRows(t *testing.T, s *Store, q string) int {
	t.Helper()
	var n int
	if err := s.DB.QueryRow(q).Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

// A failure at any step of a sync (a broken sequence, a table that refuses
// writes or reads) fails the whole sync and leaves the database as it was:
// nothing a phone pushed in that request is half-applied.
func TestSyncFaultsRollBack(t *testing.T) {
	ctx := context.Background()
	contact := doctor(evID(31), "Dr", "s26", ms0, nil)
	// One push of every kind: new records and a newer version of child A and event 01.
	push := Push{
		Children: []events.Child{kid(kidA, "A2", "s26", ms0+1), kid(evID(40), "C", "s26", ms0)},
		Events:   []events.Event{sleep(evID(1), kidA, "s26", ms0, ms0+1), sleep(evID(41), kidA, "s26", ms0, ms0)},
		Contacts: []events.Contact{contact},
		Photos:   []events.Photo{pic(evID(42), evID(1), shaA, 1, "s26", ms0)},
	}
	refuse := func(table, op string) string {
		return `CREATE TRIGGER refuse_` + table + `_` + op + ` BEFORE ` + op + ` ON ` + table +
			` BEGIN SELECT RAISE(ABORT, 'disk full'); END`
	}
	cases := map[string][]string{
		"sequence row missing": {`DELETE FROM seq`},
		"children insert":      {refuse("children", "INSERT")},
		"children update":      {refuse("children", "UPDATE")},
		"events insert":        {refuse("events", "INSERT")},
		"events update":        {refuse("events", "UPDATE")},
		"contacts insert":      {refuse("contacts", "INSERT")},
		"photos insert":        {refuse("photos", "INSERT")},
		"children table gone":  {`PRAGMA foreign_keys = OFF`, `DROP TABLE photos`, `DROP TABLE events`, `DROP TABLE children`},
		"contacts table gone":  {`DROP TABLE contacts`},
		"photos table gone":    {`DROP TABLE photos`},
	}
	for name, sabotage := range cases {
		t.Run(name, func(t *testing.T) {
			f := photoFixture(t)
			before := countRows(t, f.s, `SELECT value FROM seq WHERE id = 1`)
			for _, q := range sabotage {
				if _, err := f.s.DB.Exec(q); err != nil {
					t.Fatalf("%s: %v", q, err)
				}
			}
			if _, err := f.s.SyncAll(ctx, f.dad, 0, push, 1000); err == nil {
				t.Fatal("sync succeeded on a broken database")
			}
			if name == "sequence row missing" {
				return // the counter itself is gone
			}
			if got := countRows(t, f.s, `SELECT value FROM seq WHERE id = 1`); got != before {
				t.Fatalf("sequence moved from %d to %d: a failed sync was half-applied", before, got)
			}
		})
	}
}

// Contacts get the same three-way merge as children and events: an older
// version loses and comes back, the same version is a no-op.
// The same rollback for the paths the push above doesn't reach: updates
// only, the read side (pull) and a payload that isn't JSON.
func TestSyncFaultsOtherPaths(t *testing.T) {
	ctx := context.Background()
	newerA := Push{Children: []events.Child{kid(kidA, "A2", "s26", ms0+1)}}
	newerEv := Push{Events: []events.Event{sleep(evID(1), kidA, "s26", ms0, ms0+1)}}
	cases := []struct {
		name     string
		sabotage []string
		push     Push
	}{
		{"child update, sequence row missing", []string{`DELETE FROM seq`}, newerA},
		{"event update, sequence row missing", []string{`DELETE FROM seq`}, newerEv},
		{"new event, sequence row missing", []string{`DELETE FROM seq`},
			Push{Events: []events.Event{sleep(evID(50), kidA, "s26", ms0, ms0)}}},
		{"events table gone", []string{`PRAGMA foreign_keys = OFF`, `DROP TABLE photos`, `DROP TABLE events`}, newerEv},
		{"pull: contacts table gone", []string{`DROP TABLE contacts`}, Push{}},
		{"pull: photos table gone", []string{`DROP TABLE photos`}, Push{}},
		{"pull: events table gone", []string{`PRAGMA foreign_keys = OFF`, `DROP TABLE photos`, `DROP TABLE events`}, Push{}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			f := photoFixture(t)
			for _, q := range c.sabotage {
				if _, err := f.s.DB.Exec(q); err != nil {
					t.Fatalf("%s: %v", q, err)
				}
			}
			if _, err := f.s.SyncAll(ctx, f.dad, 0, c.push, 1000); err == nil {
				t.Fatal("sync succeeded on a broken database")
			}
		})
	}

	// A payload that is not JSON is refused before anything is written.
	f := photoFixture(t)
	bad := sleep(evID(51), kidA, "s26", ms0, ms0)
	bad.Payload = []byte(`{"x":`)
	if _, err := f.s.SyncAll(ctx, f.dad, 0, Push{Events: []events.Event{bad}}, 1000); err == nil {
		t.Fatal("broken payload accepted")
	}
	if n := countRows(t, f.s, `SELECT count(*) FROM events`); n != 1 {
		t.Fatalf("%d events after a refused push, want 1", n)
	}
}

func TestSyncContactVersions(t *testing.T) {
	ctx := context.Background()
	f := newFixture(t)
	c := doctor(evID(31), "Dr A", "s26", ms0+10, nil)
	if _, err := f.s.SyncAll(ctx, f.dad, 0, Push{Contacts: []events.Contact{c}}, 1000); err != nil {
		t.Fatal(err)
	}
	same, err := f.s.SyncAll(ctx, f.mom, 0, Push{Contacts: []events.Contact{c}}, 1000)
	if err != nil || len(same.Contacts) != 1 || same.Contacts[0].Name != "Dr A" {
		t.Fatalf("same version: %+v %v", same.Contacts, err)
	}
	older := doctor(evID(31), "Dr old", "s26", ms0, nil)
	res, err := f.s.SyncAll(ctx, f.mom, 1_000_000, Push{Contacts: []events.Contact{older}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if len(res.Contacts) != 1 || res.Contacts[0].Name != "Dr A" {
		t.Fatalf("older version should lose and come back as Dr A, got %+v", res.Contacts)
	}
}
