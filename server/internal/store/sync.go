package store

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"sort"

	"github.com/vetalguru/babylog/server/internal/events"
)

// SyncError is a pushed record the server refuses; Field is its JSON path in
// the request, such as events[3].child_id.
type SyncError struct {
	Field   string
	Message string
}

func (e *SyncError) Error() string { return e.Field + ": " + e.Message }

// StoredChild is a child as the server keeps it.
type StoredChild struct {
	events.Child
	ServerSeq int64 `json:"server_seq"`
}

// StoredEvent is an event as the server keeps it.
type StoredEvent struct {
	events.Event
	AuthorUserID int64 `json:"author_user_id"`
	ServerSeq    int64 `json:"server_seq"`
}

// StoredContact is a contact as the server keeps it.
type StoredContact struct {
	events.Contact
	ServerSeq int64 `json:"server_seq"`
}

// StoredPhoto is a photo record as the server keeps it. Uploaded is true
// once the server holds the file of this version.
type StoredPhoto struct {
	events.Photo
	Uploaded  bool  `json:"uploaded"`
	ServerSeq int64 `json:"server_seq"`
}

// SyncResult is what the phone gets back.
type SyncResult struct {
	Cursor   int64
	More     bool
	Children []StoredChild
	Events   []StoredEvent
	Contacts []StoredContact
	Photos   []StoredPhoto
	// StalePhotoFiles are photos whose kept file no longer belongs to the
	// record (deleted, or a new sha256): the caller removes those files
	// after the sync.
	StalePhotoFiles []string
}

// Push is what a phone sends in one sync.
type Push struct {
	Children []events.Child
	Events   []events.Event
	Contacts []events.Contact
	Photos   []events.Photo
}

// version orders two versions of one record: the later updated_at wins, and
// on a tie the larger device_id.
func newer(updA int64, devA string, updB int64, devB string) int {
	switch {
	case updA != updB:
		if updA > updB {
			return 1
		}
		return -1
	case devA > devB:
		return 1
	case devA < devB:
		return -1
	}
	return 0
}

func nextSeq(ctx context.Context, tx *sql.Tx) (int64, error) {
	var v int64
	err := tx.QueryRowContext(ctx, `UPDATE seq SET value = value + 1 WHERE id = 1 RETURNING value`).Scan(&v)
	return v, err
}

// Sync applies the pushed children and events of user's household in one
// transaction, then returns up to limit records of that household with
// server_seq greater than since, in server_seq order. Pushed records that
// lost to the server's version come back too, so the phone can correct
// itself. Any refused record refuses the whole sync. The records must
// already be valid (events.Validate, events.ValidateChild).
func (s *Store) Sync(ctx context.Context, u User, since int64, children []events.Child, evs []events.Event, limit int) (SyncResult, error) {
	return s.SyncAll(ctx, u, since, Push{Children: children, Events: evs}, limit)
}

// SyncAll is Sync with contacts and photos too.
func (s *Store) SyncAll(ctx context.Context, u User, since int64, p Push, limit int) (SyncResult, error) {
	children, evs := p.Children, p.Events
	tx, err := s.DB.BeginTx(ctx, nil)
	if err != nil {
		return SyncResult{}, fmt.Errorf("begin: %w", err)
	}
	defer tx.Rollback()

	var lostChildren, lostEvents, lostContacts, lostPhotos, stale []string
	for i, c := range children {
		lost, err := pushChild(ctx, tx, u, i, c)
		if err != nil {
			return SyncResult{}, err
		}
		if lost {
			lostChildren = append(lostChildren, c.ID)
		}
	}
	for i, e := range evs {
		lost, err := pushEvent(ctx, tx, u, i, e)
		if err != nil {
			return SyncResult{}, err
		}
		if lost {
			lostEvents = append(lostEvents, e.ID)
		}
	}

	for i, c := range p.Contacts {
		lost, err := pushContact(ctx, tx, u, i, c)
		if err != nil {
			return SyncResult{}, err
		}
		if lost {
			lostContacts = append(lostContacts, c.ID)
		}
	}

	for i, ph := range p.Photos {
		lost, gone, err := pushPhoto(ctx, tx, u, i, ph)
		if err != nil {
			return SyncResult{}, err
		}
		if lost {
			lostPhotos = append(lostPhotos, ph.ID)
		}
		if gone {
			stale = append(stale, ph.ID)
		}
	}

	res, err := pull(ctx, tx, u.HouseholdID, since, limit)
	if err != nil {
		return SyncResult{}, err
	}
	res.StalePhotoFiles = stale
	if err := addLosers(ctx, tx, u.HouseholdID, &res, lostChildren, lostEvents, lostContacts, lostPhotos); err != nil {
		return SyncResult{}, err
	}
	if err := tx.Commit(); err != nil {
		return SyncResult{}, fmt.Errorf("commit: %w", err)
	}
	return res, nil
}

func pushChild(ctx context.Context, tx *sql.Tx, u User, i int, c events.Child) (lost bool, err error) {
	var hh, upd int64
	var dev string
	err = tx.QueryRowContext(ctx, `SELECT household_id, updated_at, device_id FROM children WHERE id = ?`, c.ID).Scan(&hh, &upd, &dev)
	switch {
	case errors.Is(err, sql.ErrNoRows):
		seq, err := nextSeq(ctx, tx)
		if err != nil {
			return false, err
		}
		_, err = tx.ExecContext(ctx, `
			INSERT INTO children (id, household_id, name, birth_date, sex, updated_at, device_id, deleted, server_seq)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
			c.ID, u.HouseholdID, c.Name, c.BirthDate, c.Sex, c.UpdatedAt, c.DeviceID, c.Deleted, seq)
		return false, err
	case err != nil:
		return false, err
	case hh != u.HouseholdID:
		return false, &SyncError{Field: fmt.Sprintf("children[%d].id", i), Message: "is used by another household"}
	}
	switch newer(c.UpdatedAt, c.DeviceID, upd, dev) {
	case 0:
		return false, nil
	case -1:
		return true, nil
	}
	seq, err := nextSeq(ctx, tx)
	if err != nil {
		return false, err
	}
	_, err = tx.ExecContext(ctx, `
		UPDATE children SET name = ?, birth_date = ?, sex = ?, updated_at = ?, device_id = ?, deleted = ?, server_seq = ?
		WHERE id = ?`,
		c.Name, c.BirthDate, c.Sex, c.UpdatedAt, c.DeviceID, c.Deleted, seq, c.ID)
	return false, err
}

func pushContact(ctx context.Context, tx *sql.Tx, u User, i int, c events.Contact) (lost bool, err error) {
	var hh, upd int64
	var dev string
	err = tx.QueryRowContext(ctx, `SELECT household_id, updated_at, device_id FROM contacts WHERE id = ?`, c.ID).Scan(&hh, &upd, &dev)
	switch {
	case errors.Is(err, sql.ErrNoRows):
		seq, err := nextSeq(ctx, tx)
		if err != nil {
			return false, err
		}
		_, err = tx.ExecContext(ctx, `
			INSERT INTO contacts (id, household_id, name, role, phone, telegram, note, updated_at, device_id, deleted, server_seq)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
			c.ID, u.HouseholdID, c.Name, c.Role, c.Phone, c.Telegram, c.Note, c.UpdatedAt, c.DeviceID, c.Deleted, seq)
		return false, err
	case err != nil:
		return false, err
	case hh != u.HouseholdID:
		return false, &SyncError{Field: fmt.Sprintf("contacts[%d].id", i), Message: "is used by another household"}
	}
	switch newer(c.UpdatedAt, c.DeviceID, upd, dev) {
	case 0:
		return false, nil
	case -1:
		return true, nil
	}
	seq, err := nextSeq(ctx, tx)
	if err != nil {
		return false, err
	}
	_, err = tx.ExecContext(ctx, `
		UPDATE contacts SET name = ?, role = ?, phone = ?, telegram = ?, note = ?, updated_at = ?, device_id = ?, deleted = ?, server_seq = ?
		WHERE id = ?`,
		c.Name, c.Role, c.Phone, c.Telegram, c.Note, c.UpdatedAt, c.DeviceID, c.Deleted, seq, c.ID)
	return false, err
}

// pushPhoto stores a photo record. gone is true when the server held a file
// for this photo that the new version no longer uses: it was deleted, or its
// sha256 changed.
func pushPhoto(ctx context.Context, tx *sql.Tx, u User, i int, p events.Photo) (lost, gone bool, err error) {
	var evHH int64
	err = tx.QueryRowContext(ctx, `SELECT household_id FROM events WHERE id = ?`, p.EventID).Scan(&evHH)
	if errors.Is(err, sql.ErrNoRows) || (err == nil && evHH != u.HouseholdID) {
		return false, false, &SyncError{Field: fmt.Sprintf("photos[%d].event_id", i), Message: "is not an event of this household"}
	}
	if err != nil {
		return false, false, err
	}

	var hh, upd int64
	var dev, sha string
	var uploaded bool
	err = tx.QueryRowContext(ctx, `SELECT household_id, updated_at, device_id, sha256, uploaded FROM photos WHERE id = ?`, p.ID).
		Scan(&hh, &upd, &dev, &sha, &uploaded)
	switch {
	case errors.Is(err, sql.ErrNoRows):
		seq, err := nextSeq(ctx, tx)
		if err != nil {
			return false, false, err
		}
		_, err = tx.ExecContext(ctx, `
			INSERT INTO photos (id, household_id, event_id, taken_at, problem, note, sha256, size, uploaded,
			                    updated_at, device_id, deleted, server_seq)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)`,
			p.ID, u.HouseholdID, p.EventID, p.TakenAt, p.Problem, p.Note, p.SHA256, p.Size,
			p.UpdatedAt, p.DeviceID, p.Deleted, seq)
		return false, false, err
	case err != nil:
		return false, false, err
	case hh != u.HouseholdID:
		return false, false, &SyncError{Field: fmt.Sprintf("photos[%d].id", i), Message: "is used by another household"}
	}
	switch newer(p.UpdatedAt, p.DeviceID, upd, dev) {
	case 0:
		return false, false, nil
	case -1:
		return true, false, nil
	}
	keep := uploaded && sha == p.SHA256 && !p.Deleted
	gone = uploaded && !keep
	seq, err := nextSeq(ctx, tx)
	if err != nil {
		return false, false, err
	}
	_, err = tx.ExecContext(ctx, `
		UPDATE photos SET event_id = ?, taken_at = ?, problem = ?, note = ?, sha256 = ?, size = ?, uploaded = ?,
		       updated_at = ?, device_id = ?, deleted = ?, server_seq = ?
		WHERE id = ?`,
		p.EventID, p.TakenAt, p.Problem, p.Note, p.SHA256, p.Size, keep,
		p.UpdatedAt, p.DeviceID, p.Deleted, seq, p.ID)
	return false, gone, err
}

func pushEvent(ctx context.Context, tx *sql.Tx, u User, i int, e events.Event) (lost bool, err error) {
	var childHH int64
	err = tx.QueryRowContext(ctx, `SELECT household_id FROM children WHERE id = ?`, e.ChildID).Scan(&childHH)
	if errors.Is(err, sql.ErrNoRows) || (err == nil && childHH != u.HouseholdID) {
		return false, &SyncError{Field: fmt.Sprintf("events[%d].child_id", i), Message: "is not a child of this household"}
	}
	if err != nil {
		return false, err
	}

	var compact bytes.Buffer
	if err := json.Compact(&compact, e.Payload); err != nil {
		return false, fmt.Errorf("events[%d].payload: %w", i, err)
	}

	var hh, upd int64
	var dev string
	err = tx.QueryRowContext(ctx, `SELECT household_id, updated_at, device_id FROM events WHERE id = ?`, e.ID).Scan(&hh, &upd, &dev)
	switch {
	case errors.Is(err, sql.ErrNoRows):
		seq, err := nextSeq(ctx, tx)
		if err != nil {
			return false, err
		}
		_, err = tx.ExecContext(ctx, `
			INSERT INTO events (id, household_id, child_id, type, started_at, ended_at, payload,
			                    author_user_id, device_id, updated_at, deleted, server_seq)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
			e.ID, u.HouseholdID, e.ChildID, e.Type, e.StartedAt, e.EndedAt, compact.String(),
			u.ID, e.DeviceID, e.UpdatedAt, e.Deleted, seq)
		return false, err
	case err != nil:
		return false, err
	case hh != u.HouseholdID:
		return false, &SyncError{Field: fmt.Sprintf("events[%d].id", i), Message: "is used by another household"}
	}
	switch newer(e.UpdatedAt, e.DeviceID, upd, dev) {
	case 0:
		return false, nil
	case -1:
		return true, nil
	}
	seq, err := nextSeq(ctx, tx)
	if err != nil {
		return false, err
	}
	_, err = tx.ExecContext(ctx, `
		UPDATE events SET child_id = ?, type = ?, started_at = ?, ended_at = ?, payload = ?,
		       author_user_id = ?, device_id = ?, updated_at = ?, deleted = ?, server_seq = ?
		WHERE id = ?`,
		e.ChildID, e.Type, e.StartedAt, e.EndedAt, compact.String(),
		u.ID, e.DeviceID, e.UpdatedAt, e.Deleted, seq, e.ID)
	return false, err
}

const childCols = `id, name, birth_date, sex, updated_at, device_id, deleted, server_seq`
const eventCols = `id, child_id, type, started_at, ended_at, payload, author_user_id, device_id, updated_at, deleted, server_seq`
const contactCols = `id, name, role, phone, telegram, note, updated_at, device_id, deleted, server_seq`
const photoCols = `id, event_id, taken_at, problem, note, sha256, size, uploaded, updated_at, device_id, deleted, server_seq`

type rowScanner interface{ Scan(dest ...any) error }

func scanChild(r rowScanner) (StoredChild, error) {
	var c StoredChild
	err := r.Scan(&c.ID, &c.Name, &c.BirthDate, &c.Sex, &c.UpdatedAt, &c.DeviceID, &c.Deleted, &c.ServerSeq)
	return c, err
}

func scanContact(r rowScanner) (StoredContact, error) {
	var c StoredContact
	err := r.Scan(&c.ID, &c.Name, &c.Role, &c.Phone, &c.Telegram, &c.Note, &c.UpdatedAt, &c.DeviceID, &c.Deleted, &c.ServerSeq)
	return c, err
}

func scanPhoto(r rowScanner) (StoredPhoto, error) {
	var p StoredPhoto
	err := r.Scan(&p.ID, &p.EventID, &p.TakenAt, &p.Problem, &p.Note, &p.SHA256, &p.Size, &p.Uploaded,
		&p.UpdatedAt, &p.DeviceID, &p.Deleted, &p.ServerSeq)
	return p, err
}

func scanEvent(r rowScanner) (StoredEvent, error) {
	var e StoredEvent
	var payload string
	err := r.Scan(&e.ID, &e.ChildID, &e.Type, &e.StartedAt, &e.EndedAt, &payload,
		&e.AuthorUserID, &e.DeviceID, &e.UpdatedAt, &e.Deleted, &e.ServerSeq)
	e.Payload = json.RawMessage(payload)
	return e, err
}

// queryAll runs q and scans every row with scan.
func queryAll[T any](ctx context.Context, tx *sql.Tx, scan func(rowScanner) (T, error), q string, args ...any) ([]T, error) {
	rows, err := tx.QueryContext(ctx, q, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []T
	for rows.Next() {
		v, err := scan(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, v)
	}
	return out, rows.Err()
}

// pull returns up to limit records after since, children, events, contacts
// and photos merged in server_seq order, so the cursor never skips a record.
func pull(ctx context.Context, tx *sql.Tx, household, since int64, limit int) (SyncResult, error) {
	res := SyncResult{Cursor: since, Children: []StoredChild{}, Events: []StoredEvent{}, Contacts: []StoredContact{}, Photos: []StoredPhoto{}}
	cs, err := queryAll(ctx, tx, scanChild, `SELECT `+childCols+` FROM children
		WHERE household_id = ? AND server_seq > ? ORDER BY server_seq LIMIT ?`, household, since, limit+1)
	if err != nil {
		return res, err
	}
	es, err := queryAll(ctx, tx, scanEvent, `SELECT `+eventCols+` FROM events
		WHERE household_id = ? AND server_seq > ? ORDER BY server_seq LIMIT ?`, household, since, limit+1)
	if err != nil {
		return res, err
	}
	ks, err := queryAll(ctx, tx, scanContact, `SELECT `+contactCols+` FROM contacts
		WHERE household_id = ? AND server_seq > ? ORDER BY server_seq LIMIT ?`, household, since, limit+1)
	if err != nil {
		return res, err
	}
	ps, err := queryAll(ctx, tx, scanPhoto, `SELECT `+photoCols+` FROM photos
		WHERE household_id = ? AND server_seq > ? ORDER BY server_seq LIMIT ?`, household, since, limit+1)
	if err != nil {
		return res, err
	}

	// Merge the lists by server_seq and cut at limit.
	type ref struct {
		seq  int64
		kind byte
		i    int
	}
	all := make([]ref, 0, len(cs)+len(es)+len(ks)+len(ps))
	for i, c := range cs {
		all = append(all, ref{c.ServerSeq, 'c', i})
	}
	for i, e := range es {
		all = append(all, ref{e.ServerSeq, 'e', i})
	}
	for i, k := range ks {
		all = append(all, ref{k.ServerSeq, 'k', i})
	}
	for i, p := range ps {
		all = append(all, ref{p.ServerSeq, 'p', i})
	}
	sort.Slice(all, func(a, b int) bool { return all[a].seq < all[b].seq })
	res.More = len(all) > limit
	if res.More {
		all = all[:limit]
	}
	for _, r := range all {
		switch r.kind {
		case 'c':
			res.Children = append(res.Children, cs[r.i])
		case 'e':
			res.Events = append(res.Events, es[r.i])
		case 'k':
			res.Contacts = append(res.Contacts, ks[r.i])
		case 'p':
			res.Photos = append(res.Photos, ps[r.i])
		}
		res.Cursor = r.seq
	}
	return res, nil
}

// addLosers appends the server's version of pushed records that lost, unless
// the pull already holds them.
func addLosers(ctx context.Context, tx *sql.Tx, household int64, res *SyncResult, childIDs, eventIDs, contactIDs, photoIDs []string) error {
	have := map[string]bool{}
	for _, p := range res.Photos {
		have[p.ID] = true
	}
	for _, c := range res.Contacts {
		have[c.ID] = true
	}
	for _, c := range res.Children {
		have[c.ID] = true
	}
	for _, e := range res.Events {
		have[e.ID] = true
	}
	for _, id := range childIDs {
		if have[id] {
			continue
		}
		c, err := scanChild(tx.QueryRowContext(ctx, `SELECT `+childCols+` FROM children WHERE id = ? AND household_id = ?`, id, household))
		if err != nil {
			return err
		}
		res.Children = append(res.Children, c)
		have[id] = true
	}
	for _, id := range eventIDs {
		if have[id] {
			continue
		}
		e, err := scanEvent(tx.QueryRowContext(ctx, `SELECT `+eventCols+` FROM events WHERE id = ? AND household_id = ?`, id, household))
		if err != nil {
			return err
		}
		res.Events = append(res.Events, e)
		have[id] = true
	}
	for _, id := range contactIDs {
		if have[id] {
			continue
		}
		c, err := scanContact(tx.QueryRowContext(ctx, `SELECT `+contactCols+` FROM contacts WHERE id = ? AND household_id = ?`, id, household))
		if err != nil {
			return err
		}
		res.Contacts = append(res.Contacts, c)
		have[id] = true
	}
	for _, id := range photoIDs {
		if have[id] {
			continue
		}
		p, err := scanPhoto(tx.QueryRowContext(ctx, `SELECT `+photoCols+` FROM photos WHERE id = ? AND household_id = ?`, id, household))
		if err != nil {
			return err
		}
		res.Photos = append(res.Photos, p)
		have[id] = true
	}
	sort.SliceStable(res.Photos, func(a, b int) bool { return res.Photos[a].ServerSeq < res.Photos[b].ServerSeq })
	sort.SliceStable(res.Contacts, func(a, b int) bool { return res.Contacts[a].ServerSeq < res.Contacts[b].ServerSeq })
	sort.SliceStable(res.Children, func(a, b int) bool { return res.Children[a].ServerSeq < res.Children[b].ServerSeq })
	sort.SliceStable(res.Events, func(a, b int) bool { return res.Events[a].ServerSeq < res.Events[b].ServerSeq })
	return nil
}
