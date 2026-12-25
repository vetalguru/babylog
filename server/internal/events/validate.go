// Package events holds the event model and the rules every event must meet.
// The app checks the same rules; the server checks them again, because a
// phone's word is not enough.
package events

import (
	"bytes"
	"encoding/json"
	"fmt"
	"regexp"
	"sort"
	"strings"
	"time"
	"unicode/utf8"
)

// Event is one record: a feeding, a sleep, a diaper, a walk or a health note.
// Times are milliseconds since the Unix epoch.
type Event struct {
	ID        string          `json:"id"`
	ChildID   string          `json:"child_id"`
	Type      string          `json:"type"`
	StartedAt int64           `json:"started_at"`
	EndedAt   *int64          `json:"ended_at"`
	Payload   json.RawMessage `json:"payload"`
	DeviceID  string          `json:"device_id"`
	UpdatedAt int64           `json:"updated_at"`
	Deleted   bool            `json:"deleted"`
}

// FieldError names the field that is wrong, as a JSON path.
type FieldError struct {
	Field   string
	Message string
}

func (e *FieldError) Error() string { return e.Field + ": " + e.Message }

// Prefix returns the error with path put in front of the field.
func (e *FieldError) Prefix(path string) *FieldError {
	if e.Field == "" {
		return &FieldError{Field: path, Message: e.Message}
	}
	return &FieldError{Field: path + "." + e.Field, Message: e.Message}
}

const (
	minTime  = int64(946684800000) // 2000-01-01T00:00:00Z
	day      = int64(24 * 3600 * 1000)
	maxNote  = 2000
	maxML    = 500
	minTempC = 34.0
	maxTempC = 43.0
)

var uuidRe = regexp.MustCompile(`^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`)

func fail(field, msg string) *FieldError { return &FieldError{Field: field, Message: msg} }

// Validate checks one event against the rules. now is the server's clock:
// times up to 24 hours ahead of it are accepted, as a phone clock may run
// ahead.
func Validate(e Event, now time.Time) *FieldError {
	limit := now.UnixMilli() + day
	switch {
	case !uuidRe.MatchString(e.ID):
		return fail("id", "must be a lower-case UUID")
	case !uuidRe.MatchString(e.ChildID):
		return fail("child_id", "must be a lower-case UUID")
	}
	moment := false
	switch e.Type {
	case "feeding", "sleep", "walk":
	case "diaper", "health", "growth", "vaccine", "medicine", "pumping":
		moment = true
	default:
		return fail("type", "must be one of feeding, sleep, diaper, walk, health, growth, vaccine, medicine, pumping")
	}
	if e.StartedAt < minTime || e.StartedAt > limit {
		return fail("started_at", "must be between 2000-01-01 and 24 hours from now")
	}
	if moment && (e.EndedAt == nil || *e.EndedAt != e.StartedAt) {
		return fail("ended_at", "must equal started_at")
	}
	if e.EndedAt != nil {
		end := *e.EndedAt
		switch {
		case end < e.StartedAt:
			return fail("ended_at", "must not be before started_at")
		case end > limit:
			return fail("ended_at", "must not be more than 24 hours from now")
		case end-e.StartedAt > day:
			return fail("ended_at", "must be at most 24 hours after started_at")
		}
	}
	if n := utf8.RuneCountInString(e.DeviceID); n < 1 || n > 64 {
		return fail("device_id", "must be 1 to 64 characters")
	}
	if e.UpdatedAt < minTime || e.UpdatedAt > limit {
		return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
	}
	if err := validatePayload(e.Type, e.Payload); err != nil {
		return err.Prefix("payload")
	}
	return nil
}

// object is a payload split into its keys, with numbers kept as written.
type object map[string]any

func validatePayload(typ string, raw json.RawMessage) *FieldError {
	trimmed := bytes.TrimSpace(raw)
	if len(trimmed) == 0 || trimmed[0] != '{' {
		return &FieldError{Field: "", Message: "must be a JSON object"}
	}
	dec := json.NewDecoder(bytes.NewReader(trimmed))
	dec.UseNumber()
	var o object
	if err := dec.Decode(&o); err != nil {
		return &FieldError{Field: "", Message: "must be a JSON object"}
	}
	var allowed []string
	switch typ {
	case "feeding":
		allowed = []string{"kind", "side", "amount_ml", "food"}
	case "diaper":
		allowed = []string{"wet", "dirty", "color"}
	case "health":
		allowed = []string{"kind", "temperature_c", "note"}
	case "growth":
		allowed = []string{"weight_g", "length_mm", "head_mm"}
	case "vaccine":
		allowed = []string{"name", "dose", "note"}
	case "medicine":
		allowed = []string{"name", "amount", "note"}
	case "pumping":
		allowed = []string{"amount_ml", "side"}
	}
	if k := unknownKey(o, allowed); k != "" {
		return fail(k, "unknown field")
	}
	switch typ {
	case "feeding":
		return feeding(o)
	case "diaper":
		return diaper(o)
	case "health":
		return health(o)
	case "growth":
		return growth(o)
	case "vaccine":
		return vaccine(o)
	case "medicine":
		return medicine(o)
	case "pumping":
		return pumping(o)
	}
	return nil
}

func unknownKey(o object, allowed []string) string {
	keys := make([]string, 0, len(o))
	for k := range o {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	for _, k := range keys {
		ok := false
		for _, a := range allowed {
			if k == a {
				ok = true
				break
			}
		}
		if !ok {
			return k
		}
	}
	return ""
}

func str(o object, key string) (string, bool, *FieldError) {
	v, ok := o[key]
	if !ok {
		return "", false, nil
	}
	s, isStr := v.(string)
	if !isStr {
		return "", true, fail(key, "must be a string")
	}
	return s, true, nil
}

func boolean(o object, key string) (bool, bool, *FieldError) {
	v, ok := o[key]
	if !ok {
		return false, false, nil
	}
	b, isBool := v.(bool)
	if !isBool {
		return false, true, fail(key, "must be a boolean")
	}
	return b, true, nil
}

func integer(o object, key string) (int64, bool, *FieldError) {
	v, ok := o[key]
	if !ok {
		return 0, false, nil
	}
	n, isNum := v.(json.Number)
	if !isNum {
		return 0, true, fail(key, "must be an integer")
	}
	i, err := n.Int64()
	if err != nil {
		return 0, true, fail(key, "must be an integer")
	}
	return i, true, nil
}

func number(o object, key string) (float64, bool, *FieldError) {
	v, ok := o[key]
	if !ok {
		return 0, false, nil
	}
	n, isNum := v.(json.Number)
	if !isNum {
		return 0, true, fail(key, "must be a number")
	}
	f, err := n.Float64()
	if err != nil {
		return 0, true, fail(key, "must be a number")
	}
	return f, true, nil
}

func oneOf(s string, list ...string) bool {
	for _, l := range list {
		if s == l {
			return true
		}
	}
	return false
}

func feeding(o object) *FieldError {
	kind, _, err := str(o, "kind")
	if err != nil {
		return err
	}
	if !oneOf(kind, "breast", "bottle_breastmilk", "formula", "solid") {
		return fail("kind", "must be one of breast, bottle_breastmilk, formula, solid")
	}
	side, hasSide, err := str(o, "side")
	if err != nil {
		return err
	}
	ml, hasML, err := integer(o, "amount_ml")
	if err != nil {
		return err
	}
	bottle := kind == "bottle_breastmilk" || kind == "formula"
	switch {
	case kind == "breast" && !hasSide:
		return fail("side", "is required for breast")
	case kind == "breast" && !oneOf(side, "left", "right", "both"):
		return fail("side", "must be one of left, right, both")
	case kind != "breast" && hasSide:
		return fail("side", "is only for breast")
	case bottle && !hasML:
		return fail("amount_ml", "is required for bottle_breastmilk and formula")
	case bottle && (ml < 1 || ml > maxML):
		return fail("amount_ml", "must be 1 to 500")
	case !bottle && hasML:
		return fail("amount_ml", "is only for bottle_breastmilk and formula")
	}
	food, hasFood, err := str(o, "food")
	if err != nil {
		return err
	}
	switch {
	case hasFood && kind != "solid":
		return fail("food", "is only for solid")
	case hasFood && !trimmedLen(food, 1, maxFood):
		return fail("food", "must be 1 to 64 characters, without spaces at the ends")
	}
	return nil
}

const maxFood = 64

// trimmedLen is true for text of lo to hi characters with no spaces at the ends.
func trimmedLen(s string, lo, hi int) bool {
	n := utf8.RuneCountInString(s)
	return n >= lo && n <= hi && n == utf8.RuneCountInString(strings.TrimSpace(s))
}

// pumping is milk pumped: the amount and optionally which breast.
func pumping(o object) *FieldError {
	ml, hasML, err := integer(o, "amount_ml")
	if err != nil {
		return err
	}
	side, hasSide, err := str(o, "side")
	if err != nil {
		return err
	}
	switch {
	case !hasML:
		return fail("amount_ml", "is required")
	case ml < 1 || ml > maxML:
		return fail("amount_ml", "must be 1 to 500")
	case hasSide && !oneOf(side, "left", "right", "both"):
		return fail("side", "must be one of left, right, both")
	}
	return nil
}

func diaper(o object) *FieldError {
	wet, hasWet, err := boolean(o, "wet")
	if err != nil {
		return err
	}
	if !hasWet {
		return fail("wet", "is required")
	}
	dirty, hasDirty, err := boolean(o, "dirty")
	if err != nil {
		return err
	}
	if !hasDirty {
		return fail("dirty", "is required")
	}
	if !wet && !dirty {
		return &FieldError{Field: "", Message: "at least one of wet and dirty must be true"}
	}
	color, hasColor, err := str(o, "color")
	if err != nil {
		return err
	}
	if hasColor && !oneOf(color, "yellow", "green", "brown", "black", "red", "white", "gray", "orange") {
		return fail("color", "must be one of yellow, green, brown, black, red, white, gray, orange")
	}
	return nil
}

func health(o object) *FieldError {
	kind, _, err := str(o, "kind")
	if err != nil {
		return err
	}
	if !oneOf(kind, "rash", "fever", "vomiting", "cough", "temperature", "other") {
		return fail("kind", "must be one of rash, fever, vomiting, cough, temperature, other")
	}
	temp, hasTemp, err := number(o, "temperature_c")
	if err != nil {
		return err
	}
	if hasTemp && (temp < minTempC || temp > maxTempC) {
		return fail("temperature_c", "must be 34.0 to 43.0")
	}
	// A measurement is its number; a symptom may come without one.
	if kind == "temperature" && !hasTemp {
		return fail("temperature_c", "is required for a temperature")
	}
	note, _, err := str(o, "note")
	if err != nil {
		return err
	}
	if utf8.RuneCountInString(note) > maxNote {
		return fail("note", "must be at most 2000 characters")
	}
	return nil
}

// Growth limits: a premature newborn to a five-year-old.
var growthRanges = []struct {
	key      string
	min, max int64
}{
	{"weight_g", 300, 30000},
	{"length_mm", 300, 1300},
	{"head_mm", 200, 600},
}

// growth is a measurement: weight in grams, length and head circumference in
// millimetres, at least one of them.
func growth(o object) *FieldError {
	seen := 0
	for _, r := range growthRanges {
		v, has, err := integer(o, r.key)
		if err != nil {
			return err
		}
		if !has {
			continue
		}
		if v < r.min || v > r.max {
			return fail(r.key, fmt.Sprintf("must be %d to %d", r.min, r.max))
		}
		seen++
	}
	if seen == 0 {
		return &FieldError{Field: "", Message: "at least one of weight_g, length_mm and head_mm is required"}
	}
	return nil
}

const (
	maxVaccineName = 64
	maxDose        = 10
)

const maxAmount = 32

// medicine is a dose of a medicine given (vitamin D drops, a fever syrup):
// the name, optionally the amount as written ("1 drop", "2.5 ml") and a note.
func medicine(o object) *FieldError {
	if err := requiredName(o); err != nil {
		return err
	}
	amount, hasAmount, err := str(o, "amount")
	if err != nil {
		return err
	}
	if n := utf8.RuneCountInString(strings.TrimSpace(amount)); hasAmount && (n < 1 || n > maxAmount || n != utf8.RuneCountInString(amount)) {
		return fail("amount", "must be 1 to 32 characters, without spaces at the ends")
	}
	return checkNote(o)
}

// requiredName checks a vaccine's or medicine's name.
func requiredName(o object) *FieldError {
	name, hasName, err := str(o, "name")
	if err != nil {
		return err
	}
	if !hasName {
		return fail("name", "is required")
	}
	if n := utf8.RuneCountInString(strings.TrimSpace(name)); n < 1 || n > maxVaccineName || n != utf8.RuneCountInString(name) {
		return fail("name", "must be 1 to 64 characters, without spaces at the ends")
	}
	return nil
}

// checkNote checks an optional note.
func checkNote(o object) *FieldError {
	note, _, err := str(o, "note")
	if err != nil {
		return err
	}
	if utf8.RuneCountInString(note) > maxNote {
		return fail("note", "must be at most 2000 characters")
	}
	return nil
}

// vaccine is a vaccination given: the vaccine's name as on the record card,
// optionally the dose number and a note.
func vaccine(o object) *FieldError {
	if err := requiredName(o); err != nil {
		return err
	}
	dose, hasDose, err := integer(o, "dose")
	if err != nil {
		return err
	}
	if hasDose && (dose < 1 || dose > maxDose) {
		return fail("dose", "must be 1 to 10")
	}
	return checkNote(o)
}
