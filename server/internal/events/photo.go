package events

import (
	"regexp"
	"time"
	"unicode/utf8"
)

// MaxPhotoBytes is the largest photo file the server keeps. The phone
// compresses a photo to a JPEG of about 2048 px on the long side, which is
// well under this.
const MaxPhotoBytes = 8 << 20

// Photo is the record of a picture attached to an event, such as a rash on
// a health record. The file itself is uploaded separately; its SHA-256 and
// size tie the file to this version of the record. Times are milliseconds
// since the Unix epoch.
type Photo struct {
	ID        string  `json:"id"`
	EventID   string  `json:"event_id"`
	TakenAt   int64   `json:"taken_at"`
	Problem   bool    `json:"problem"`
	Note      *string `json:"note,omitempty"`
	SHA256    string  `json:"sha256"`
	Size      int64   `json:"size"`
	DeviceID  string  `json:"device_id"`
	UpdatedAt int64   `json:"updated_at"`
	Deleted   bool    `json:"deleted"`
}

var sha256Re = regexp.MustCompile(`^[0-9a-f]{64}$`)

// ValidatePhoto checks a photo record.
func ValidatePhoto(p Photo, now time.Time) *FieldError {
	limit := now.UnixMilli() + day
	if !uuidRe.MatchString(p.ID) {
		return fail("id", "must be a lower-case UUID")
	}
	if !uuidRe.MatchString(p.EventID) {
		return fail("event_id", "must be a lower-case UUID")
	}
	if p.TakenAt < minTime || p.TakenAt > limit {
		return fail("taken_at", "must be between 2000-01-01 and 24 hours from now")
	}
	if p.Note != nil && utf8.RuneCountInString(*p.Note) > maxContactNote {
		return fail("note", "must be at most 500 characters")
	}
	if !sha256Re.MatchString(p.SHA256) {
		return fail("sha256", "must be 64 lower-case hex digits")
	}
	if p.Size < 1 || p.Size > MaxPhotoBytes {
		return fail("size", "must be 1 to 8388608 bytes")
	}
	if n := utf8.RuneCountInString(p.DeviceID); n < 1 || n > 64 {
		return fail("device_id", "must be 1 to 64 characters")
	}
	if p.UpdatedAt < minTime || p.UpdatedAt > limit {
		return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
	}
	return nil
}
