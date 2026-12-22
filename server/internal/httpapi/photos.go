package httpapi

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"time"

	"github.com/vetalguru/babylog/server/internal/events"
	"github.com/vetalguru/babylog/server/internal/store"
)

var photoIDRe = regexp.MustCompile(`^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`)

// jpegMagic starts every JPEG file.
var jpegMagic = []byte{0xFF, 0xD8, 0xFF}

func (a *api) photoPath(id string) string { return filepath.Join(a.photoDir, id+".jpg") }

// photo finds the photo of the request's {id} in the user's household, or
// answers the error itself.
func (a *api) photo(w http.ResponseWriter, r *http.Request) (store.StoredPhoto, bool) {
	if a.photoDir == "" {
		a.fail(w, http.StatusServiceUnavailable, apiError{Error: "photos_off", Message: "this server keeps no photo files"})
		return store.StoredPhoto{}, false
	}
	id := r.PathValue("id")
	if !photoIDRe.MatchString(id) {
		a.fail(w, http.StatusNotFound, apiError{Error: "not_found", Message: "no such photo"})
		return store.StoredPhoto{}, false
	}
	u, _ := userFrom(r.Context())
	p, err := a.store.Photo(r.Context(), u.HouseholdID, id)
	switch {
	case errors.Is(err, store.ErrNoPhoto):
		a.fail(w, http.StatusNotFound, apiError{Error: "not_found", Message: "no such photo"})
		return p, false
	case err != nil:
		a.internal(w, err)
		return p, false
	}
	return p, true
}

// putPhotoFile stores the JPEG of a photo whose record was synced first. The
// body must match the record's size and sha256, so a file never lands on the
// wrong version. Sending it again is fine.
func (a *api) putPhotoFile(w http.ResponseWriter, r *http.Request) {
	p, ok := a.photo(w, r)
	if !ok {
		return
	}
	body, err := io.ReadAll(http.MaxBytesReader(w, r.Body, events.MaxPhotoBytes))
	var tooBig *http.MaxBytesError
	switch {
	case errors.As(err, &tooBig):
		a.fail(w, http.StatusRequestEntityTooLarge, apiError{Error: "too_large", Message: fmt.Sprintf("request body is larger than %d bytes", events.MaxPhotoBytes)})
		return
	case err != nil:
		a.fail(w, http.StatusBadRequest, apiError{Error: "bad_body", Message: "the body could not be read"})
		return
	}
	sum := sha256.Sum256(body)
	if int64(len(body)) != p.Size || hex.EncodeToString(sum[:]) != p.SHA256 {
		a.invalid(w, "file", "must match the photo's size and sha256")
		return
	}
	if !bytes.HasPrefix(body, jpegMagic) {
		a.fail(w, http.StatusUnsupportedMediaType, apiError{Error: "not_jpeg", Message: "the file must be a JPEG"})
		return
	}
	if !p.Uploaded {
		if err := writeFileAtomic(a.photoPath(p.ID), body); err != nil {
			a.internal(w, err)
			return
		}
	}
	u, _ := userFrom(r.Context())
	switch err := a.store.MarkPhotoUploaded(r.Context(), u.HouseholdID, p.ID, p.SHA256); {
	case errors.Is(err, store.ErrPhotoChanged), errors.Is(err, store.ErrNoPhoto):
		// The record changed while the file came in; the next sync tells
		// the phone what to send.
		a.fail(w, http.StatusConflict, apiError{Error: "photo_changed", Message: "the photo changed: sync and send its new file"})
		return
	case err != nil:
		a.internal(w, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// getPhotoFile sends the JPEG of an uploaded photo. Its ETag is the sha256,
// so a phone that has it gets 304.
func (a *api) getPhotoFile(w http.ResponseWriter, r *http.Request) {
	p, ok := a.photo(w, r)
	if !ok {
		return
	}
	if !p.Uploaded {
		a.fail(w, http.StatusNotFound, apiError{Error: "not_uploaded", Message: "the file of this photo is not on the server yet"})
		return
	}
	f, err := os.Open(a.photoPath(p.ID))
	if err != nil {
		a.internal(w, err)
		return
	}
	defer f.Close()
	h := w.Header()
	h.Set("Content-Type", "image/jpeg")
	h.Set("ETag", `"`+p.SHA256+`"`)
	h.Set("Cache-Control", "private, no-cache")
	http.ServeContent(w, r, "", time.Time{}, f)
}

// removePhotoFile deletes a photo file that no longer belongs to its record.
// A file that is not there is fine.
func (a *api) removePhotoFile(id string) {
	if a.photoDir == "" {
		return
	}
	if err := os.Remove(a.photoPath(id)); err != nil && !errors.Is(err, os.ErrNotExist) {
		a.log.Warn("remove photo file", "id", id, "err", err)
	}
}

// writeFileAtomic writes data to path through a temporary file in the same
// directory, so a reader never sees half a file.
func writeFileAtomic(path string, data []byte) error {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o750); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, ".upload-*")
	if err != nil {
		return err
	}
	defer os.Remove(tmp.Name())
	if _, err := tmp.Write(data); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Sync(); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	return os.Rename(tmp.Name(), path)
}
