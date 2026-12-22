package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
)

// ErrNoPhoto is a photo that is not in the household, or is deleted.
var ErrNoPhoto = errors.New("no such photo")

// ErrPhotoChanged is an upload for a version of the photo that is no longer
// the current one (its sha256 changed in the meantime).
var ErrPhotoChanged = errors.New("the photo changed")

// Photo returns a photo of the household that is not deleted.
func (s *Store) Photo(ctx context.Context, household int64, id string) (StoredPhoto, error) {
	p, err := scanPhoto(s.DB.QueryRowContext(ctx, `SELECT `+photoCols+` FROM photos
		WHERE id = ? AND household_id = ? AND deleted = 0`, id, household))
	if errors.Is(err, sql.ErrNoRows) {
		return p, ErrNoPhoto
	}
	return p, err
}

// MarkPhotoUploaded records that the server now holds the file of the photo
// with this sha256. It gives the photo a new server_seq, so the other phones
// learn that the file can be fetched. Marking an uploaded photo again
// changes nothing.
func (s *Store) MarkPhotoUploaded(ctx context.Context, household int64, id, sha string) error {
	tx, err := s.DB.BeginTx(ctx, nil)
	if err != nil {
		return fmt.Errorf("begin: %w", err)
	}
	defer tx.Rollback()

	var cur string
	var uploaded, deleted bool
	err = tx.QueryRowContext(ctx, `SELECT sha256, uploaded, deleted FROM photos WHERE id = ? AND household_id = ?`, id, household).
		Scan(&cur, &uploaded, &deleted)
	switch {
	case errors.Is(err, sql.ErrNoRows) || (err == nil && deleted):
		return ErrNoPhoto
	case err != nil:
		return err
	case cur != sha:
		return ErrPhotoChanged
	case uploaded:
		return nil
	}
	seq, err := nextSeq(ctx, tx)
	if err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `UPDATE photos SET uploaded = 1, server_seq = ? WHERE id = ?`, seq, id); err != nil {
		return err
	}
	return tx.Commit()
}
