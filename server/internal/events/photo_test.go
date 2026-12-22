package events

import (
	"strings"
	"testing"
)

const photoID = "5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d"

// The SHA-256 of the three bytes "abc".
const shaABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

func photo() Photo {
	return Photo{
		ID: photoID, EventID: "3f2a1b4c-5d6e-4f70-8a9b-0c1d2e3f4a5b", TakenAt: nowMs - 60_000,
		SHA256: shaABC, Size: 3, DeviceID: "s22", UpdatedAt: nowMs,
	}
}

func modPhoto(f func(*Photo)) Photo {
	p := photo()
	f(&p)
	return p
}

func validPhotos() []Photo {
	return []Photo{
		photo(),
		modPhoto(func(p *Photo) { p.Problem = true; p.Note = sp("Сыпь на щеке") }),
		modPhoto(func(p *Photo) { p.Note = sp(strings.Repeat("я", 500)) }),
		modPhoto(func(p *Photo) { p.Size = MaxPhotoBytes }),
		modPhoto(func(p *Photo) { p.TakenAt = nowMs + day; p.UpdatedAt = nowMs + day }),
		modPhoto(func(p *Photo) { p.Deleted = true }),
	}
}

type invalidPhoto struct {
	name  string
	p     Photo
	field string
	msg   string
}

func invalidPhotos() []invalidPhoto {
	const when = "must be between 2000-01-01 and 24 hours from now"
	const hex = "must be 64 lower-case hex digits"
	const size = "must be 1 to 8388608 bytes"
	return []invalidPhoto{
		{"id", modPhoto(func(p *Photo) { p.ID = strings.ToUpper(photoID) }), "id", "must be a lower-case UUID"},
		{"event id", modPhoto(func(p *Photo) { p.EventID = "" }), "event_id", "must be a lower-case UUID"},
		{"taken before 2000", modPhoto(func(p *Photo) { p.TakenAt = minTime - 1 }), "taken_at", when},
		{"taken in the future", modPhoto(func(p *Photo) { p.TakenAt = nowMs + day + 1 }), "taken_at", when},
		{"long note", modPhoto(func(p *Photo) { p.Note = sp(strings.Repeat("я", 501)) }), "note", "must be at most 500 characters"},
		{"no sha", modPhoto(func(p *Photo) { p.SHA256 = "" }), "sha256", hex},
		{"upper-case sha", modPhoto(func(p *Photo) { p.SHA256 = strings.ToUpper(shaABC) }), "sha256", hex},
		{"short sha", modPhoto(func(p *Photo) { p.SHA256 = shaABC[:63] }), "sha256", hex},
		{"empty file", modPhoto(func(p *Photo) { p.Size = 0 }), "size", size},
		{"too big", modPhoto(func(p *Photo) { p.Size = MaxPhotoBytes + 1 }), "size", size},
		{"device", modPhoto(func(p *Photo) { p.DeviceID = "" }), "device_id", "must be 1 to 64 characters"},
		{"updated", modPhoto(func(p *Photo) { p.UpdatedAt = nowMs + day + 1 }), "updated_at", when},
	}
}

func TestValidPhotos(t *testing.T) {
	for i, p := range validPhotos() {
		if err := ValidatePhoto(p, now); err != nil {
			t.Errorf("case %d: %v", i, err)
		}
	}
}

func TestInvalidPhotos(t *testing.T) {
	for _, c := range invalidPhotos() {
		t.Run(c.name, func(t *testing.T) {
			err := ValidatePhoto(c.p, now)
			if err == nil || err.Field != c.field || err.Message != c.msg {
				t.Fatalf("got %v, want %s: %s", err, c.field, c.msg)
			}
		})
	}
}
