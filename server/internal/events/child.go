package events

import (
	"strings"
	"time"
	"unicode/utf8"
)

// Child is a child profile. Times are milliseconds since the Unix epoch.
type Child struct {
	ID        string  `json:"id"`
	Name      string  `json:"name"`
	BirthDate *string `json:"birth_date,omitempty"`
	Sex       *string `json:"sex,omitempty"`
	DeviceID  string  `json:"device_id"`
	UpdatedAt int64   `json:"updated_at"`
	Deleted   bool    `json:"deleted"`
}

// ValidateChild checks a child profile. A birth date may be up to one day
// ahead of the server's date (time zones), not more.
func ValidateChild(c Child, now time.Time) *FieldError {
	limit := now.UnixMilli() + day
	if !uuidRe.MatchString(c.ID) {
		return fail("id", "must be a lower-case UUID")
	}
	if n := utf8.RuneCountInString(strings.TrimSpace(c.Name)); n < 1 || utf8.RuneCountInString(c.Name) > 64 {
		return fail("name", "must be 1 to 64 characters")
	}
	if c.BirthDate != nil {
		d, err := time.Parse("2006-01-02", *c.BirthDate)
		if err != nil {
			return fail("birth_date", "must be a date as YYYY-MM-DD")
		}
		if d.After(now.UTC().Truncate(24 * time.Hour).Add(24 * time.Hour)) {
			return fail("birth_date", "must not be in the future")
		}
	}
	if c.Sex != nil && *c.Sex != "female" && *c.Sex != "male" {
		return fail("sex", "must be female or male")
	}
	if n := utf8.RuneCountInString(c.DeviceID); n < 1 || n > 64 {
		return fail("device_id", "must be 1 to 64 characters")
	}
	if c.UpdatedAt < minTime || c.UpdatedAt > limit {
		return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
	}
	return nil
}
