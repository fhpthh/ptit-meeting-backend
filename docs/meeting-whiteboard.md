# Meeting whiteboard

One persistent paged whiteboard belongs to each runtime session (lesson), including its
objects, page count, active page, epoch and version. Sessions in the same room/class never
share board content. A new session starts with one empty page. Closing a board, switching
sources, ending the meeting or losing the presenting host preserves that session's objects.
No document-management resource is introduced.

## Permissions

In-meeting API calls require an ACTIVE session and room, valid account, current room access,
no session ban and a connected LiveKit participant. Only OWNER/HOST can write, edit/delete
any object, clear the page, manage pages and present/close the board. The assigned class
lecturer is resolved to OWNER by existing authorization. PARTICIPANT and VIEWER are always
read-only for whiteboards. `canDraw` requires OWNER/HOST and an actively presented board;
the server checks the role again for every write.

The participant collaboration switch, permission flag and whiteboard settings API are removed.
The old `participant_whiteboard_enabled` database column may remain on an upgraded schema,
but is unmapped and ignored, even if previously true. No schema or data deletion is required.
`participantAnnotationEnabled` still grants drawing on a shared screen only; it never grants
whiteboard writing. Screen-share and annotation permissions otherwise retain their behavior.

## API

Base: `/api/v1/meeting-runtime-sessions/{sessionId}/whiteboard`; standard authentication
and `BaseResponse` apply. No client-supplied author or role is accepted.

| Method | Path | Request/result |
|---|---|---|
| GET | base, optional `?version=N` | Presentation, board epoch/version, permissions, objects |
| GET | `/saved?pageNumber=N` | Read-only saved content for this session, including after it ends |
| PUT | `/presentation` | `{active, expectedVersion, replaceScreenShare}`; OWNER/HOST only |
| PUT | `/page` | `{pageNumber: N or null, expectedVersion}`; OWNER/HOST selects a page or appends one |
| POST | `/operations` | Drawing mutation below |

Snapshot fields: `roomId`, `runtimeSessionId`, `presentation`, `epoch`, `version`,
`canDraw`, `canManage`, `objects`, `activePage`, `pageCount`. Objects are omitted/null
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
resets presentation to NONE and preserves the session board. Writes check presentation
version, board epoch and object version, rejecting stale edits after close/reopen/clear.

## Persistence and reuse

`MeetingDrawingService` owns shared connected-access checks, permission predicates,
validation, bounded object mutation, codec, packet size and rate limiting.
`MeetingAnnotationService` retains Redis/source-specific behavior. Whiteboard reuses
the existing after-commit listener and LiveKit reliable data transport.

`MeetingSession` stores board
epoch/version and page metadata; `meeting_session_whiteboard_objects` stores each bounded
object separately, unique by runtime-session UUID + client object UUID. Edits update one row
instead of rewriting the canvas. The existing session-row lock serializes board and presentation
changes for that session. Shared drawing-access checks still read room settings for annotations.
Content and board version commit atomically;
events publish after commit. No new dependencies or parallel drawing-model hierarchy.

Topic `meeting.whiteboard.v1` carries `ChangeResponse`: runtime session ID, type
(UPSERT/DELETE/CLEAR/PRESENTATION/SETTINGS), presentation, board epoch/version
and optional changed object. SETTINGS signals clients to refresh capabilities after room-role
changes; it does not grant participant writing. No user-specific authority is broadcast. Clients
accept backend-origin packets only, apply ordered versions and refetch on gaps,
reconnect or periodic polling. Events target only the originating session; another session
in the same room has a completely separate board and version history.

Limits: 100 pages/session, 500 objects/page including tombstones, 256 points/object, 500 text characters,
12,000 bytes/event, 20 operations/second/user and 120/session. Clear frees the object
budget. Redis only rate-limits whiteboard writes; content stays in MySQL. Redis failure
rejects writes safely. Local schema updates follow JPA; manual-schema deployments use
`src/main/resources/db/sql/migrate_meeting_whiteboard.sql` once.

## Historical validation of the original room-scoped implementation

The following exceptions/results describe earlier changes only. The session-scoping change
follows the current repository requirement to run `mvn test` and adds regression coverage.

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

Pages are append-only numbered sheets, stored using pageCount/activePage on the session
and pageNumber on existing object rows. No second board/page persistence service is added.
OWNER/HOST selects or appends pages; all clients in that session
follow the active page. Page changes increment epoch/version, invalidate pending old-page
operations and emit PAGE. Clear deletes only the active page; other pages stay intact.
Every drawing command checks pageNumber, epoch, presentation version and object ownership.
Clients await local saves before page changes. A simultaneous remote edit returns a conflict
and refreshes instead of silently discarding that edit. Page limits free object budget per page.

GET `/api/v1/meeting-runtime-sessions/{sessionId}/whiteboard/saved?pageNumber=1` resolves
the session and authorizes its current room access through MeetingAuthorizationService.
It returns `roomId`, `runtimeSessionId`, board version, pages and objects for that session only.
It does not require an active session or LiveKit connection. Each response loads one bounded
page; dropped/non-members cannot read class notes. The old room-whiteboard read endpoint is
removed. Notes live in lesson details; preview/cache/PDF use the runtime-session UUID.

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

## Session ownership and legacy data — 2026-12-05

This change deliberately replaces the old room-scoped convention with session ownership.
Local Hibernate `ddl-auto=update` adds session metadata and the new object table automatically.
Manually managed schemas apply `migrate_meeting_whiteboard_sessions.sql` before deployment.
The entity is named `MeetingWhiteboard`, with `MeetingWhiteboardRepository`; the existing
service and drawing model are reused. Each row still stores drawing content on a session's
page. The physical table/column mappings and drawing API fields retain their existing names,
so this Java rename requires no data migration or frontend changes.

The old `meeting_whiteboard_objects` table and obsolete room board metadata are preserved,
unmapped, for recovery. They contain no session identifier or historical snapshots, so assigning
their current content to an arbitrary lesson or copying it to every past lesson would invent
history. New and existing sessions start empty under the new storage; explicit recovery of legacy
content requires a known target session. This change does not run SQL against a deployed database.

Regression coverage uses H2 persistence and the actual drawing rules to check same-room session
isolation (including identical object UUIDs), clear/page/version isolation, ended-session reads,
membership enforcement, OWNER/HOST editing and clearing, and PARTICIPANT/VIEWER rejection of
whiteboard writes, deletes, clears, page changes and presentation even with annotation enabled.

Validation for this change: `mvn test` with an in-memory H2 datasource and external integrations
disabled ran 111 tests: 109 passed, including all 6 whiteboard tests; the two existing Excel
adapter tests fail because their real timetable workbook and root `DSSV.xlsx` are missing.
The linked frontend passes changed-file Biome formatting, `pnpm check` and `pnpm build` using
the installed Node/pnpm tools (Docker daemon unavailable). Authenticated multi-user LiveKit
and actual browser PDF download remain integration checks.
