package store

import (
	"context"
	"errors"
	"strings"
	"testing"

	"github.com/vetalguru/babylog/server/internal/events"
)

const (
	shaA = "aaaa" + "000000000000000000000000000000000000000000000000000000000000"
	shaB = "bbbb" + "000000000000000000000000000000000000000000000000000000000000"
)

func pic(id, event, sha string, size int64, device string, updated int64) events.Photo {
	return events.Photo{ID: id, EventID: event, TakenAt: ms0, SHA256: sha, Size: size, DeviceID: device, UpdatedAt: updated}
}

// photoFixture: dad's household has child A and the rash event 01.
func photoFixture(t *testing.T) fixture {
	t.Helper()
	f := newFixture(t)
	if _, err := f.s.SyncAll(context.Background(), f.dad, 0, Push{
		Children: []events.Child{kid(kidA, "A", "s26", ms0)},
		Events:   []events.Event{sleep(evID(1), kidA, "s26", ms0, ms0)},
	}, 1000); err != nil {
		t.Fatal(err)
	}
	return f
}

func TestSyncPhotos(t *testing.T) {
	ctx := context.Background()
	f := photoFixture(t)

	// Dad adds a photo: the record syncs, the file is not there yet.
	r, err := f.s.SyncAll(ctx, f.dad, 2, Push{Photos: []events.Photo{pic(evID(21), evID(1), shaA, 1000, "s26", ms0)}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=3 more=false | photo 21 event=01 problem=false note=nil sha=aaaa size=1000 up=false s26@1797969600000 seq=3 del=false`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}

	// The upload marks it, with a new server_seq so mom learns of the file.
	if err := f.s.MarkPhotoUploaded(ctx, f.dad.HouseholdID, evID(21), shaA); err != nil {
		t.Fatal(err)
	}
	// Marking again changes nothing.
	if err := f.s.MarkPhotoUploaded(ctx, f.dad.HouseholdID, evID(21), shaA); err != nil {
		t.Fatal(err)
	}
	r, err = f.s.SyncAll(ctx, f.mom, 0, Push{}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=4 more=false | child 5f6e "A" s26@1797969600000 seq=1 del=false`+
		` | event 01 sleep child=5f6e end=nil {} s26@1797969600000 by=1 seq=2 del=false`+
		` | photo 21 event=01 problem=false note=nil sha=aaaa size=1000 up=true s26@1797969600000 seq=4 del=false`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}

	// Mom marks it as a problem: same file, it stays uploaded.
	flagged := pic(evID(21), evID(1), shaA, 1000, "s22", ms0+1000)
	flagged.Problem, flagged.Note = true, str("rash on the cheek")
	r, err = f.s.SyncAll(ctx, f.mom, 4, Push{Photos: []events.Photo{flagged}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=5 more=false | photo 21 event=01 problem=true note=rash on the cheek sha=aaaa size=1000 up=true s22@1797969601000 seq=5 del=false`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}

	// Dad's older edit loses and gets the server's version back.
	r, err = f.s.SyncAll(ctx, f.dad, 5, Push{Photos: []events.Photo{pic(evID(21), evID(1), shaA, 1000, "s26", ms0+500)}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=5 more=false | photo 21 event=01 problem=true note=rash on the cheek sha=aaaa size=1000 up=true s22@1797969601000 seq=5 del=false`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}

	// A new file (cropped): not uploaded any more, the old file is stale.
	r, err = f.s.SyncAll(ctx, f.dad, 5, Push{Photos: []events.Photo{pic(evID(21), evID(1), shaB, 800, "s26", ms0+2000)}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=6 more=false | photo 21 event=01 problem=false note=nil sha=bbbb size=800 up=false s26@1797969602000 seq=6 del=false | stale [`+evID(21)+`]`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}
	// An upload of the old file is refused.
	if err := f.s.MarkPhotoUploaded(ctx, f.dad.HouseholdID, evID(21), shaA); !errors.Is(err, ErrPhotoChanged) {
		t.Fatalf("got %v, want ErrPhotoChanged", err)
	}
	if err := f.s.MarkPhotoUploaded(ctx, f.dad.HouseholdID, evID(21), shaB); err != nil {
		t.Fatal(err)
	}

	// Deleting it: the file is stale, and the photo is gone for uploads.
	gone := pic(evID(21), evID(1), shaB, 800, "s26", ms0+3000)
	gone.Deleted = true
	r, err = f.s.SyncAll(ctx, f.dad, 7, Push{Photos: []events.Photo{gone}}, 1000)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := summary(r), `cursor=8 more=false | photo 21 event=01 problem=false note=nil sha=bbbb size=800 up=false s26@1797969603000 seq=8 del=true | stale [`+evID(21)+`]`; got != want {
		t.Fatalf("\n got %s\nwant %s", got, want)
	}
	if _, err := f.s.Photo(ctx, f.dad.HouseholdID, evID(21)); !errors.Is(err, ErrNoPhoto) {
		t.Fatalf("got %v, want ErrNoPhoto", err)
	}
	if err := f.s.MarkPhotoUploaded(ctx, f.dad.HouseholdID, evID(21), shaB); !errors.Is(err, ErrNoPhoto) {
		t.Fatalf("got %v, want ErrNoPhoto", err)
	}
}

func TestSyncPhotoRefused(t *testing.T) {
	ctx := context.Background()
	f := photoFixture(t)

	// An event that does not exist, and one of another household.
	_, err := f.s.SyncAll(ctx, f.dad, 0, Push{Photos: []events.Photo{pic(evID(21), evID(2), shaA, 1, "s26", ms0)}}, 1000)
	var se *SyncError
	if !errors.As(err, &se) || se.Error() != "photos[0].event_id: is not an event of this household" {
		t.Fatalf("got %v", err)
	}
	_, err = f.s.SyncAll(ctx, f.otherHouse, 0, Push{Photos: []events.Photo{pic(evID(21), evID(1), shaA, 1, "n", ms0)}}, 1000)
	if !errors.As(err, &se) || se.Error() != "photos[0].event_id: is not an event of this household" {
		t.Fatalf("got %v", err)
	}

	// A photo id of another household.
	if _, err := f.s.SyncAll(ctx, f.dad, 0, Push{Photos: []events.Photo{pic(evID(21), evID(1), shaA, 1, "s26", ms0)}}, 1000); err != nil {
		t.Fatal(err)
	}
	if _, err := f.s.SyncAll(ctx, f.otherHouse, 0, Push{
		Children: []events.Child{kid(kidB, "B", "n", ms0)},
		Events:   []events.Event{sleep(evID(3), kidB, "n", ms0, ms0)},
		Photos:   []events.Photo{pic(evID(21), evID(3), shaA, 1, "n", ms0+1)},
	}, 1000); !errors.As(err, &se) || se.Error() != "photos[0].id: is used by another household" {
		t.Fatalf("got %v", err)
	}
	// The neighbours can neither see nor mark it.
	if _, err := f.s.Photo(ctx, f.otherHouse.HouseholdID, evID(21)); !errors.Is(err, ErrNoPhoto) {
		t.Fatalf("got %v", err)
	}
	if err := f.s.MarkPhotoUploaded(ctx, f.otherHouse.HouseholdID, evID(21), shaA); !errors.Is(err, ErrNoPhoto) {
		t.Fatalf("got %v", err)
	}
	// And the household's own photo reads back.
	p, err := f.s.Photo(ctx, f.dad.HouseholdID, evID(21))
	if err != nil || p.SHA256 != shaA || p.Uploaded {
		t.Fatalf("got %+v %v", p, err)
	}
}

func TestPhotosPageWithOtherRecords(t *testing.T) {
	ctx := context.Background()
	f := photoFixture(t)
	var ps []events.Photo
	for i := 0; i < 3; i++ {
		ps = append(ps, pic(evID(30+i), evID(1), shaA, 1, "s26", ms0))
	}
	if _, err := f.s.SyncAll(ctx, f.dad, 2, Push{Photos: ps}, 1000); err != nil {
		t.Fatal(err)
	}
	// Pages of 2 over 2 events-and-children plus 3 photos keep server_seq order.
	var got []string
	since := int64(0)
	for {
		r, err := f.s.SyncAll(ctx, f.mom, since, Push{}, 2)
		if err != nil {
			t.Fatal(err)
		}
		got = append(got, summary(r))
		since = r.Cursor
		if !r.More {
			break
		}
	}
	want := strings.Join([]string{
		`cursor=2 more=true | child 5f6e "A" s26@1797969600000 seq=1 del=false | event 01 sleep child=5f6e end=nil {} s26@1797969600000 by=1 seq=2 del=false`,
		`cursor=4 more=true | photo 30 event=01 problem=false note=nil sha=aaaa size=1 up=false s26@1797969600000 seq=3 del=false | photo 31 event=01 problem=false note=nil sha=aaaa size=1 up=false s26@1797969600000 seq=4 del=false`,
		`cursor=5 more=false | photo 32 event=01 problem=false note=nil sha=aaaa size=1 up=false s26@1797969600000 seq=5 del=false`,
	}, "\n")
	if g := strings.Join(got, "\n"); g != want {
		t.Fatalf("\n got %s\nwant %s", g, want)
	}
}
