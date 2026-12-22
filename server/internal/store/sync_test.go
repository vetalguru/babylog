package store

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"testing"

	"github.com/vetalguru/babylog/server/internal/events"
)

const (
	ms0  = int64(1797969600000) // 2026-12-22T20:00:00Z
	kidA = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
	kidB = "6a6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
)

func evID(n int) string { return fmt.Sprintf("00000000-0000-4000-8000-%012d", n) }

type fixture struct {
	s          *Store
	dad, mom   User
	otherHouse User
}

func newFixture(t *testing.T) fixture {
	t.Helper()
	ctx := context.Background()
	s, _ := openTemp(t)
	dad, err := s.CreateHouseholdWithUser(ctx, "Home", NewUser{Login: "dad", DisplayName: "Dad", PasswordHash: "h"}, t0)
	if err != nil {
		t.Fatal(err)
	}
	mom, err := s.CreateUser(ctx, NewUser{HouseholdID: dad.HouseholdID, Login: "mom", DisplayName: "Mom", PasswordHash: "h"}, t0)
	if err != nil {
		t.Fatal(err)
	}
	other, err := s.CreateHouseholdWithUser(ctx, "Neighbours", NewUser{Login: "neighbour", DisplayName: "N", PasswordHash: "h"}, t0)
	if err != nil {
		t.Fatal(err)
	}
	return fixture{s: s, dad: dad, mom: mom, otherHouse: other}
}

func kid(id, name, device string, updated int64) events.Child {
	return events.Child{ID: id, Name: name, DeviceID: device, UpdatedAt: updated}
}

func sleep(id, child, device string, start, updated int64) events.Event {
	return events.Event{ID: id, ChildID: child, Type: "sleep", StartedAt: start,
		Payload: json.RawMessage(`{}`), DeviceID: device, UpdatedAt: updated}
}

// summary prints a result compactly so tests compare one exact string.
func summary(r SyncResult) string {
	out := fmt.Sprintf("cursor=%d more=%v", r.Cursor, r.More)
	for _, c := range r.Children {
		out += fmt.Sprintf(" | child %s %q %s@%d seq=%d del=%v", c.ID[:4], c.Name, c.DeviceID, c.UpdatedAt, c.ServerSeq, c.Deleted)
	}
	for _, e := range r.Events {
		end := "nil"
		if e.EndedAt != nil {
			end = fmt.Sprint(*e.EndedAt)
		}
		out += fmt.Sprintf(" | event %s %s child=%s end=%s %s %s@%d by=%d seq=%d del=%v",
			e.ID[len(e.ID)-2:], e.Type, e.ChildID[:4], end, e.Payload, e.DeviceID, e.UpdatedAt, e.AuthorUserID, e.ServerSeq, e.Deleted)
	}
	for _, c := range r.Contacts {
		out += fmt.Sprintf(" | contact %s %q %s phone=%s tg=%s %s@%d seq=%d del=%v",
			c.ID[len(c.ID)-2:], c.Name, c.Role, deref(c.Phone), deref(c.Telegram), c.DeviceID, c.UpdatedAt, c.ServerSeq, c.Deleted)
	}
	for _, p := range r.Photos {
		out += fmt.Sprintf(" | photo %s event=%s problem=%v note=%s sha=%s size=%d up=%v %s@%d seq=%d del=%v",
			p.ID[len(p.ID)-2:], p.EventID[len(p.EventID)-2:], p.Problem, deref(p.Note), p.SHA256[:4], p.Size, p.Uploaded,
			p.DeviceID, p.UpdatedAt, p.ServerSeq, p.Deleted)
	}
	if len(r.StalePhotoFiles) > 0 {
		out += fmt.Sprintf(" | stale %v", r.StalePhotoFiles)
	}
	return out
}

func deref(p *string) string {
	if p == nil {
		return "nil"
	}
	return *p
}

func mustSync(t *testing.T, s *Store, u User, since int64, cs []events.Child, es []events.Event) SyncResult {
	t.Helper()
	r, err := s.Sync(context.Background(), u, since, cs, es, 1000)
	if err != nil {
		t.Fatal(err)
	}
	return r
}

func TestSyncFirstPushAndPull(t *testing.T) {
	f := newFixture(t)
	r := mustSync(t, f.s, f.dad, 0,
		[]events.Child{kid(kidA, "Малыш", "s26", ms0)},
		[]events.Event{sleep(evID(1), kidA, "s26", ms0-3600_000, ms0)})
	want := `cursor=2 more=false | child 5f6e "Малыш" s26@1797969600000 seq=1 del=false` +
		` | event 01 sleep child=5f6e end=nil {} s26@1797969600000 by=1 seq=2 del=false`
	if got := summary(r); got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}

	// The other phone of the household pulls the same records.
	r = mustSync(t, f.s, f.mom, 0, nil, nil)
	if got := summary(r); got != want {
		t.Fatalf("mom's pull\n got %s\nwant %s", got, want)
	}
	// And nothing newer after the cursor.
	r = mustSync(t, f.s, f.mom, 2, nil, nil)
	if got := summary(r); got != "cursor=2 more=false" {
		t.Fatalf("after cursor: %s", got)
	}
}

func TestSyncHouseholdIsolation(t *testing.T) {
	f := newFixture(t)
	mustSync(t, f.s, f.dad, 0, []events.Child{kid(kidA, "A", "s26", ms0)},
		[]events.Event{sleep(evID(1), kidA, "s26", ms0, ms0)})

	// The neighbours see nothing of it.
	r := mustSync(t, f.s, f.otherHouse, 0, nil, nil)
	if got := summary(r); got != "cursor=0 more=false" {
		t.Fatalf("neighbours see %s", got)
	}
	// They can neither overwrite the child nor attach events to it.
	_, err := f.s.Sync(context.Background(), f.otherHouse, 0, []events.Child{kid(kidA, "Mine", "x", ms0+1)}, nil, 1000)
	var se *SyncError
	if !errors.As(err, &se) || se.Field != "children[0].id" || se.Message != "is used by another household" {
		t.Fatalf("overwrite child: %v", err)
	}
	_, err = f.s.Sync(context.Background(), f.otherHouse, 0, nil, []events.Event{sleep(evID(2), kidA, "x", ms0, ms0)}, 1000)
	if !errors.As(err, &se) || se.Field != "events[0].child_id" || se.Message != "is not a child of this household" {
		t.Fatalf("event on their child: %v", err)
	}
	_, err = f.s.Sync(context.Background(), f.otherHouse, 0,
		[]events.Child{kid(kidB, "B", "x", ms0)},
		[]events.Event{sleep(evID(1), kidB, "x", ms0, ms0+5)}, 1000)
	if !errors.As(err, &se) || se.Field != "events[0].id" || se.Message != "is used by another household" {
		t.Fatalf("overwrite event: %v", err)
	}
	// A refused sync changes nothing, not even the part before the error.
	r = mustSync(t, f.s, f.otherHouse, 0, nil, nil)
	if got := summary(r); got != "cursor=0 more=false" {
		t.Fatalf("neighbours after refused syncs: %s", got)
	}
	r = mustSync(t, f.s, f.dad, 0, nil, nil)
	want := `cursor=2 more=false | child 5f6e "A" s26@1797969600000 seq=1 del=false` +
		` | event 01 sleep child=5f6e end=nil {} s26@1797969600000 by=1 seq=2 del=false`
	if got := summary(r); got != want {
		t.Fatalf("dad's data changed\n got %s\nwant %s", got, want)
	}
}

func TestSyncConflictRules(t *testing.T) {
	f := newFixture(t)
	mustSync(t, f.s, f.dad, 0, []events.Child{kid(kidA, "A", "s22", ms0)}, []events.Event{sleep(evID(1), kidA, "s22", ms0, ms0)})

	// Later updated_at wins: mom stops the sleep.
	stop := sleep(evID(1), kidA, "s26", ms0, ms0+1000)
	end := ms0 + 900_000
	stop.EndedAt = &end
	r := mustSync(t, f.s, f.mom, 2, nil, []events.Event{stop})
	want := `cursor=3 more=false | event 01 sleep child=5f6e end=1797970500000 {} s26@1797969601000 by=2 seq=3 del=false`
	if got := summary(r); got != want {
		t.Fatalf("later wins\n got %s\nwant %s", got, want)
	}

	// An older change loses; the server's version comes back so the phone
	// can correct itself, without moving the cursor.
	old := sleep(evID(1), kidA, "s22", ms0, ms0+500)
	r = mustSync(t, f.s, f.dad, 3, nil, []events.Event{old})
	if got := summary(r); got != want {
		t.Fatalf("older loses\n got %s\nwant %s", got, want)
	}

	// Same updated_at: the larger device_id wins ("s26" > "s22").
	tieLow := sleep(evID(1), kidA, "s22", ms0, ms0+1000)
	r = mustSync(t, f.s, f.dad, 3, nil, []events.Event{tieLow})
	if got := summary(r); got != want {
		t.Fatalf("tie, smaller device\n got %s\nwant %s", got, want)
	}
	tieHigh := sleep(evID(1), kidA, "s27", ms0, ms0+1000)
	r = mustSync(t, f.s, f.dad, 3, nil, []events.Event{tieHigh})
	want = `cursor=4 more=false | event 01 sleep child=5f6e end=nil {} s27@1797969601000 by=1 seq=4 del=false`
	if got := summary(r); got != want {
		t.Fatalf("tie, larger device\n got %s\nwant %s", got, want)
	}

	// Sending the same version twice changes nothing.
	r = mustSync(t, f.s, f.dad, 4, nil, []events.Event{tieHigh})
	if got := summary(r); got != "cursor=4 more=false" {
		t.Fatalf("repeat: %s", got)
	}

	// A delete is a change like any other.
	del := tieHigh
	del.UpdatedAt = ms0 + 2000
	del.Deleted = true
	r = mustSync(t, f.s, f.mom, 4, nil, []events.Event{del})
	want = `cursor=5 more=false | event 01 sleep child=5f6e end=nil {} s27@1797969602000 by=2 seq=5 del=true`
	if got := summary(r); got != want {
		t.Fatalf("delete\n got %s\nwant %s", got, want)
	}

	// The same rules hold for children.
	r = mustSync(t, f.s, f.mom, 5, []events.Child{kid(kidA, "Аня", "s26", ms0+3000)}, nil)
	want = `cursor=6 more=false | child 5f6e "Аня" s26@1797969603000 seq=6 del=false`
	if got := summary(r); got != want {
		t.Fatalf("child update\n got %s\nwant %s", got, want)
	}
	r = mustSync(t, f.s, f.dad, 6, []events.Child{kid(kidA, "A", "s22", ms0+2999)}, nil)
	if got := summary(r); got != want {
		t.Fatalf("older child loses\n got %s\nwant %s", got, want)
	}
}

func TestSyncUnknownChild(t *testing.T) {
	f := newFixture(t)
	_, err := f.s.Sync(context.Background(), f.dad, 0, nil, []events.Event{sleep(evID(1), kidB, "s26", ms0, ms0)}, 1000)
	var se *SyncError
	if !errors.As(err, &se) || se.Field != "events[0].child_id" || se.Message != "is not a child of this household" {
		t.Fatalf("got %v", err)
	}
}

func TestSyncPaging(t *testing.T) {
	f := newFixture(t)
	evs := []events.Event{}
	for i := 1; i <= 5; i++ {
		evs = append(evs, sleep(evID(i), kidA, "s26", ms0+int64(i), ms0))
	}
	if _, err := f.s.Sync(context.Background(), f.dad, 0, []events.Child{kid(kidA, "A", "s26", ms0)}, evs, 1000); err != nil {
		t.Fatal(err)
	}
	// 6 records (seq 1..6), 4 per page.
	r, err := f.s.Sync(context.Background(), f.mom, 0, nil, nil, 4)
	if err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprintf("cursor=%d more=%v children=%d events=%d", r.Cursor, r.More, len(r.Children), len(r.Events)); got != "cursor=4 more=true children=1 events=3" {
		t.Fatalf("page 1: %s", got)
	}
	r, err = f.s.Sync(context.Background(), f.mom, r.Cursor, nil, nil, 4)
	if err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprintf("cursor=%d more=%v children=%d events=%d first=%d", r.Cursor, r.More, len(r.Children), len(r.Events), r.Events[0].ServerSeq); got != "cursor=6 more=false children=0 events=2 first=5" {
		t.Fatalf("page 2: %s", got)
	}
}

func TestSyncPayloadAndTimesRoundTrip(t *testing.T) {
	f := newFixture(t)
	e := events.Event{ID: evID(9), ChildID: kidA, Type: "feeding", StartedAt: ms0,
		Payload: json.RawMessage(` {"kind":"formula","amount_ml":120} `), DeviceID: "s26", UpdatedAt: ms0}
	end := ms0 + 600_000
	e.EndedAt = &end
	r := mustSync(t, f.s, f.dad, 0, []events.Child{kid(kidA, "A", "s26", ms0)}, []events.Event{e})
	got := r.Events[0]
	if string(got.Payload) != `{"kind":"formula","amount_ml":120}` || *got.EndedAt != end || got.StartedAt != ms0 {
		t.Fatalf("round trip: %s %d %d", got.Payload, *got.EndedAt, got.StartedAt)
	}
}

func doctor(id, name, device string, updated int64, phone *string) events.Contact {
	return events.Contact{ID: id, Name: name, Role: "pediatrician", Phone: phone, DeviceID: device, UpdatedAt: updated}
}

func str(s string) *string { return &s }

func TestSyncContacts(t *testing.T) {
	ctx := context.Background()
	f := newFixture(t)
	// Dad adds the child, a sleep and the pediatrician in one sync.
	r, err := f.s.SyncAll(ctx, f.dad, 0, Push{
		Children: []events.Child{kid(kidA, "A", "s26", ms0)},
		Events:   []events.Event{sleep(evID(1), kidA, "s26", ms0, ms0)},
		Contacts: []events.Contact{doctor(evID(9), "Dr. K", "s26", ms0, str("+380441234567"))},
	}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	want := `cursor=3 more=false | child 5f6e "A" s26@1797969600000 seq=1 del=false` +
		` | event 01 sleep child=5f6e end=nil {} s26@1797969600000 by=1 seq=2 del=false` +
		` | contact 09 "Dr. K" pediatrician phone=+380441234567 tg=nil s26@1797969600000 seq=3 del=false`
	if got := summary(r); got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}

	// Mom changes the phone and adds Telegram; dad's older edit loses and
	// comes back as the server's version.
	r, err = f.s.SyncAll(ctx, f.mom, 3, Push{Contacts: []events.Contact{
		{ID: evID(9), Name: "Dr. K", Role: "pediatrician", Phone: str("+380447654321"), Telegram: str("dr_k_kyiv"), DeviceID: "s22", UpdatedAt: ms0 + 2000},
	}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=4 more=false | contact 09 "Dr. K" pediatrician phone=+380447654321 tg=dr_k_kyiv s22@1797969602000 seq=4 del=false`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}
	// Dad is already at cursor 4, so the server's version comes back only
	// because his push lost.
	r, err = f.s.SyncAll(ctx, f.dad, 4, Push{Contacts: []events.Contact{
		doctor(evID(9), "Dr. K (old)", "s26", ms0+1000, nil),
	}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=4 more=false | contact 09 "Dr. K" pediatrician phone=+380447654321 tg=dr_k_kyiv s22@1797969602000 seq=4 del=false`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}

	// The neighbours see none of it and cannot take the id.
	r = mustSync(t, f.s, f.otherHouse, 0, nil, nil)
	if got := summary(r); got != "cursor=0 more=false" {
		t.Fatalf("neighbours see %s", got)
	}
	_, err = f.s.SyncAll(ctx, f.otherHouse, 0, Push{Contacts: []events.Contact{doctor(evID(9), "Mine", "x", ms0+9000, nil)}}, 1000)
	var se *SyncError
	if !errors.As(err, &se) || se.Field != "contacts[0].id" || se.Message != "is used by another household" {
		t.Fatalf("err %v", err)
	}
}

func TestSyncPagesAcrossThreeKinds(t *testing.T) {
	ctx := context.Background()
	f := newFixture(t)
	_, err := f.s.SyncAll(ctx, f.dad, 0, Push{
		Children: []events.Child{kid(kidA, "A", "s26", ms0)},
		Events:   []events.Event{sleep(evID(1), kidA, "s26", ms0, ms0), sleep(evID(2), kidA, "s26", ms0, ms0)},
		Contacts: []events.Contact{doctor(evID(8), "X", "s26", ms0, nil), doctor(evID(9), "Y", "s26", ms0, nil)},
	}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	// seq: child 1, events 2-3, contacts 4-5; pages of 2.
	var pages []string
	for since, more := int64(0), true; more; {
		r, err := f.s.SyncAll(ctx, f.mom, since, Push{}, 2)
		if err != nil {
			t.Fatal(err)
		}
		pages = append(pages, fmt.Sprintf("%d:%dc%de%dk:%v", r.Cursor, len(r.Children), len(r.Events), len(r.Contacts), r.More))
		since, more = r.Cursor, r.More
	}
	if got, want := fmt.Sprint(pages), "[2:1c1e0k:true 4:0c1e1k:true 5:0c0e1k:false]"; got != want {
		t.Fatalf("pages %s, want %s", got, want)
	}
}
