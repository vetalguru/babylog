package httpapi

import (
	"errors"
	"fmt"
	"net/http"

	"github.com/vetalguru/babylog/server/internal/events"
	"github.com/vetalguru/babylog/server/internal/store"
)

const (
	// syncBodyLimit fits 1000 children, events and contacts with full notes.
	syncBodyLimit = 8 << 20
	maxSyncItems  = 1000
	// syncPage is the most records one response carries; more tells the
	// phone to call again with the new cursor.
	syncPage = 1000
)

// The phone may send back the read-only fields it got; they are ignored.
type pushChild struct {
	events.Child
	ServerSeq *int64 `json:"server_seq"`
}

type pushEvent struct {
	events.Event
	AuthorUserID *int64 `json:"author_user_id"`
	ServerSeq    *int64 `json:"server_seq"`
}

type pushContact struct {
	events.Contact
	ServerSeq *int64 `json:"server_seq"`
}

type pushPhoto struct {
	events.Photo
	Uploaded  *bool  `json:"uploaded"`
	ServerSeq *int64 `json:"server_seq"`
}

type syncRequest struct {
	Since    *int64       `json:"since"`
	Children *[]pushChild `json:"children"`
	Events   *[]pushEvent `json:"events"`
	// Contacts may be left out (apps before contacts).
	Contacts []pushContact `json:"contacts"`
	// Photos may be left out (apps before photos).
	Photos []pushPhoto `json:"photos"`
}

type syncResponse struct {
	Cursor   int64                 `json:"cursor"`
	More     bool                  `json:"more"`
	Children []store.StoredChild   `json:"children"`
	Events   []store.StoredEvent   `json:"events"`
	Contacts []store.StoredContact `json:"contacts"`
	Photos   []store.StoredPhoto   `json:"photos"`
}

func (a *api) invalid(w http.ResponseWriter, field, msg string) {
	a.fail(w, http.StatusUnprocessableEntity, apiError{Error: "invalid_field", Field: field, Message: msg})
}

func (a *api) sync(w http.ResponseWriter, r *http.Request) {
	u, _ := userFrom(r.Context())
	var req syncRequest
	if !a.readJSON(w, r, syncBodyLimit, &req) {
		return
	}
	switch {
	case req.Since == nil:
		a.invalid(w, "since", "is required")
		return
	case *req.Since < 0:
		a.invalid(w, "since", "must be 0 or more")
		return
	case req.Children == nil:
		a.invalid(w, "children", "is required")
		return
	case req.Events == nil:
		a.invalid(w, "events", "is required")
		return
	case len(*req.Children) > maxSyncItems:
		a.invalid(w, "children", fmt.Sprintf("must have at most %d items", maxSyncItems))
		return
	case len(*req.Events) > maxSyncItems:
		a.invalid(w, "events", fmt.Sprintf("must have at most %d items", maxSyncItems))
		return
	case len(req.Contacts) > maxSyncItems:
		a.invalid(w, "contacts", fmt.Sprintf("must have at most %d items", maxSyncItems))
		return
	case len(req.Photos) > maxSyncItems:
		a.invalid(w, "photos", fmt.Sprintf("must have at most %d items", maxSyncItems))
		return
	}

	now := a.now()
	children := make([]events.Child, len(*req.Children))
	for i, c := range *req.Children {
		if err := events.ValidateChild(c.Child, now); err != nil {
			e := err.Prefix(fmt.Sprintf("children[%d]", i))
			a.invalid(w, e.Field, e.Message)
			return
		}
		children[i] = c.Child
	}
	evs := make([]events.Event, len(*req.Events))
	for i, e := range *req.Events {
		if err := events.Validate(e.Event, now); err != nil {
			fe := err.Prefix(fmt.Sprintf("events[%d]", i))
			a.invalid(w, fe.Field, fe.Message)
			return
		}
		evs[i] = e.Event
	}

	contacts := make([]events.Contact, len(req.Contacts))
	for i, c := range req.Contacts {
		if err := events.ValidateContact(c.Contact, now); err != nil {
			fe := err.Prefix(fmt.Sprintf("contacts[%d]", i))
			a.invalid(w, fe.Field, fe.Message)
			return
		}
		contacts[i] = c.Contact
	}

	photos := make([]events.Photo, len(req.Photos))
	for i, p := range req.Photos {
		if err := events.ValidatePhoto(p.Photo, now); err != nil {
			fe := err.Prefix(fmt.Sprintf("photos[%d]", i))
			a.invalid(w, fe.Field, fe.Message)
			return
		}
		photos[i] = p.Photo
	}

	res, err := a.store.SyncAll(r.Context(), u, *req.Since,
		store.Push{Children: children, Events: evs, Contacts: contacts, Photos: photos}, syncPage)
	var se *store.SyncError
	switch {
	case errors.As(err, &se):
		a.invalid(w, se.Field, se.Message)
		return
	case err != nil:
		a.internal(w, err)
		return
	}
	for _, id := range res.StalePhotoFiles {
		a.removePhotoFile(id)
	}
	w.Header().Set("Cache-Control", "no-store")
	a.writeJSON(w, http.StatusOK, syncResponse{
		Cursor: res.Cursor, More: res.More, Children: res.Children, Events: res.Events, Contacts: res.Contacts,
		Photos: res.Photos,
	})
}
