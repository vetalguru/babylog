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

// SyncResult is what the phone gets back.
type SyncResult struct {
	Cursor   int64
	More     bool
	Children []StoredChild
	Events   []StoredEvent
	Contacts []StoredContact
}

// Push is what a phone sends in one sync.
type Push struct {
	Children []events.Child
	Events   []events.Event
	Contacts []events.Contact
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

// SyncAll is Sync with contacts too.
func (s *Store) SyncAll(ctx context.Context, u User, since int64, p Push, limit int) (SyncResult, error) {
	children, evs := p.Children, p.Events
	tx, err := s.DB.BeginTx(ctx, nil)
	if err != nil {
		return SyncResult{}, fmt.Errorf("begin: %w", err)
	}
	defer tx.Rollback()

	var lostChildren, lostEvents, lostContacts []string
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

	res, err := pull(ctx, tx, u.HouseholdID, since, limit)
	if err != nil {
		return SyncResult{}, err
	}
	if err := addLosers(ctx, tx, u.HouseholdID, &res, lostChildren, lostEvents, lostContacts); err != nil {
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

// pull returns up to limit records after since, children, events and
// contacts merged in server_seq order, so the cursor never skips a record.
func pull(ctx context.Context, tx *sql.Tx, household, since int64, limit int) (SyncResult, error) {
	res := SyncResult{Cursor: since, Children: []StoredChild{}, Events: []StoredEvent{}, Contacts: []StoredContact{}}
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

	// Merge the three lists by server_seq and cut at limit.
	type ref struct {
		seq  int64
		kind byte
		i    int
	}
	all := make([]ref, 0, len(cs)+len(es)+len(ks))
	for i, c := range cs {
		all = append(all, ref{c.ServerSeq, 'c', i})
	}
	for i, e := range es {
		all = append(all, ref{e.ServerSeq, 'e', i})
	}
	for i, k := range ks {
		all = append(all, ref{k.ServerSeq, 'k', i})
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
		}
		res.Cursor = r.seq
	}
	return res, nil
}

// addLosers appends the server's version of pushed records that lost, unless
// the pull already holds them.
func addLosers(ctx context.Context, tx *sql.Tx, household int64, res *SyncResult, childIDs, eventIDs, contactIDs []string) error {
	have := map[string]bool{}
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
	sort.SliceStable(res.Contacts, func(a, b int) bool { return res.Contacts[a].ServerSeq < res.Contacts[b].ServerSeq })
	sort.SliceStable(res.Children, func(a, b int) bool { return res.Children[a].ServerSeq < res.Children[b].ServerSeq })
	sort.SliceStable(res.Events, func(a, b int) bool { return res.Events[a].ServerSeq < res.Events[b].ServerSeq })
	return nil
}
