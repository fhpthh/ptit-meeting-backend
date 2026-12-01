# Meeting whiteboard

One persistent paged whiteboard belongs to each room/class; presentation state belongs to each
runtime session. Closing a board, switching sources, ending the meeting or losing the
presenting host preserves its objects. No document-management resource is introduced.

## Permissions

In-meeting API calls require an ACTIVE session and room, valid account, current room access,
no session ban and a connected LiveKit participant. OWNER/HOST can present/close the
board, set its participant permission, edit any object and clear all. The assigned
class lecturer is resolved to OWNER by existing authorization. PARTICIPANT can write
and edit/delete their own objects only when `participantWhiteboardEnabled` is true.
VIEWER is read-only. The flag defaults to false and is independent of annotation and
screen-share permission. Revoking permission retains content and rejects later writes.

## API

Base: `/api/v1/meeting-runtime-sessions/{sessionId}/whiteboard`; standard authentication
and `BaseResponse` apply. No client-supplied author or role is accepted.

| Method | Path | Request/result |
|---|---|---|
| GET | base, optional `?version=N` | Presentation, board epoch/version, permissions, objects |
| PUT | `/presentation` | `{active, expectedVersion, replaceScreenShare}`; OWNER/HOST only |
| PATCH | `/settings` | `{participantWhiteboardEnabled}`; OWNER/HOST only |
| PUT | `/page` | `{pageNumber: N or null, expectedVersion}`; OWNER/HOST selects a page or appends one |
| POST | `/operations` | Drawing mutation below |

Snapshot fields: `roomId`, `runtimeSessionId`, `presentation`, `epoch`, `version`,
`participantWhiteboardEnabled`, `canDraw`, `canManage`, `objects`, `activePage`, `pageCount`. Objects are omitted/null
when the supplied board version matches; permission/presentation metadata still returns.
First join and gap recovery use an unconditional snapshot. `canDraw` is false while
the board is not being presented. `presentation` contains `source` (NONE/SCREEN/WHITEBOARD),
`presenterSid` and monotonically increasing `version`. SCREEN includes a permission
reservation before the presenter publishes the actual track.

```json
{
  "operationId": "ef145979-a215-4827-a405-c21d24403498",
  "presentationVersion": 3,
  "pageNumber": 1,
  "epoch": 0,
  "action": "UPSERT",
  "objectId": "956acfc1-9921-479e-a2ab-d5811347cb54",
  "expectedVersion": 0,
  "object": {
    "tool": "PEN", "color": "#ef4444", "width": 3,
    "points": [{"x": 0.1, "y": 0.2}, {"x": 0.2, "y": 0.3}]
  }
}
```

DELETE uses the same identifiers/versions without `object`. CLEAR requires host authority
and current epoch/presentation version; object ID/object are unused. UI confirms clear.
Undo/redo uses UPSERT/DELETE with the current object version, retaining ownership rules.
Immediate retries of the latest object operation UUID are idempotent. Deletion retains
a tombstone; clear removes rows and advances the epoch. Tools/points/object models are
reused from annotations; this does not require adding extra whiteboard UI tools.

## Source transitions

GET presentation, then PUT `active=true` using the observed `expectedVersion`. If a
screen is shared, `replaceScreenShare=false` returns 409 `presentation.confirm-required`.
After UI confirmation, submit true. A changed source/version returns 409
`presentation.conflict`: refresh and reconfirm. The server revokes screen-share grants
while preserving names, metadata, mic/camera and subscribe permissions, clears
transient annotations, then activates WHITEBOARD. Provider failure aborts activation.

PUT `active=false` closes WHITEBOARD to NONE. Sharing afterwards explicitly uses the
existing POST `/screen-share` endpoint and browser source picker. That endpoint rejects
while WHITEBOARD is active, so a race with another host opening the board remains safe.
The previous screen is never resumed automatically. A member cannot close the board
to replace it with their own screen. A host disconnect leaves the board active.

Acquire/release/disconnect/reconciliation update SCREEN/NONE under the same session
row lock. Reconciliation reads provider state after locking and cannot restore grants
over WHITEBOARD. Stale disconnect SIDs cannot clear a newer presenter. The public release endpoint
only clears state after verifying that the SID belongs to the authenticated connected
user; trusted disconnect webhooks handle absent connections. Ending a meeting
resets presentation to NONE and preserves the room board. Writes check presentation
version, board epoch and object version, rejecting stale edits after close/reopen/clear.

## Persistence and reuse

`MeetingDrawingService` owns shared connected-access checks, permission predicates,
validation, bounded object mutation, codec, packet size and rate limiting.
`MeetingAnnotationService` retains Redis/source-specific behavior. Whiteboard reuses
the existing after-commit listener and LiveKit reliable data transport.

The room setting stores permission, board epoch/version; `meeting_whiteboard_objects`
stores each bounded object separately, unique by room + client UUID. Edits update one
row instead of rewriting the canvas. The room-setting lock serializes persistent
changes across overlapping sessions. Dynamic updates keep unrelated setting edits
from overwriting drawing metadata. Content and board version commit atomically;
events publish after commit. No new dependencies or parallel drawing-model hierarchy.

Topic `meeting.whiteboard.v1` carries `ChangeResponse`: runtime session ID, type
(UPSERT/DELETE/CLEAR/PRESENTATION/SETTINGS), presentation, board epoch/version, permission
flag and optional changed object. No user-specific authority is broadcast. Clients
accept backend-origin packets only, apply ordered versions and refetch on gaps,
reconnect or periodic polling. Events target the originating session; another
concurrent session in the same room recovers shared-board changes via polling.

Limits: 100 pages/room, 500 objects/page including tombstones, 256 points/object, 500 text characters,
12,000 bytes/event, 20 operations/second/user and 120/session. Clear frees the object
budget. Redis only rate-limits whiteboard writes; content stays in MySQL. Redis failure
rejects writes safely. Local schema updates follow JPA; manual-schema deployments use
`src/main/resources/db/sql/migrate_meeting_whiteboard.sql` once.

## Validation exception

The user explicitly requests no new test files for this implementation. Adapt the
existing annotation fixture for shared-service construction, introduce no new test
class, run `mvn test` and report pre-existing missing-fixture failures separately.
This exception applies only to this change.

Validation performed:

- `mvn test`: 131 tests, 129 passed; the two existing Excel-adapter fixture tests fail
  because their expected timetable workbook and root `DSSV.xlsx` are absent.
- `mvn "-Dtest=MeetingAnnotationServiceTest,MeetingApplicationTests" test`: 27 passed,
  including Spring/JPA startup and the refactored annotation behavior.
- In-memory JShell checks using compiled services and mocked repositories/provider:
  30 assertions covering board lifecycle, persistence across close/reopen, permissions,
  ownership, revocation, tombstones/undo, idempotency, stale versions/epochs, clear and
  presentation changes; 3 additional cases verify share-release SID ownership.
- No authenticated multi-user browser/LiveKit end-to-end verification was performed.

## Pages, partial erasing and saved notes — 2026-11-30 follow-up

Pages are append-only numbered sheets, stored using pageCount/activePage on room settings
and pageNumber on existing object rows. No second board/page persistence service is added.
Existing objects migrate to page 1. OWNER/HOST selects or appends pages; all meeting clients
follow the active page. Page changes increment epoch/version, invalidate pending old-page
operations and emit PAGE. Clear deletes only the active page; other pages stay intact.
Every drawing command checks pageNumber, epoch, presentation version and object ownership.
Clients await local saves before page changes. A simultaneous remote edit returns a conflict
and refreshes instead of silently discarding that edit. Page limits free object budget per page.

GET `/api/v1/meeting-rooms/{roomId}/whiteboard?pageNumber=1` authorizes current room access
through MeetingAuthorizationService and returns read-only saved content, page metadata and
room version. It does not require an active session or LiveKit connection. Each response
loads one bounded page; dropped/non-members cannot read class notes. This is the current
room document shared between sessions, not immutable per-lesson revisions.

Drawing inputs/outputs optionally include sorted `breaks` indexes (max 128), indicating
new subpaths within the same points list. Both surfaces share eraser geometry: freehand,
lines and shapes are cut at a swept eraser capsule; text is erased as a text object.
Partial erasing preserves the original object's ID/author, obeys CAS/ownership, and uses
existing UPSERT/DELETE and undo. Old payloads without breaks remain valid. No white paint
overlay or extra objects per erased fragment are stored.

Manually managed databases apply `migrate_meeting_whiteboard_pages.sql` after the initial
whiteboard migration; local Hibernate update uses mapping defaults. The user explicitly
requests no tests for this follow-up: skip test execution and new test files, compile sources
and existing fixtures only. Previous validation results above apply to the original feature.

Follow-up validation: `mvn -DskipTests test-compile` succeeds (583 main sources and
26 existing fixture sources); no test execution. The two existing annotation request
constructors were adjusted for the optional breaks field; no test class was added.
