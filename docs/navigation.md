# Floating main navigation

Android has four labelled top-level destinations, in the same order as Blabber on
iPhone: Calls, Chats, Contacts and You (German: Anrufe, Chats, Kontakte, Du).

`FloatingNavigation` adds native Material navigation in a rounded, elevated card.
It follows the app theme, reserves space for content and floating buttons, and
hides while the keyboard is visible. A phone's open conversation hides the bar.
Existing system-bar inset handling stays in `AndroidWindowInsets`.

Chats remains the existing single-task activity. Auxiliary tab roots finish when
switching tabs, so repeated switches do not grow the activity stack. Back from an
auxiliary root returns to Chats. Contact pickers used by other flows keep their
existing behaviour; only the main Contacts tab displays floating navigation.

## Wide tablet layout

The existing Chats breakpoint (`layout-w945dp`) and column weights (1000:1618) are
shared by Calls and Contacts. Navigation belongs to the left column. Only that
column reserves bottom space; the right chat, call history or contacts can use
the entire available height.

- Chats keeps the existing conversation list on the left and open chat on the right.
- Calls lists people with retained calls on the left, newest first. Selecting a
  person displays that person's calls on the right. Identity includes the local
  account and the peer's bare JID: resource changes share one person, while calls
  through different accounts remain separate. Selection survives tab switches, activity
  recreation and refreshes; a removed selection falls back to the newest person.
- Contacts lists own accounts on the left. Both the contacts and groups pages on
  the right filter by the selected account. Selection survives tab switches and recreation; account
  changes refresh the selector and invalid selections fall back to an enabled
  account. Disabled accounts retain the existing contact-list behaviour.

Contacts handles crossing the wide-layout breakpoint despite its existing
orientation/screen-size configuration flags. Traditional contact picker launches
keep their full-width layout and aggregated roster.

Calls reads up to 500 existing, non-deleted RTP session messages across accounts
on a background executor. It uses no database migration and the query does not
mark conversations read. Each call row opens its chat; the separate phone button
uses existing microphone permission and single-call checks. Disabled/removed
accounts are handled safely. This is the history retained in the local chat
store, rather than an independently synchronized call log.

On a wide tablet, You first replaces the right detail with the accounts list,
leaving the previous left column and navigation in place. Selecting a profile
moves the accounts list to the left and opens My profile on the right, using the
same 1000:1618 weights. Navigation remains below the left list. Selecting another
profile replaces the editor without accumulating activities. Unsaved account
changes require an explicit discard before switching profiles or navigation tabs.
The right-hand list is restored after recreation; Back restores the previous
right-hand detail. An open chat is detached while its pane is covered so its
normal draft and read-state lifecycle runs.

Below the existing wide breakpoint, You retains the full-width accounts list and
profile editor. Settings retains its usual activity. The main tab and tablet list
hide account enable/disable switches.

## Automated checks

`FloatingNavigationTest` covers menu order, reselection, tab intents, retaining
Chats as the base activity, releasing hidden-bar space and preserving the tablet
column weights without shrinking the right pane (API 23 and 36).
`ProfileWorkspaceTest` covers accounts on the right, list/editor columns,
left-only navigation, recreation, profile intents, deferred navigation guards and
narrow-screen fallback (API 23 and 36).
`CallHistoryTest` covers ordering, account identity, direction, duration, limits
and excluding deleted/text messages using isolated SQLite data.
`CallHistoryGroupsTest` covers grouping changed resources into one person's
history while keeping different people and local accounts separate.

## Device and release validation — 23 December 2026

Both signed version-code-367 APKs (3.1.18-rc.5 and Crypto Preview 5) were built on
obsi from `15e3c4aa0bea78f1063db569c7ccfd80392dd170`. Existing package and signing
identities, signature verification, 16 KiB ZIP alignment and transferred SHA-256
digests passed. All twelve focused automated cases passed on the final source.

The final normal APK updated the existing Cubot MAX/LineageOS 7.1.2 (API 25) app;
the final Crypto Preview APK updated the Lenovo IdeaTab (API 37). Install identity,
original install time and microphone/camera/notification grants were preserved.
The Lenovo Play app retained its existing separate installation. Contact access
remained denied on Lenovo; permission-prompt behaviour and the original free
rotation mode were restored after testing.

Physical checks covered the German dark phone UI and Romanian light tablet UI:
all four destinations, correct tab selection and Back behaviour, Settings access,
call-history rows opening their chats, and hiding navigation during keyboard
search. Visible compose, FAB and Settings controls do not overlap the bar.

On Lenovo, all three split screens kept navigation under the left column. Two
people were selected and their respective call rows were checked. The configured
account was selected and its contacts/header checked; the test tablet had one
account. Separate local accounts and peer resource changes were covered by the
isolated call-group fixtures. Person/account selection survived both tab switches
and portrait/landscape transitions across the wide-layout breakpoint. The legacy
contact picker retained its full-width layout without the account sidebar.

Device checks exercised browsing and navigation. The phone action continues to
use the existing CallManager permission and single-call checks.

When the Self panel detaches the chat fragment, the fragment releases its shared
Activity menu. Restoring the chat recreates that menu and reloads the saved
composer draft. Selecting a chat closes the Self panel even when that chat was
already selected before the panel opened. Attachment-menu updates tolerate the
brief interval before its entries have been inflated.

Opening Contacts never requests access to the device phone book. The overflow
menu's Phone contacts action explicitly starts the optional permission flow.
Cancel/denial is remembered across Activity recreation and process restarts;
a subsequent explicit action opens Android app settings instead of re-prompting.
Existing XMPP contacts remain available without READ_CONTACTS.

The chat partner profile shows App version, requested through XEP-0092 only for
that open profile's online resource JIDs. Each connected device has its own
result; unavailable/offline replies do not invent a version. Requests are
coalesced for an unchanged presence, time out after 15 seconds, and responses
from removed devices or a destroyed profile are ignored.

A short tap on free space dismisses the software keyboard without consuming the
touch or clearing the draft/cursor. Text fields, message text, controls and
formatting actions keep their normal behavior. Scrolls and long presses are
not treated as dismissal taps. Empty list space is included.
