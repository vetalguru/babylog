package events

import (
	"regexp"
	"strings"
	"time"
	"unicode/utf8"
)

// Contact is someone the household calls about the child, such as the
// pediatrician. Times are milliseconds since the Unix epoch.
type Contact struct {
	ID        string  `json:"id"`
	Name      string  `json:"name"`
	Role      string  `json:"role"`
	Phone     *string `json:"phone,omitempty"`
	Telegram  *string `json:"telegram,omitempty"`
	Note      *string `json:"note,omitempty"`
	DeviceID  string  `json:"device_id"`
	UpdatedAt int64   `json:"updated_at"`
	Deleted   bool    `json:"deleted"`
}

var (
	// An international number as dialled: an optional +, then 5 to 20 digits.
	phoneRe = regexp.MustCompile(`^\+?[0-9]{5,20}$`)
	// A Telegram username without the @: 5 to 32 characters, a letter first.
	telegramRe = regexp.MustCompile(`^[A-Za-z][A-Za-z0-9_]{4,31}$`)
)

const maxContactNote = 500

// ValidateContact checks a contact.
func ValidateContact(c Contact, now time.Time) *FieldError {
	limit := now.UnixMilli() + day
	if !uuidRe.MatchString(c.ID) {
		return fail("id", "must be a lower-case UUID")
	}
	if n := utf8.RuneCountInString(strings.TrimSpace(c.Name)); n < 1 || utf8.RuneCountInString(c.Name) > 64 {
		return fail("name", "must be 1 to 64 characters")
	}
	if !oneOf(c.Role, "pediatrician", "doctor", "nurse", "other") {
		return fail("role", "must be one of pediatrician, doctor, nurse, other")
	}
	if c.Phone != nil && !phoneRe.MatchString(*c.Phone) {
		return fail("phone", "must be an optional + and 5 to 20 digits")
	}
	if c.Telegram != nil && !telegramRe.MatchString(*c.Telegram) {
		return fail("telegram", "must be a Telegram username without @: 5 to 32 letters, digits or _, a letter first")
	}
	if c.Note != nil && utf8.RuneCountInString(*c.Note) > maxContactNote {
		return fail("note", "must be at most 500 characters")
	}
	if n := utf8.RuneCountInString(c.DeviceID); n < 1 || n > 64 {
		return fail("device_id", "must be 1 to 64 characters")
	}
	if c.UpdatedAt < minTime || c.UpdatedAt > limit {
		return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
	}
	return nil
}
